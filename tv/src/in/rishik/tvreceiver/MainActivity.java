package in.rishik.tvreceiver;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.net.*;
import java.util.Collections;

/** The TV app's main screen: the pairing code on the left, set-up on the right. The Play version asks for consent first. */
public class MainActivity extends Activity {
    private static final int BG = 0xFF0D131C, SURFACE = 0xFF253040, TEXT = 0xFFE7EEF9, MUTED = 0xFFBAC7DB,
            ACCENT = 0xFF7CBAFF, GOOD = 0xFF7FDCA6;
    private TextView state, code, address, note;
    private Button turnOn, full, fresh;
    private volatile String setup = "";      // how turning on is going: "", waiting, ready, denied, off
    private boolean asked, asking;          // asking = the consent screen is open
    private View home;
    private float d;
    private final Handler h = new Handler();
    private final Runnable tick = new Runnable() { @Override public void run() { paint(); h.postDelayed(this, 1000); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        LinearLayout left = column(), right = column(), all = new LinearLayout(this);
        all.setBackgroundColor(BG);
        open(all);
        all.setGravity(Gravity.CENTER_VERTICAL);
        all.setPadding(px(58), px(28), px(58), px(28));          // TVs can cut off the edges

        left.addView(label("TV Remote", 22, TEXT, true));
        left.addView(state = label("", 16, MUTED, false));
        left.addView(gap(24));
        left.addView(label("Pairing code", 16, MUTED, false));
        left.addView(code = label("", 57, ACCENT, true));
        left.addView(address = label("", 16, MUTED, false));
        left.addView(gap(20));
        left.addView(fresh = button("Make a new code", new View.OnClickListener() { @Override public void onClick(View v) {
            RemoteService s = RemoteService.me;
            if (s == null) return;
            s.newCode();
            Toast.makeText(MainActivity.this, "Your phone needs the new code to connect again", Toast.LENGTH_LONG).show();
            paint();
        }}));

        right.addView(label("Set up once", 22, TEXT, true));
        right.addView(gap(12));
        right.addView(turnOn = button("", new View.OnClickListener() { @Override public void onClick(View v) { turnOn(); } }));
        right.addView(gap(12));
        right.addView(full = button("", new View.OnClickListener() { @Override public void onClick(View v) {
            RemoteService s = RemoteService.me;
            if (s == null) { openAccessibility(); return; }
            if (s.full()) return;
            asked = true;
            s.fullControl(true);
            paint();
        }}));
        right.addView(gap(14));
        right.addView(note = label("", 16, MUTED, false));

        all.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams r = new LinearLayout.LayoutParams(0, -2, 1);
        r.leftMargin = px(48);
        all.addView(right, r);
        setContentView(home = all);
        turnOn.requestFocus();
    }
    @Override protected void onResume() { super.onResume(); h.post(tick); }
    @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }

    private void turnOn() {
        if (!agreed()) { consent(); return; }
        if (RemoteService.me != null || setup.equals("waiting")) return;
        if (!Direct.AVAILABLE) { openAccessibility(); return; }
        setup = "waiting";
        Direct.turnOn(prefs(), new Direct.Said() { @Override public void onAdb(String s) { if (!setup.equals("ready")) setup = s; } });
        paint();
    }
    private SharedPreferences prefs() { return getSharedPreferences("receiver", MODE_PRIVATE); }
    private boolean agreed() { return Direct.AVAILABLE || prefs().getBoolean("agreed", false); }

