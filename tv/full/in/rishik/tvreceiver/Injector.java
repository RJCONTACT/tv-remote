package in.rishik.tvreceiver;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import java.io.*;
import java.lang.reflect.Method;

/**
 * Presses real keys. The TV app starts this through the TV's own debugging port, because Android
 * doesn't let ordinary apps press the arrow keys. It reads one command per line and ends with the connection.
 *   K 19        press key 19          L 23      hold key 23
 *   W 48 69     type characters, each written as a hexadecimal number
 */
public class Injector {
    private static Object manager;
    private static Method inject;

    public static void main(String[] a) throws Exception {
        Class<?> c;
        try { c = Class.forName("android.hardware.input.InputManagerGlobal"); }      // Android 14 and later
        catch (ClassNotFoundException e) { c = Class.forName("android.hardware.input.InputManager"); }
        manager = c.getMethod("getInstance").invoke(null);
        inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        System.out.println("READY");
        System.out.flush();
        for (String l; (l = in.readLine()) != null; ) {
            try {
                String[] f = l.trim().split(" ");
                if (f[0].equals("K")) press(Integer.parseInt(f[1]), false);
                else if (f[0].equals("L")) press(Integer.parseInt(f[1]), true);
                else if (f[0].equals("W")) type(f);
            } catch (Exception e) { System.err.println(e); }
        }
    }

    private static void send(KeyEvent e) throws Exception { inject.invoke(manager, e, 0); }

    private static void press(int code, boolean hold) throws Exception {
        long t = SystemClock.uptimeMillis();
        send(event(t, t, KeyEvent.ACTION_DOWN, code, 0, 0));
        if (hold) {
            Thread.sleep(600);
            send(event(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, 1, KeyEvent.FLAG_LONG_PRESS));
        }
        send(event(t, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, 0));
    }
    private static KeyEvent event(long down, long now, int action, int code, int repeat, int flags) {
        return new KeyEvent(down, now, action, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                flags | KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD);
    }
    private static void type(String[] f) throws Exception {
        KeyCharacterMap map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        for (int i = 1; i < f.length; i++) {
            KeyEvent[] keys = map.getEvents(new char[]{(char) Integer.parseInt(f[i], 16)});
            if (keys != null) for (KeyEvent k : keys) send(KeyEvent.changeTimeRepeat(k, SystemClock.uptimeMillis(), 0));
        }
    }
}
