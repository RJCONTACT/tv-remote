package in.rishik.tvremote;

import android.app.Activity;
import android.content.*;
import android.hardware.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import java.net.DatagramSocket;
import java.net.Socket;
import java.util.List;
import org.json.*;

/**
 * Hosts the remote's screen (assets/remote.html) and connects it to the sensors and the TV.
 * Figma analogy: remote.html is the Component, this file supplies its Properties and handles its interactions.
 */
public class MainActivity extends Activity implements SensorEventListener, Link.Events, Link.Binder {
    private WebView web;
    private Link link;
    private final Pointer pointer = new Pointer();
    private SensorManager sensors;
    private Sensor gyro;
    private SharedPreferences prefs;
    private volatile boolean pointing, connected, resumed;
    private String[] info = {};
    private volatile String[] pending;     // a new pairing, saved only once it has worked
    private final float[] R = new float[9];
    private long lastBack;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("remote", MODE_PRIVATE);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        // Gyro + gravity without the compass: monitors and speakers can't pull the pointer sideways
        gyro = sensors.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        if (gyro == null) gyro = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        link = new Link(this, this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        web = new WebView(this) {
            @Override public InputConnection onCreateInputConnection(EditorInfo out) {
                InputConnection c = super.onCreateInputConnection(out);
                out.imeOptions |= 0x1000000 | EditorInfo.IME_FLAG_NO_EXTRACT_UI;  // keyboard must not learn what you type
                return c;
            }
        };
        web.setBackgroundColor(0xFF0A1322);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        largeText();
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setHapticFeedbackEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return true; }
            @Override public void onPageFinished(WebView v, String url) { if (resumed) connectSaved(); }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        final android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setBackgroundColor(0xFF0A1322);
        frame.addView(web);
        setContentView(frame);
        // Android 15 and later draw apps behind the status bar, navigation bar and keyboard: leave room for them
        if (Build.VERSION.SDK_INT >= 35) frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets w) {
                android.graphics.Insets i = w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
        });
        // Android 16 no longer calls onBackPressed
        if (Build.VERSION.SDK_INT >= 36) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,
                new android.window.OnBackInvokedCallback() { @Override public void onBackInvoked() { back(); } });
        web.loadUrl("file:///android_asset/remote.html");
    }

    /** Follows the phone's font size, up to 130% so every button still fits. */
    private void largeText() {
        web.getSettings().setTextZoom(Math.round(100 * Math.max(1, Math.min(1.3f, getResources().getConfiguration().fontScale))));
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration c) { super.onConfigurationChanged(c); largeText(); }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        web.onResume();
        pointer.recentre();
        sense();
        if (web.getProgress() == 100) connectSaved();
    }
    @Override protected void onPause() {               // screen off, phone call, other app
        super.onPause();
        resumed = false;
        sense();
        js("hostPause", null);
        link.releaseAll();
        connected = false;
        link.stop();                                   // the TV lets go of any held button by itself
        web.onPause();
    }
    @Override protected void onDestroy() { link.stop(); web.destroy(); super.onDestroy(); }

    private void connectSaved() {
        String[] q = pending;
        if (q != null) { link.start(q[0], q[1], q[2]); return; }
        String code = prefs.getString("code", "");
        if (code.isEmpty()) js("onStatus", "unpaired");
        else link.start(prefs.getString("id", ""), prefs.getString("ip", ""), code);
    }

    /** Phone volume buttons change the TV's volume. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (connected && (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) link.key(k == KeyEvent.KEYCODE_VOLUME_UP ? 11 : 10);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    /** Closes a panel first; leaving the app takes two swipes so you can't do it by accident. */
    @Override public void onBackPressed() { back(); }
    private void back() {
        web.evaluateJavascript("hostBack()", new ValueCallback<String>() {
            @Override public void onReceiveValue(String handled) {
                if ("true".equals(handled)) return;
                if (SystemClock.elapsedRealtime() - lastBack < 2000) { finish(); return; }
                lastBack = SystemClock.elapsedRealtime();
                js("toast", "Go back again to close the remote");
            }
        });
    }

    // ---------- Sensors ----------
    /** The motion sensor runs only in Point mode, to save battery. */
    private void sense() {
        runOnUiThread(new Runnable() { @Override public void run() {
            sensors.unregisterListener(MainActivity.this);
            if (gyro != null && resumed && pointing && connected) sensors.registerListener(MainActivity.this, gyro, 10000);
        }});
    }
    @Override public void onSensorChanged(SensorEvent e) {
        if (!pointing || !connected) return;
        SensorManager.getRotationMatrixFromVector(R, e.values);
        if (pointer.update(R, e.timestamp)) link.point(0, pointer.x, pointer.y);
    }
    @Override public void onAccuracyChanged(Sensor s, int a) {}

    // ---------- From the TV ----------
    @Override public void onStatus(String s) {
        boolean on = s.equals("connected");
        if (on && !connected) pointer.recentre();
        connected = on;
        String[] q = pending;
        if (on && q != null) {
            prefs.edit().putString("id", q[0]).putString("ip", q[1]).putString("code", q[2]).apply();
            pending = null;
        }
        sense();
        js("onStatus", s);
    }
    @Override public void onInfo(String[] p) {
        boolean same = java.util.Arrays.equals(p, info);
        info = p;
        sizeArea();
        if (!same) js("onInfo", new JSONArray(java.util.Arrays.asList(p)));
    }
    @Override public void onField(int kind) { js("onField", new JSONArray().put(kind).opt(0)); }
    @Override public void onAddress(String ip) {
        String[] q = pending;
        if (q != null) q[1] = ip; else prefs.edit().putString("ip", ip).apply();
    }
    private void sizeArea() {
        String[] p = info;
        if (p.length < 3) return;
        String[] wh = p[2].split(",");
        try { pointer.area(Integer.parseInt(wh[0]), Integer.parseInt(wh[1])); } catch (RuntimeException ignored) {}
    }

    // ---------- Use Wi-Fi even when mobile data is preferred ----------
    private Network wifi() {
        ConnectivityManager c = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        for (Network n : c.getAllNetworks()) {
            NetworkCapabilities k = c.getNetworkCapabilities(n);
            if (k != null && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !k.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return n;
        }
        return null;   // e.g. the phone is the hotspot: let Android choose
    }
    @Override public void bind(Socket s) { try { Network n = wifi(); if (n != null) n.bindSocket(s); } catch (Exception ignored) {} }
    @Override public void bind(DatagramSocket s) { try { Network n = wifi(); if (n != null) n.bindSocket(s); } catch (Exception ignored) {} }

    private void js(final String fn, final Object arg) {
        final String a = arg == null ? "" : arg instanceof String ? JSONObject.quote((String) arg) : arg.toString();
        runOnUiThread(new Runnable() { @Override public void run() {
            web.evaluateJavascript("window." + fn + "&&" + fn + "(" + a + ")", null);
        }});
    }

    // ---------- From the screen: each method is one interaction ----------
    private class Bridge {
        @JavascriptInterface public boolean hasGyro() { return gyro != null; }
        @JavascriptInterface public void scan() {
            new Thread() { @Override public void run() {
                List<String[]> l = Link.discover(MainActivity.this, 1500);
                JSONArray a = new JSONArray();
                for (String[] p : l) a.put(new JSONArray(java.util.Arrays.asList(p)));
                js("onFound", a);
            }}.start();
        }
        @JavascriptInterface public void pair(String id, String ip, String code) {
            pending = new String[]{id, ip, code};
            link.start(id, ip, code);
        }
        @JavascriptInterface public void retry() { pending = null; runOnUiThread(new Runnable() { @Override public void run() { connectSaved(); } }); }
        /** on = Point mode; send = false while a panel or the keyboard covers it */
        @JavascriptInterface public void pointing(boolean on, boolean send) {
            pointer.quiet(!send);
            if (on == pointing) return;
            pointer.recentre(); pointing = on; sense();
        }
        @JavascriptInterface public void aim(boolean on) {
            if (on) link.point(0, pointer.x, pointer.y);          // show the pointer you're about to aim at
            pointer.aim(on);
        }
        @JavascriptInterface public void speed(double s) { pointer.speed(s); }
        @JavascriptInterface public void button(int b, boolean down) {
            if (down) pointer.press(); else pointer.release();
            link.button(b, down);
        }
        @JavascriptInterface public void key(int k) { link.key(k); }
        @JavascriptInterface public void scroll(int v, int h) { link.scroll(v, h); }
        @JavascriptInterface public void text(String t) { link.text(t); }
        @JavascriptInterface public void backspace(int n) { link.backspace(n); }
        @JavascriptInterface public void power(int p) { link.power(p); }
        @JavascriptInterface public void keyboard(final boolean show) {
            runOnUiThread(new Runnable() { @Override public void run() {
                InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (show) { web.requestFocus(); m.showSoftInput(web, 0); }
                else m.hideSoftInputFromWindow(web.getWindowToken(), 0);
            }});
        }
        /** Opens the donor's own UPI app with everything filled in; they check it and pay there. @return false when there is none */
        @JavascriptInterface public boolean donate(String upi, String name, int rupees) {
            Uri pay = new Uri.Builder().scheme("upi").authority("pay").appendQueryParameter("pa", upi).appendQueryParameter("pn", name)
                    .appendQueryParameter("am", rupees + ".00").appendQueryParameter("cu", "INR").appendQueryParameter("tn", "TV Remote").build();
            try { startActivity(new Intent(Intent.ACTION_VIEW, pay)); return true; }
            catch (ActivityNotFoundException e) { return false; }
        }
        @JavascriptInterface public void copy(String t) {
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("UPI ID", t));
        }
        @JavascriptInterface public void buzz() {
            runOnUiThread(new Runnable() { @Override public void run() {
                web.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }});
        }
    }
}
