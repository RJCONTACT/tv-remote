package in.rishik.tvreceiver;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.util.Base64;
import android.view.*;
import android.view.accessibility.*;
import java.io.IOException;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.*;

/**
 * Runs in the background on the TV and turns messages from the phone into presses.
 * Figma analogy: the phone app is the design, this file is the prototype wiring.
 */
public class RemoteService extends AccessibilityService implements Server.Events, Adb.Events {
    static volatile RemoteService me;           // so the TV app's screen can show what is going on

    /** Each phone button refers to one of these by number. */
    private static final int[] KEYS = {
        19, 20, 21, 22, 23,                     // 0-4   up, down, left, right, OK
        4, 3, 187, 82,                          // 5-8   back, home, open apps, menu
        164, 25, 24,                            // 9-11  mute, volume down, volume up
        85, 89, 90,                             // 12-14 play or pause, rewind, fast forward
        178, 176, 66,                           // 15-17 input, settings, Enter
    };
    private static final int HOLD_OK = 18, DEL = 67, SLEEP = 223, WAKE = 224;

    volatile String phone, problem;
    volatile String adbState = "off";
    private SharedPreferences prefs;
    private Server server;
    private volatile Adb adb;
    private Handler act, ui;
    private HandlerThread thread;
    private WindowManager wm;
    private int w = 1280, h = 720;

