package in.rishik.tvreceiver;

import android.content.SharedPreferences;
import android.os.Handler;

/** The Play Store version has no debugging connection, so this does nothing. */
class Direct {
    static final boolean AVAILABLE = false;
    final String state = "off";
    Direct(RemoteService s, SharedPreferences prefs, Handler act) {}
    void start(boolean ask) {}
    void close() {}
    boolean send(String line) { return false; }
    static void turnOn(SharedPreferences p, Said said) {}
    interface Said { void onAdb(String s); }
}
