package in.rishik.tvremote;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * The encrypted connection to the TV. No Android code in here, so it can be tested on a computer.
 * Figma analogy: this is the prototype "noodle" between a button on the phone and what happens on the TV.
 */
public class Link {
    public static final int PORT = 48766;

    public interface Events {
        /** searching, connected, badcode, notfound, lost, taken */
        void onStatus(String state);
        /** TV name, limited flag (1 = only basic control), "w,h" of its screen */
        void onInfo(String[] parts);
        void onAddress(String ip);
        /** 0 = left a text box, 1 = in a text box, 2 = in a password box */
        void onField(int kind);
        /** L = the apps on the TV, I = one app's picture */
        void onMore(String[] parts);
    }
    /** Makes sure traffic leaves over Wi-Fi even if mobile data or a VPN is on. */
    public interface Binder { void bind(Socket s); void bind(DatagramSocket s); }

    private final Events ev;
    private final Binder binder;
    private final LinkedList<byte[]> out = new LinkedList<byte[]>();
    private Worker worker;

    public Link(Events ev, Binder binder) { this.ev = ev; this.binder = binder; }

    // ---------- Finding TVs ----------
    /** Returns {id, name, ip} for every TV running the app. */
    public static List<String[]> discover(Binder binder, int ms) {
        LinkedHashMap<String, String[]> found = new LinkedHashMap<String, String[]>();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            if (binder != null) binder.bind(s);
            Set<InetAddress> to = new LinkedHashSet<InetAddress>();
            to.add(InetAddress.getByName("255.255.255.255"));
            try {
                for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                    if (n.isUp()) for (InterfaceAddress a : n.getInterfaceAddresses())
                        if (a.getBroadcast() != null) to.add(a.getBroadcast());
            } catch (Exception ignored) {}
            byte[] q = "TVR1?".getBytes("UTF-8"), b = new byte[512];
            long end = System.nanoTime() + ms * 1000000L, again = 0;
            while (System.nanoTime() < end) {
                if (System.nanoTime() >= again) {           // ask more than once: Wi-Fi drops broadcasts
                    for (InetAddress a : to)
                        try { s.send(new DatagramPacket(q, q.length, a, PORT)); } catch (IOException ignored) {}
                    again = System.nanoTime() + 250000000L;
                }
                s.setSoTimeout(100);
                DatagramPacket p = new DatagramPacket(b, b.length);
                try { s.receive(p); } catch (SocketTimeoutException e) { continue; }
                String[] f = new String(b, 0, p.getLength(), "UTF-8").split("\t");
                if (f.length == 3 && f[0].equals("TVR1!"))
                    found.put(f[1], new String[]{f[1], f[2], p.getAddress().getHostAddress()});
            }
        } catch (Exception ignored) {
        } finally { if (s != null) s.close(); }
        return new ArrayList<String[]>(found.values());
    }

    // ---------- Start and stop ----------
    public synchronized void start(String id, String ip, String code) {
        stop();
        worker = new Worker(id, ip, code);
        worker.start();
    }
    public synchronized void stop() {
        if (worker != null) worker.quit();
        worker = null;
        synchronized (out) { out.clear(); }
    }

    // ---------- Messages ----------
    public void point(int screen, double x, double y) {
        byte[] m = new byte[10];
        m[0] = 'M'; m[1] = (byte) screen;
        put32(m, 2, (int) Math.round(x * 1e6)); put32(m, 6, (int) Math.round(y * 1e6));
        send(m);
    }
    public void scroll(int v, int h) { send(pair('S', v, h)); }
    public void button(int b, boolean down) { send(new byte[]{'B', (byte) b, (byte) (down ? 1 : 0)}); }
    public void key(int k) { send(new byte[]{'K', (byte) k}); }
    public void power(int p) { send(new byte[]{'Z', (byte) p}); }
    public void releaseAll() { send(new byte[]{'X'}); }
    /** Asks for the TV's apps. TVs with an older app ignore it. */
    public void apps(boolean pictures) { send(new byte[]{(byte) (pictures ? 'I' : 'L')}); }
    public void open(String id) {
        try { byte[] u = id.getBytes("UTF-8"), m = new byte[u.length + 1]; m[0] = 'A'; System.arraycopy(u, 0, m, 1, u.length); send(m); }
        catch (UnsupportedEncodingException ignored) {}
    }
    public void backspace(int n) {
        for (; n > 0; n -= 1000) { int c = Math.min(n, 1000); send(new byte[]{'D', (byte) (c >> 8), (byte) c}); }
    }
    public void text(String t) {
        for (int i = 0; i < t.length(); ) {
            int end = Math.min(t.length(), i + 1000);
            if (end < t.length() && Character.isHighSurrogate(t.charAt(end - 1))) end--;  // keep emoji whole
            try {
                byte[] u = t.substring(i, end).getBytes("UTF-8"), m = new byte[u.length + 1];
                m[0] = 'T'; System.arraycopy(u, 0, m, 1, u.length); send(m);
            } catch (UnsupportedEncodingException e) { return; }
            i = end;
        }
    }

    private static byte[] pair(char t, int a, int b) {
        a = lim(a); b = lim(b);
        return new byte[]{(byte) t, (byte) (a >> 8), (byte) a, (byte) (b >> 8), (byte) b};
    }
    private static int lim(int v) { return Math.max(-32000, Math.min(32000, v)); }
    private static int get16(byte[] m, int i) { return (short) ((m[i] & 255) << 8 | (m[i + 1] & 255)); }
    private static void put32(byte[] m, int i, int v) {
        m[i] = (byte) (v >> 24); m[i + 1] = (byte) (v >> 16); m[i + 2] = (byte) (v >> 8); m[i + 3] = (byte) v;
    }

    private void send(byte[] m) {
        Worker w = worker;
        if (w == null || !w.ready) return;   // offline: drop it, never replay old clicks later
        synchronized (out) {
            byte[] last = out.isEmpty() ? null : out.getLast();
            // If Wi-Fi hiccups, merge queued movement so the pointer catches up instantly
            if (last != null && last[0] == m[0] && m[0] == 'M') out.removeLast();
            else if (last != null && last[0] == m[0] && m[0] == 'S') {
                out.removeLast();
                m = pair((char) m[0], get16(last, 1) + get16(m, 1), get16(last, 3) + get16(m, 3));
            }
            out.add(m);
            out.notify();
        }
    }

    static byte[] masterKey(String code) throws Exception {
        PBEKeySpec p = new PBEKeySpec(code.toCharArray(), "tv-remote-v1".getBytes("UTF-8"), 100000, 256);
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded();
    }
    private static SecretKeySpec derive(byte[] k, String label, byte[] a, byte[] b) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(k, "HmacSHA256"));
        m.update(label.getBytes("UTF-8")); m.update(a, 4, 16);
        return new SecretKeySpec(m.doFinal(Arrays.copyOfRange(b, 4, 20)), "AES");
    }
    private static byte[] crypt(int mode, SecretKeySpec k, long n, byte[] d) throws Exception {
        byte[] iv = new byte[12];
        for (int i = 0; i < 8; i++) iv[11 - i] = (byte) (n >> (8 * i));
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, k, new GCMParameterSpec(128, iv));
        return c.doFinal(d);
    }

    // ---------- Connection thread: connects, and keeps reconnecting ----------
    private class Worker extends Thread {
        final String id, code;
        String ip;
        volatile boolean ready, quit;
        volatile Socket sock;

        Worker(String id, String ip, String code) { super("tv-link"); this.id = id; this.ip = ip; this.code = code; setDaemon(true); }

        void quit() {
            quit = true; ready = false; interrupt();
            final Socket s = sock;
            // Closing a socket counts as network use, which Android bans on the screen's thread
            if (s != null) new Thread() { public void run() { try { s.close(); } catch (IOException ignored) {} } }.start();
        }
        void status(String s) { if (!quit) ev.onStatus(s); }

        public void run() {
            byte[] master;
            try { master = masterKey(code); } catch (Exception e) { status("notfound"); return; }
            int fails = 0;
            while (!quit) {
                if (fails == 0) status("searching");
                boolean was = false;
                try {
                    // The router may have given the TV a new address, so look it up by id first
                    if (id.length() > 0) for (String[] p : discover(binder, 500))
                        if (p[0].equals(id) && !p[2].equals(ip)) { ip = p[2]; if (!quit) ev.onAddress(ip); }
                    if (quit) return;
                    was = session(master);
                } catch (BadCode e) { status("badcode"); return;
                } catch (Exception ignored) {
                } finally {
                    was |= ready; ready = false;
                    synchronized (out) { if (worker == this || worker == null) out.clear(); }
                    try { if (sock != null) sock.close(); } catch (IOException ignored) {}
                }
                if (quit) return;
                if (was) { fails = 0; status("lost"); } else if (++fails == 3) status("notfound");
                try { sleep(was ? 200 : 1000); } catch (InterruptedException e) { return; }
            }
        }

        boolean session(byte[] master) throws Exception {
            Socket s = new Socket();
            sock = s;
            if (binder != null) binder.bind(s);
            s.connect(new InetSocketAddress(ip, PORT), 2500);
            s.setTcpNoDelay(true);
            s.setSoTimeout(5000);            // the TV answers every ping, so 5s of silence = gone
            final OutputStream os = s.getOutputStream();
            DataInputStream is = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            byte[] me = new byte[20], pc = new byte[20];
            new SecureRandom().nextBytes(me);
            me[0] = 'T'; me[1] = 'V'; me[2] = 'R'; me[3] = '1';
            os.write(me);
            is.readFully(pc);
            if (pc[0] != 'T' || pc[3] != '1') throw new IOException("not our app");
            final SecretKeySpec tx = derive(master, "c2s", me, pc), rx = derive(master, "s2c", me, pc);
            write(os, crypt(Cipher.ENCRYPT_MODE, tx, 0, new byte[]{'H', 1}));
            long n = 0;
            Thread writer = null;
            try {
                while (!quit) {
                    int len = is.readUnsignedShort();
                    if (len == 0 && n == 0) throw new BadCode();
                    byte[] d = new byte[len];
                    is.readFully(d);
                    String t = new String(crypt(Cipher.DECRYPT_MODE, rx, n++, d), "UTF-8");
                    if (writer == null) {
                        synchronized (out) { out.clear(); }
                        ready = true;
                        status("connected");
                        writer = new Thread("tv-writer") { public void run() { pump(os, tx); } };
                        writer.setDaemon(true);
                        writer.start();
                    }
                    if (quit) break;
                    if (t.charAt(0) == 'G') { ready = false; status("taken"); quit = true; break; }  // another phone took over
                    if (t.charAt(0) == 'E') ev.onField(t.charAt(1) - '0');
                    else if (t.charAt(0) == 'L' || t.charAt(0) == 'I') ev.onMore(t.split("\t", -1));
                    else ev.onInfo(t.substring(2).split("\t"));
                }
            } finally { if (writer != null) writer.interrupt(); }
            return true;
        }

        void pump(OutputStream os, SecretKeySpec tx) {
            long n = 1, ping = 0;
            try {
                while (!quit) {
                    byte[] m = null;
                    synchronized (out) {
                        long wait = ping - System.nanoTime() / 1000000L;
                        if (out.isEmpty() && wait > 0) out.wait(wait);
                        if (!out.isEmpty()) m = out.removeFirst();
                    }
                    if (m != null) write(os, crypt(Cipher.ENCRYPT_MODE, tx, n++, m));
                    if (System.nanoTime() / 1000000L >= ping) {
                        write(os, crypt(Cipher.ENCRYPT_MODE, tx, n++, new byte[]{'P'}));
                        ping = System.nanoTime() / 1000000L + 1500;
                    }
                }
            } catch (InterruptedException e) {
            } catch (Exception e) { try { sock.close(); } catch (IOException ignored) {} }
        }
        void write(OutputStream os, byte[] d) throws IOException {
            byte[] f = new byte[d.length + 2];
            f[0] = (byte) (d.length >> 8); f[1] = (byte) d.length;
            System.arraycopy(d, 0, f, 2, d.length);
            os.write(f);
        }
    }
    private static class BadCode extends Exception {}
}
