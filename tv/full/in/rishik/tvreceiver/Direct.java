package in.rishik.tvreceiver;

import android.content.SharedPreferences;
import android.os.Handler;
import android.util.Base64;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.*;

/** Full control: real key presses through the TV's own debugging port. Not in the Play Store version. */
class Direct implements Adb.Events {
    static final boolean AVAILABLE = true;
    volatile String state = "off";
    private final RemoteService s;
    private final SharedPreferences prefs;
    private final Handler act;
    private volatile Adb adb;

    Direct(RemoteService s, SharedPreferences prefs, Handler act) { this.s = s; this.prefs = prefs; this.act = act; }
    void close() { Adb a = adb; adb = null; if (a != null) a.close(); }

    /** @param ask true = Android may show its "Allow debugging?" question on the TV */
    void start(boolean ask) {
        Adb old = adb;
        adb = null;
        if (old != null) old.close();
        try {
            adb = connect(prefs, this, "exec:CLASSPATH='" + s.getPackageCodePath()
                    + "' exec app_process /system/bin in.rishik.tvreceiver.Injector", ask);
            adb.start();
        } catch (GeneralSecurityException e) { state = "off"; }
    }
    /**
     * Turns this service on. Many TVs have no accessibility page to do it from, so once you have
     * allowed debugging on the TV, the setting is changed there. Other services stay as they are.
     */
    static void turnOn(final SharedPreferences p, final Said said) {
        new Thread() { @Override public void run() {              // making the key takes a moment on a TV
            try {
                turningOn(p, new Adb.Events() { @Override public void onAdb(String s) {
                    if (s.equals("ready")) p.edit().putBoolean("full", true).apply();
                    said.onAdb(s);
                }}).start();
            } catch (GeneralSecurityException e) { said.onAdb("off"); }
        }}.start();
    }
    interface Said { void onAdb(String s); }
    private static Adb turningOn(SharedPreferences p, Adb.Events ev) throws GeneralSecurityException {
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
    @Override public void onAdb(String now) {
        if (Thread.currentThread() != adb) return;          // an older connection finishing
        state = now;
        if (now.equals("ready")) prefs.edit().putBoolean("full", true).apply();
        // After a restart the port can take a while to open, and it closes if debugging is switched off and on
        else if (!now.equals("waiting") && !now.equals("denied") && prefs.getBoolean("full", false)) {
            act.removeCallbacks(again);
            act.postDelayed(again, 15000);
        }
    }
    private final Runnable again = new Runnable() { @Override public void run() { if (RemoteService.me == s && !state.equals("ready")) start(false); } };
    boolean send(String line) { Adb a = adb; return a != null && a.send(line); }
}