    /** Says plainly what accessibility access is for, before Android asks for it. Google Play requires this. */
    private void consent() {
        LinearLayout c = column();
        c.setBackgroundColor(BG);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(px(58), px(28), px(58), px(28));
        c.addView(label("Allow TV Remote to control this TV?", 24, TEXT, true));
        c.addView(gap(14));
        c.addView(label("TV Remote uses Android's accessibility access so your phone can work as a remote. With it, TV Remote can:", 16, MUTED, false));
        c.addView(gap(10));
        c.addView(label("•  Press buttons, move around, scroll and go back or home when you do so on your phone\n"
                + "•  Read what's on the screen, only to find the button you point at and to notice when a text box is open\n"
                + "•  Type what you type on your phone, including passwords", 16, TEXT, false));
        c.addView(gap(10));
        c.addView(label("Nothing on your screen is saved or shared. Your phone's messages come over your home network, encrypted with the pairing code. "
                + "You can turn this off at any time in the TV's accessibility settings.", 16, MUTED, false));
        c.addView(gap(20));
        Button yes = button("I agree", new View.OnClickListener() { @Override public void onClick(View v) {
            prefs().edit().putBoolean("agreed", true).apply();
            back();
            RemoteService s = RemoteService.me;
            if (s != null) s.begin(); else openAccessibility();
        }}), no = button("Not now", new View.OnClickListener() { @Override public void onClick(View v) { back(); } });
        LinearLayout row = new LinearLayout(this);
        open(row);
        LinearLayout.LayoutParams one = new LinearLayout.LayoutParams(px(220), -2), two = new LinearLayout.LayoutParams(px(220), -2);
        two.leftMargin = px(16);
        row.addView(yes, one);
        row.addView(no, two);
        c.addView(row);
        asking = true;
        setContentView(c);
        yes.requestFocus();
    }
    private void back() { asking = false; setContentView(home); turnOn.requestFocus(); paint(); }
    @Override public void onBackPressed() { if (asking) back(); else super.onBackPressed(); }
    /** Some TVs only have an empty stand-in for this page. */
    private boolean hasAccessibilityPage() {
        android.content.pm.ResolveInfo r = getPackageManager().resolveActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), 0);
        return r != null && !r.activityInfo.name.contains("Stub");
    }
    private void openAccessibility() {
        boolean page = hasAccessibilityPage();
        if (!page) Toast.makeText(this, "Look for Accessibility, often under Device Preferences, and turn on TV Remote", Toast.LENGTH_LONG).show();
        try { startActivity(new Intent(page ? Settings.ACTION_ACCESSIBILITY_SETTINGS : Settings.ACTION_SETTINGS)); }
        catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Open the TV's Settings, then Accessibility, and turn on TV Remote", Toast.LENGTH_LONG).show();
        }
    }

    private void paint() {
        RemoteService s = RemoteService.me;
        boolean on = s != null && agreed(), ready = on && s.full();
        String c = RemoteService.setting(getSharedPreferences("receiver", MODE_PRIVATE), "code", 8);
        put(code, on ? c.substring(0, 4) + " " + c.substring(4) : "Not on yet");
        String ip = ip();
        put(address, ip == null ? "This TV isn't on a network" : "This TV's address: " + ip);
        String p = on ? s.phone : null;
        put(state, !on ? "Turn on the remote to get started" : s.problem != null ? s.problem
                : p != null ? "Phone connected (" + p + ")" : "Waiting for your phone");
        state.setTextColor(p != null ? GOOD : MUTED);
        fresh.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        if (on) setup = "";
        check(turnOn, on); put(turnOn, on ? "Remote is on" : setup.equals("waiting") ? "Choose Allow on the message…" : setup.equals("ready") ? "Turning on…" : "Turn on the remote");
        String a = on ? s.directState() : "";
        check(full, ready); put(full, ready ? "Full control is on" : !on ? "Turn on limited control instead" : a.equals("waiting") ? "Choose Allow on the message…" : "Allow full control");
        full.setVisibility(Direct.AVAILABLE && (on || hasAccessibilityPage()) ? View.VISIBLE : View.GONE);
        String port = "Couldn't reach the TV's debugging port. In Settings, open Device Preferences, then Developer options, and turn on USB or network debugging. Then try again.";
        String basic = Build.VERSION.SDK_INT >= 33 ? "" : " On this TV's version of Android, some apps may not respond to the arrow keys.";
        if (!Direct.AVAILABLE) put(note, on ? "All set. Open TV Remote on your phone and type the code. You can leave this screen." + basic
                : "Android's accessibility settings will open. Choose TV Remote there and turn it on. Only a phone with your code can control the TV.");
        else put(note, !on ? setup.equals("off") ? port : setup.equals("denied") ? "It wasn't allowed. Press the button to be asked again."
                : "The TV asks whether to allow debugging. Tick Always allow, then choose Allow. That lets this app turn itself on and use the arrow keys in every app. Only a phone with your code can control the TV."
                : ready ? "All set. Open TV Remote on your phone and type the code. You can leave this screen."
                : asked && a.equals("off") ? port
                : asked && a.equals("denied") ? "It wasn't allowed. Press the button to be asked again."
                : "The TV asks whether to allow debugging. Tick Always allow, then choose Allow. This lets the arrow keys work in every app.");
    }
    /** Shows or hides the tick in front of a button's label. It follows the label's colour. */
    private void check(TextView v, boolean on) {
        if (on == (v.getCompoundDrawablesRelative()[0] != null)) return;
        v.setCompoundDrawablePadding(px(8)); v.setCompoundDrawableTintList(v.getTextColors());
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(on ? getResources().getIdentifier("check", "drawable", getPackageName()) : 0, 0, 0, 0);
    }
    private static void put(TextView v, String t) { if (!t.contentEquals(v.getText())) v.setText(t); }

    private static String ip() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                if (n.isUp() && !n.isLoopback()) for (InetAddress a : Collections.list(n.getInetAddresses()))
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a.getHostAddress();
        } catch (SocketException ignored) {}
        return null;
    }

    private int px(int dp) { return Math.round(dp * d); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); open(l); return l; }
    /** Lets a focused button grow past the edges of its column. */
    private static void open(ViewGroup g) { g.setClipChildren(false); g.setClipToPadding(false); }
    private View gap(int dp) { View v = new View(this); v.setLayoutParams(new LinearLayout.LayoutParams(1, px(dp))); return v; }
    private TextView label(String t, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t); v.setTextSize(sp); v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }
    private Button button(String t, View.OnClickListener c) {
        Button b = new Button(this);
        b.setText(t); b.setTextSize(16); b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); b.setAllCaps(false); b.setStateListAnimator(null);
        b.setGravity(Gravity.CENTER_VERTICAL); b.setPadding(px(24), 0, px(24), 0); b.setMinHeight(px(56));
        StateListDrawable s = new StateListDrawable();
        // Android TV's own button states: focus turns it light with dark text and grows it, pressing returns it to size
        s.addState(new int[]{android.R.attr.state_focused}, shape(TEXT, 28));
        s.addState(new int[0], shape(SURFACE, 28));
        b.setBackground(s);
        b.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{BG, TEXT}));
        b.setOnClickListener(c);
        b.setOnFocusChangeListener(new View.OnFocusChangeListener() { @Override public void onFocusChange(View v, boolean on) {
            grow(v, on);
        }});
        b.setOnKeyListener(new View.OnKeyListener() { @Override public boolean onKey(View v, int k, KeyEvent e) {
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) grow(v, e.getAction() == KeyEvent.ACTION_UP);
            return false;
        }});
        b.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return b;
    }
    /** 1.05 is Android TV's size for wide items. It also keeps the edges inside the 48 dp safe margin. */
    private static void grow(View v, boolean on) {
        v.animate().scaleX(on ? 1.05f : 1).scaleY(on ? 1.05f : 1).setDuration(300).setInterpolator(new android.view.animation.PathInterpolator(0, 0, .2f, 1));
    }
    private Drawable shape(int color, int corner) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(px(corner)); return g; }
}
