package in.rishik.tvreceiver;

import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.security.interfaces.*;
import java.util.LinkedList;
import javax.crypto.Cipher;

/**
 * A very small debugging client that only ever talks to this same TV, to start Injector.
 * No Android code in here, so it can be tested on a computer.
 */
public class Adb extends Thread {
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            CLSE = 0x45534c43, WRTE = 0x45545257;
    private static final int[] SHA1 = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    public interface Events {
        /** ready, waiting (for you to allow it on the TV), denied, off (no debugging port), lost */
        void onAdb(String state);
    }

    private final Events ev;
    private final KeyPair key;
    private final String base64Key, command;
    private final boolean ask;
    private final LinkedList<String> out = new LinkedList<String>();
    private final Socket sock = new Socket();
    private OutputStream os;
    private int remote;
    private boolean ready, busy;

    /** @param publicKey publicKey(key) in base64. @param ask false = stay quiet unless already allowed */
    public Adb(Events ev, KeyPair key, String publicKey, String command, boolean ask) {
        super("tv-adb");
        this.ev = ev; this.key = key; this.base64Key = publicKey; this.command = command; this.ask = ask;
        setDaemon(true);
    }

    public synchronized boolean send(String line) {
        if (!ready) return false;
        if (out.size() > 200) out.clear();           // the TV froze: don't replay a pile of old presses
        out.add(line);
        try { flush(); } catch (IOException e) { close(); return false; }
        return true;
    }
    public void close() { try { sock.close(); } catch (IOException ignored) {} }

    /** Only one packet may be on its way, so presses made meanwhile travel together in the next one. */
    private synchronized void flush() throws IOException {
        if (busy || out.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        while (!out.isEmpty() && b.length() + out.getFirst().length() < 4000) b.append(out.removeFirst()).append('\n');
        busy = true;
        write(WRTE, 1, remote, b.toString().getBytes("UTF-8"));
    }

    @Override public void run() {
        String end = "off";
        try {
            sock.connect(new InetSocketAddress("127.0.0.1", 5555), 2000);
            sock.setTcpNoDelay(true);
            sock.setSoTimeout(ask ? 90000 : 10000);
            os = sock.getOutputStream();
            DataInputStream is = new DataInputStream(new BufferedInputStream(sock.getInputStream()));
            write(CNXN, 0x01000000, 4096, "host::\0".getBytes("UTF-8"));
            end = "denied";
            boolean signed = false;
            StringBuilder said = new StringBuilder();
            while (true) {
                byte[] h = new byte[24];
                is.readFully(h);
                ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
                int cmd = b.getInt(), a0 = b.getInt();
                b.getInt();
                int len = b.getInt();
                if (len < 0 || len > 1 << 20) throw new IOException("bad packet");
                byte[] d = new byte[len];
                is.readFully(d);
                if (cmd == AUTH) {
                    if (!signed) { signed = true; write(AUTH, 2, 0, sign(d)); }
                    else if (ask) { ev.onAdb("waiting"); write(AUTH, 3, 0, (base64Key + " tv-remote\0").getBytes("UTF-8")); }
                    else return;
                } else if (cmd == CNXN) {
                    write(OPEN, 1, 0, (command + "\0").getBytes("UTF-8"));
                } else if (cmd == OKAY) {
                    synchronized (this) { remote = a0; busy = false; if (ready) flush(); }
                } else if (cmd == WRTE) {
                    write(OKAY, 1, a0, new byte[0]);
                    if (!ready && said.append(new String(d, "UTF-8")).indexOf("READY") >= 0) {
                        sock.setSoTimeout(0);
                        synchronized (this) { remote = a0; ready = true; }
                        end = "lost";
                        ev.onAdb("ready");
                    }
                } else if (cmd == CLSE) return;
            }
        } catch (Exception ignored) {
        } finally {
            synchronized (this) { ready = false; }
            close();
            ev.onAdb(end);
        }
    }

    private synchronized void write(int cmd, int a0, int a1, byte[] d) throws IOException {
        int sum = 0;
        for (byte x : d) sum += x & 255;
        ByteBuffer b = ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(cmd).putInt(a0).putInt(a1).putInt(d.length).putInt(sum).putInt(~cmd).put(d);
        os.write(b.array());
    }
    private byte[] sign(byte[] token) throws Exception {
        byte[] m = new byte[SHA1.length + token.length];
        for (int i = 0; i < SHA1.length; i++) m[i] = (byte) SHA1[i];
        System.arraycopy(token, 0, m, SHA1.length, token.length);
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, key.getPrivate());
        return c.doFinal(m);
    }

    /** The key in the layout Android's debugging expects (before base64). */
    public static byte[] publicKey(RSAPublicKey k) {
        BigInteger n = k.getModulus(), word = BigInteger.ONE.shiftLeft(32);
        ByteBuffer b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64).putInt(n.modInverse(word).negate().mod(word).intValue());
        b.put(little(n)).put(little(BigInteger.ONE.shiftLeft(4096).mod(n)));
        b.putInt(k.getPublicExponent().intValue());
        return b.array();
    }
    private static byte[] little(BigInteger v) {
        byte[] big = v.toByteArray(), r = new byte[256];
        for (int i = 0; i < 256 && i < big.length; i++) r[i] = big[big.length - 1 - i];
        return r;
    }
}
