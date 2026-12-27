package in.rishik.tvreceiver;

import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.*;
import javax.crypto.spec.*;

/**
 * Listens on the home network for the phone. No Android code in here, so it can be tested on a computer.
 * It is the other half of Link.java in the phone app; the two must speak the same language.
 */
public class Server {
    public static final int PORT = 48766;
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";   // 32 letters, no 0 O 1 I

    public interface Events {
        /** One message from the phone, already decrypted. Called on a network thread. */
        void onMessage(byte[] m);
        /** The phone's address, or null when it has gone. */
        void onPhone(String ip);
        /** TV name, limited flag, "w,h" - separated by tabs */
        String info();
    }

    private final Events ev;
    private final String id, name;
    private final AtomicInteger clients = new AtomicInteger();
    private final Object lock = new Object();
    private volatile byte[] master;
    private volatile Client active;            // the one phone in control
    private volatile boolean closed;
    private ServerSocket tcp;
    private DatagramSocket udp;

    public Server(Events ev, String id, String name) { this.ev = ev; this.id = id; this.name = name; }

    public static String randomText(int n) {
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        while (n-- > 0) b.append(LETTERS.charAt(r.nextInt(32)));
        return b.toString();
    }

    /** Also used to change the code: the connected phone is dropped and needs the new one. */
    public void code(String code) throws Exception {
        PBEKeySpec p = new PBEKeySpec(code.toCharArray(), "tv-remote-v1".getBytes("UTF-8"), 100000, 256);
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(p).getEncoded();
        synchronized (lock) { master = k; if (active != null) active.close(); }
    }

    public void start() throws IOException {
        tcp = new ServerSocket();
        tcp.setReuseAddress(true);
        tcp.bind(new InetSocketAddress(PORT));
        udp = new DatagramSocket(PORT);
        thread("tv-accept", new Runnable() { public void run() { accept(); } });
        thread("tv-finder", new Runnable() { public void run() { answer(); } });
    }
    public void stop() {
        closed = true;
        try { if (tcp != null) tcp.close(); } catch (IOException ignored) {}
        if (udp != null) udp.close();
        Client c = active;
        if (c != null) c.close();
    }
    public boolean connected() { return active != null; }

    /** Tells the phone whether a text box is selected: 0 = no, 1 = yes, 2 = password */
    public void field(int kind) {
        Client c = active;
        if (c != null) try { c.send("E" + kind); } catch (Exception e) { c.close(); }
    }

    /** Something the phone asked for: L = the apps on this TV, I = one app's picture. False when the phone has gone. */
    public boolean tell(String t) {
        Client c = active;
        if (c == null) return false;
        try { c.send(t); return true; } catch (Exception e) { c.close(); return false; }
    }

    private static void thread(String n, Runnable r) { Thread t = new Thread(r, n); t.setDaemon(true); t.start(); }

    private void accept() {
        while (!closed) {
            try {
                final Socket s = tcp.accept();
                if (clients.incrementAndGet() > 16) { clients.decrementAndGet(); s.close(); continue; }
                thread("tv-client", new Runnable() { public void run() {
                    try { new Client(s).serve(); } finally { clients.decrementAndGet(); }
                }});
            } catch (IOException e) { pause(200); }
        }
    }
    /** Answers "is there a TV here?" so you never have to type an address */
    private void answer() {
        byte[] b = new byte[64];
        while (!closed) {
            try {
                DatagramPacket p = new DatagramPacket(b, b.length);
                udp.receive(p);
                if (!new String(b, 0, p.getLength(), "UTF-8").equals("TVR1?")) continue;
                byte[] r = ("TVR1!\t" + id + "\t" + name).getBytes("UTF-8");
                udp.send(new DatagramPacket(r, r.length, p.getSocketAddress()));
            } catch (IOException e) { pause(50); }
        }
    }
    private static void pause(int ms) { try { Thread.sleep(ms); } catch (InterruptedException ignored) {} }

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

    private class Client {
        final Socket s;
        OutputStream os;
        SecretKeySpec tx;
        long sent;
        Client(Socket s) { this.s = s; }

        void close() { try { s.close(); } catch (IOException ignored) {} }

        synchronized void send(String t) throws Exception {
            byte[] d = crypt(Cipher.ENCRYPT_MODE, tx, sent++, t.getBytes("UTF-8")), f = new byte[d.length + 2];
            f[0] = (byte) (d.length >> 8); f[1] = (byte) d.length;
            System.arraycopy(d, 0, f, 2, d.length);
            os.write(f);
        }

        void serve() {
            try {
                s.setSoTimeout(5000);                      // phone pings every 1.5s
                s.setTcpNoDelay(true);
                os = s.getOutputStream();
                DataInputStream is = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                byte[] hi = new byte[20], me = new byte[20];
                is.readFully(hi);
                if (hi[0] != 'T' || hi[1] != 'V' || hi[2] != 'R' || hi[3] != '1') return;
                new SecureRandom().nextBytes(me);
                System.arraycopy(hi, 0, me, 0, 4);
                byte[] mk = master;
                if (mk == null) return;
                os.write(me);
                SecretKeySpec rx = derive(mk, "c2s", hi, me);
                tx = derive(mk, "s2c", hi, me);
                for (long n = 0; ; n++) {
                    int len = is.readUnsignedShort();
                    if (len < 17 || len > 9000 || (n == 0 && len != 18)) return;
                    byte[] d = new byte[len];
                    is.readFully(d);
                    byte[] m;
                    try { m = crypt(Cipher.DECRYPT_MODE, rx, n, d); }
                    catch (Exception e) {
                        if (n == 0) { pause(1000); os.write(new byte[2]); }     // wrong pairing code
                        return;
                    }
                    if (n == 0) {
                        if (m[0] != 'H') return;
                        Client old;
                        synchronized (lock) {
                            if (mk != master) return;      // the code was changed while this phone was joining
                            old = active; active = this;
                        }
                        if (old != null) try { old.send("G"); } catch (Exception ignored) {}   // newest phone wins
                        ev.onMessage(new byte[]{'X'});
                        ev.onPhone(s.getInetAddress().getHostAddress());
                        send("W\t" + ev.info());
                    } else if (m[0] == 'P') send("O\t" + ev.info());
                    else if (active == this) ev.onMessage(m);
                }
            } catch (Exception ignored) {
            } finally {
                close();
                boolean mine;
                synchronized (lock) { mine = active == this; if (mine) active = null; }
                if (mine) { ev.onMessage(new byte[]{'X'}); ev.onPhone(null); }   // never leave a press stuck down
            }
        }
    }
}