    // ---------- Start and stop ----------
    @Override protected void onServiceConnected() {
        me = this;
        prefs = getSharedPreferences("receiver", MODE_PRIVATE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        ui = new Handler(Looper.getMainLooper());
        thread = new HandlerThread("tv-actions");
        thread.start();
        act = new Handler(thread.getLooper());
        size();
        act.post(new Runnable() { @Override public void run() {
            try {
                server = new Server(RemoteService.this, setting(prefs, "id", 16), name());
                server.code(setting(prefs, "code", 8));
                server.start();
            } catch (Exception e) { problem = "Another app is using the remote's connection. Restart the TV."; }
            if (prefs.getBoolean("full", false)) fullControl(false);
        }});
    }
    @Override public void onDestroy() {
        me = null;
        if (server != null) server.stop();
        Adb a = adb;
        adb = null;
        if (a != null) a.close();
        hideCursor.run();
        if (thread != null) thread.quitSafely();
        super.onDestroy();
    }
    @Override public void onInterrupt() {}

    static String setting(SharedPreferences p, String name, int length) {
        String v = p.getString(name, "");
        if (v.length() != length) { v = Server.randomText(length); p.edit().putString(name, v).apply(); }
        return v;
    }
    private String name() {
        String n = Settings.Global.getString(getContentResolver(), "device_name");
        return (n == null || n.isEmpty() ? Build.MODEL : n).replace('\t', ' ');
    }
    void newCode() {
        final String c = Server.randomText(8);
        prefs.edit().putString("code", c).apply();
        act.post(new Runnable() { @Override public void run() { try { server.code(c); } catch (Exception ignored) {} } });
    }
    private void size() {
        Point p = new Point();
        wm.getDefaultDisplay().getRealSize(p);
        if (p.x > 0 && p.y > 0) { w = p.x; h = p.y; }
    }

    // ---------- Real key presses, through the TV's debugging port ----------
    /** @param ask true = Android may show its "Allow debugging?" question on the TV */
    void fullControl(boolean ask) {
        Adb old = adb;
        adb = null;
        if (old != null) old.close();
        try {
            adb = connect(prefs, this, "exec:CLASSPATH='" + getPackageCodePath()
                    + "' exec app_process /system/bin in.rishik.tvreceiver.Injector", ask);
            adb.start();
        } catch (GeneralSecurityException e) { adbState = "off"; }
    }
    /**
     * Turns this service on. Many TVs have no accessibility page to do it from, so once you have
     * allowed debugging on the TV, the setting is changed there. Other services stay as they are.
     */
    static Adb turnOn(SharedPreferences p, Adb.Events ev) throws GeneralSecurityException {
        String s = "in.rishik.tvreceiver/in.rishik.tvreceiver.RemoteService", list = "enabled_accessibility_services";
        return connect(p, ev, "exec:L=$(settings get secure " + list + "); case \"$L\" in *" + s + "*) ;; null|'') L=" + s
                + ";; *) L=\"$L:" + s + "\";; esac; settings put secure " + list + " \"$L\"; settings put secure accessibility_enabled 1; echo READY", true);
    }
    private static Adb connect(SharedPreferences p, Adb.Events ev, String command, boolean ask) throws GeneralSecurityException {
        KeyPair k = key(p);
        String pub = Base64.encodeToString(Adb.publicKey((RSAPublicKey) k.getPublic()), Base64.NO_WRAP);
        return new Adb(ev, k, pub, command, ask);
    }
    private static synchronized KeyPair key(SharedPreferences prefs) throws GeneralSecurityException {
        KeyFactory f = KeyFactory.getInstance("RSA");
        String a = prefs.getString("adbPrivate", ""), b = prefs.getString("adbPublic", "");
        if (!a.isEmpty() && !b.isEmpty())
            return new KeyPair(f.generatePublic(new X509EncodedKeySpec(Base64.decode(b, 0))),
                    f.generatePrivate(new PKCS8EncodedKeySpec(Base64.decode(a, 0))));
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair k = g.generateKeyPair();
        prefs.edit().putString("adbPrivate", Base64.encodeToString(k.getPrivate().getEncoded(), Base64.NO_WRAP))
                .putString("adbPublic", Base64.encodeToString(k.getPublic().getEncoded(), Base64.NO_WRAP)).apply();
        return k;
    }
    @Override public void onAdb(String s) {
        if (Thread.currentThread() != adb) return;          // an older connection finishing
        adbState = s;
        if (s.equals("ready")) prefs.edit().putBoolean("full", true).apply();
        // After a restart the port can take a while to open, and it closes if debugging is switched off and on
        else if (!s.equals("waiting") && !s.equals("denied") && prefs.getBoolean("full", false)) {
            act.removeCallbacks(again);
            act.postDelayed(again, 15000);
        }
    }
    private final Runnable again = new Runnable() { @Override public void run() { if (me != null && !full()) fullControl(false); } };
    boolean full() { return adbState.equals("ready"); }
    private boolean inject(String line) { Adb a = adb; return a != null && a.send(line); }

    // ---------- From the phone ----------
    @Override public String info() { return name() + "\t" + (full() ? 0 : 1) + "\t" + w + "," + h; }
    @Override public void onPhone(String ip) { phone = ip; if (ip == null) ui.post(hideCursor); }
    @Override public void onMessage(final byte[] m) {
        act.post(new Runnable() { @Override public void run() {
            try { handle(m); } catch (RuntimeException ignored) {}   // an app closed its window halfway through
        }});
    }

    /** One message from the phone -> one action on the TV */
    private void handle(byte[] m) {
        switch (m[0]) {
        case 'M': if (m.length == 10) point(i32(m, 2) / 1e6, i32(m, 6) / 1e6); break;
        case 'B': if (m.length == 3 && m[1] == 0) press(m[2] != 0); break;
        case 'S': if (m.length == 5) scroll((short) ((m[1] & 255) << 8 | m[2] & 255)); break;
        case 'K': if (m.length == 2) key(m[1]); break;
        case 'T': try { type(new String(m, 1, m.length - 1, "UTF-8")); } catch (IOException ignored) {} break;
        case 'D': if (m.length == 3) erase(Math.min((m[1] & 255) << 8 | m[2] & 255, 1000)); break;
        case 'X': held = false; break;
        case 'Z': if (m.length == 2 && !inject("K " + (m[1] == 0 ? SLEEP : WAKE)) && m[1] == 0) performGlobalAction(8); break;  // 8 = lock screen
        }
    }
    private static int i32(byte[] m, int i) { return m[i] << 24 | (m[i + 1] & 255) << 16 | (m[i + 2] & 255) << 8 | m[i + 3] & 255; }

    private void key(int k) {
        if (k == HOLD_OK) { if (!inject("L 23")) act(focused(), AccessibilityNodeInfo.ACTION_LONG_CLICK); return; }
        if (k < 0 || k >= KEYS.length) return;
        ui.post(hideCursor);
        if (!inject("K " + KEYS[k])) limited(k);
        if (k == 4 || k == 5 || k == 17) look();
        else if (field != 0 && k < 4) look();
    }
    /** Without full control: what Android lets an accessibility service do by itself. */
    private void limited(int k) {
        AudioManager a = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (k < 4) {
            AccessibilityNodeInfo f = focused();
            int[] way = {View.FOCUS_UP, View.FOCUS_DOWN, View.FOCUS_LEFT, View.FOCUS_RIGHT};
            act(f == null ? null : f.focusSearch(way[k]), AccessibilityNodeInfo.ACTION_FOCUS);
        } else if (k == 4 || k == 17) act(focused(), AccessibilityNodeInfo.ACTION_CLICK);
        else if (k == 5) performGlobalAction(GLOBAL_ACTION_BACK);
        else if (k == 6) performGlobalAction(GLOBAL_ACTION_HOME);
        else if (k == 7) performGlobalAction(GLOBAL_ACTION_RECENTS);
        else if (k == 9) a.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI);
        else if (k == 10 || k == 11) a.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                k == 11 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
        else if (k >= 12 && k <= 14) for (int up = 0; up < 2; up++) a.dispatchMediaKeyEvent(new KeyEvent(up, KEYS[k]));
        else if (k == 16) startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    private AccessibilityNodeInfo focused() { return findFocus(AccessibilityNodeInfo.FOCUS_INPUT); }
    private static boolean act(AccessibilityNodeInfo n, int action) { return n != null && n.performAction(action); }

    // ---------- Pointer ----------
    private int x, y, fromX, fromY;
    private boolean held;
    private long since;
    private int rolled;
    private final Steps steps = new Steps();
    private Cursor cursor;                      // only touched on the screen's thread
    private volatile int showX, showY;

    private void point(double nx, double ny) {
        x = clamp(w / 2.0 + nx * w / 2, w);
        y = clamp(h / 2.0 + ny * w / 2, h);
        showX = x; showY = y;
        ui.removeCallbacks(move);
        ui.post(move);
    }
    private static int clamp(double v, int size) { return (int) Math.max(0, Math.min(size - 1, v)); }

    private void press(boolean down) {
        if (down) { held = true; fromX = x; fromY = y; since = SystemClock.uptimeMillis(); return; }
        if (!held) return;
        held = false;
        long ms = SystemClock.uptimeMillis() - since;
        if (Math.hypot(x - fromX, y - fromY) > w / 40) swipe(fromX, fromY, x, y, (int) Math.max(150, Math.min(ms, 1500)));
        else if (ms > 600) swipe(fromX, fromY, fromX, fromY, 800);
        // TV apps are built for arrow keys and often ignore the first tap, so press the button itself when there is one
        else if (!act(under(getRootInActiveWindow(), new int[]{400}), AccessibilityNodeInfo.ACTION_CLICK)) swipe(fromX, fromY, fromX, fromY, 60);
        look();
    }
    /** The innermost clickable thing under the pointer. */
    private AccessibilityNodeInfo under(AccessibilityNodeInfo n, int[] left) {
        if (n == null || left[0]-- <= 0 || !n.isVisibleToUser()) return null;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (!r.contains(fromX, fromY)) return null;
        for (int i = n.getChildCount() - 1; i >= 0; i--) {
            AccessibilityNodeInfo c = under(n.getChild(i), left);
            if (c != null) return c;
        }
        return n.isClickable() && n.isEnabled() ? n : null;
    }
    /** TV apps scroll by moving the highlight. Many, like YouTube, take a swipe on the screen for a click. */
    private void scroll(int d) {
        if (full()) {
            int n = steps.add(d, SystemClock.uptimeMillis());
            for (int i = 0; i < Math.abs(n); i++) inject("K " + KEYS[n > 0 ? 0 : 1]);
            if (n != 0 && field != 0) look();
            return;
        }
        rolled += d;
        act.removeCallbacks(roll);
        act.post(roll);
    }
    /** Without full control: swipe, but only over a list that says it can scroll, so it never clicks by mistake. */
    private boolean scrollable(AccessibilityNodeInfo n, int px, int py, int[] left) {
        if (n == null || left[0]-- <= 0) return false;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        if (!r.contains(px, py)) return false;
        if (n.isScrollable()) return true;
        for (int i = n.getChildCount() - 1; i >= 0; i--) if (scrollable(n.getChild(i), px, py, left)) return true;
        return false;
    }
    private final Runnable roll = new Runnable() { @Override public void run() {
        if (Math.abs(rolled) < 60) return;
        int d = Math.max(-h / 3, Math.min(h / 3, rolled)), mid = Math.max(h / 3 + 10, Math.min(h * 2 / 3 - 10, y == 0 ? h / 2 : y));
        rolled = 0;
        if (!scrollable(getRootInActiveWindow(), x == 0 ? w / 2 : x, mid, new int[]{400})) return;
        swipe(x == 0 ? w / 2 : x, mid - d / 2, x == 0 ? w / 2 : x, mid + d / 2, 140);
        SystemClock.sleep(170);                  // a second swipe would cancel this one; movement adds up meanwhile
    }};
    private void swipe(int x1, int y1, int x2, int y2, int ms) {
        Path p = new Path();
        p.moveTo(x1, y1);
        if (x1 != x2 || y1 != y2) p.lineTo(x2, y2);
        try {                                    // Android 7 and later; the build tools only know Android 6
            Class<?> stroke = Class.forName("android.accessibilityservice.GestureDescription$StrokeDescription");
            Class<?> builder = Class.forName("android.accessibilityservice.GestureDescription$Builder");
            Class<?> gesture = Class.forName("android.accessibilityservice.GestureDescription");
            Class<?> result = Class.forName("android.accessibilityservice.AccessibilityService$GestureResultCallback");
            Object b = builder.newInstance();
            builder.getMethod("addStroke", stroke).invoke(b, stroke.getConstructor(Path.class, long.class, long.class).newInstance(p, 0L, (long) ms));
            AccessibilityService.class.getMethod("dispatchGesture", gesture, result, Handler.class)
                    .invoke(this, builder.getMethod("build").invoke(b), null, null);
        } catch (ReflectiveOperationException ignored) {}
    }

    private final Runnable hideCursor = new Runnable() { @Override public void run() {
        if (cursor != null) { try { wm.removeView(cursor); } catch (RuntimeException ignored) {} cursor = null; }
    }};
    private final Runnable move = new Runnable() { @Override public void run() {
        ui.removeCallbacks(hideCursor);
        if (me == null) return;
        boolean fresh = cursor == null;
        if (fresh) cursor = new Cursor(RemoteService.this);
        cursor.at.x = showX - cursor.at.width / 2;
        cursor.at.y = showY - cursor.at.height / 2;
        try { if (fresh) wm.addView(cursor, cursor.at); else wm.updateViewLayout(cursor, cursor.at); }
        catch (RuntimeException e) { cursor = null; }
        ui.postDelayed(hideCursor, 6000);
    }};
    private static class Cursor extends View {
        final WindowManager.LayoutParams at;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        Cursor(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            int s = Math.round(30 * d);
            at = new WindowManager.LayoutParams(s, s, 2032 /* accessibility overlay */,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            at.gravity = Gravity.TOP | Gravity.LEFT;
        }
        @Override protected void onDraw(Canvas c) {
            float m = getWidth() / 2f;
            p.setColor(0x99000000); c.drawCircle(m, m, 14 * d, p);
            p.setColor(0xFFFFFFFF); c.drawCircle(m, m, 11 * d, p);
            p.setColor(0xFF4896FF); c.drawCircle(m, m, 6 * d, p);
        }
    }

    // ---------- Typing ----------
    private String secret = "";                 // passwords can't be read back, so remember what was typed
    private int field;                          // what the phone was last told: 0 no text box, 1 text box, 2 password

    private void type(String t) {
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '\n') { insert(run.toString()); run.setLength(0); if (!inject("K 66")) act(focused(), AccessibilityNodeInfo.ACTION_CLICK); look(); }
            else if (c >= 32 && c != 0x200B) run.append(c);
        }
        insert(run.toString());
    }
    private void insert(String t) {
        if (t.isEmpty()) return;
        boolean plain = true;
        for (char c : t.toCharArray()) plain &= c < 127;
        // Real keys work everywhere but only know English letters; Hindi and emoji are put in the box directly
        if (plain) {
            for (int i = 0; i < t.length() && plain; i += 500) plain = inject(hex(t.substring(i, Math.min(t.length(), i + 500))));
            if (plain) return;
        }
        AccessibilityNodeInfo f = focused();
        if (f == null || !f.isEditable()) return;
        if (f.isPassword()) { secret += t; set(f, secret, secret.length()); return; }
        String old = text(f);
        int a = f.getTextSelectionStart(), b = f.getTextSelectionEnd();
        if (a < 0 || b < 0 || a > old.length() || b > old.length()) a = b = old.length();
        if (a > b) { int s = a; a = b; b = s; }
        set(f, old.substring(0, a) + t + old.substring(b), a + t.length());
    }
    private static String hex(String t) {
        StringBuilder b = new StringBuilder("W");
        for (char c : t.toCharArray()) b.append(' ').append(Integer.toHexString(c));
        return b.toString();
    }
    private void erase(int n) {
        boolean sent = true;
        for (int i = 0; i < n && sent; i++) sent = inject("K " + DEL);
        if (sent) return;
        AccessibilityNodeInfo f = focused();
        if (f == null || !f.isEditable()) return;
        String old = f.isPassword() ? secret : text(f);
        int b = f.isPassword() ? old.length() : f.getTextSelectionEnd();
        if (b < 0 || b > old.length()) b = old.length();
        int a = b;
        while (n-- > 0 && a > 0) a = old.offsetByCodePoints(a, -1);
        String now = old.substring(0, a) + old.substring(b);
        if (f.isPassword()) secret = now;
        set(f, now, a);
    }
    private static String text(AccessibilityNodeInfo f) {
        try { if ((Boolean) AccessibilityNodeInfo.class.getMethod("isShowingHintText").invoke(f)) return ""; }
        catch (ReflectiveOperationException ignored) {}
        return f.getText() == null ? "" : f.getText().toString();
    }
    private static void set(AccessibilityNodeInfo f, String t, int cursor) {
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t);
        f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        b = new Bundle();
        b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor);
        b.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor);
        f.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, b);
    }

    /** Runs only just after a press, never in a loop, so it costs nothing when idle. */
    private void look() {
        act.removeCallbacks(look);
        act.postDelayed(look, 350);
        act.postDelayed(look, 1000);            // apps on a TV can be slow to open a text box
    }
    private final Runnable look = new Runnable() { @Override public void run() {
        AccessibilityNodeInfo f = focused();
        int now = f == null || !f.isEditable() ? 0 : f.isPassword() ? 2 : 1;
        if (now != 2) secret = "";
        if (now == field) return;
        field = now;
        if (server != null) server.field(now);
    }};
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (field != 0 && act != null) look();   // the text box may have closed by itself
    }
}
