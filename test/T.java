import in.rishik.tvremote.Link;
import in.rishik.tvreceiver.*;
import java.io.*;
import java.math.BigInteger;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import javax.crypto.Cipher;

/** Runs the phone's connection code against the TV's, and the key presser against a pretend debugging port. */
public class T {
  static int bad;
  static void check(String n, boolean ok) { System.out.println((ok ? "ok    " : "FAIL  ") + n); if (!ok) bad++; }
  static class Log implements Link.Events {
    final List<String> l = Collections.synchronizedList(new ArrayList<String>());
    public void onStatus(String s) { l.add(s); }
    public void onInfo(String[] p) { l.add("info " + Arrays.toString(p)); }
    public void onAddress(String ip) { l.add("addr " + ip); }
    public void onField(int k) { l.add("field " + k); }
    public void onMore(String[] p) { l.add("more " + p.length + " " + p[0] + " " + p[1] + " " + p[p.length - 1].length()); }
  }
  static boolean until(List<String> l, String s) throws Exception { for (int i = 0; i < 100; i++) { if (l.contains(s)) return true; Thread.sleep(80); } System.out.println("   had: " + l); return false; }

  public static void main(String[] a) throws Exception {
    final List<String> got = Collections.synchronizedList(new ArrayList<String>());
    Server s = new Server(new Server.Events() {
      public void onMessage(byte[] m) { try { got.add((char) m[0] + (m[0] == 'T' ? new String(m, 1, m.length - 1, "UTF-8") : Arrays.toString(Arrays.copyOfRange(m, 1, m.length)))); } catch (Exception e) {} }
      public void onPhone(String ip) { got.add("phone " + (ip != null)); }
      public String info() { return "Living room\t0\t1280,720"; }
    }, "ID1", "Living room");
    s.code("ABCD2345"); s.start();
    List<String[]> f = Link.discover(null, 1000);
    int mine = 0; StringBuilder seen = new StringBuilder(); for (String[] t : f) { seen.append(Arrays.toString(t)).append(" "); if (t[0].equals("ID1") && t[1].equals("Living room")) mine++; }
    System.out.println("   found: " + seen);                                   // a real TV on the network may answer too
    check("phone finds the TV", mine == 1);
    String ip = "127.0.0.1"; for (String[] t : f) if (t[0].equals("ID1")) ip = t[2];

    Log w = new Log(); Link x = new Link(w, null); x.start("ID1", ip, "ABCD2346");
    check("wrong code refused", until(w.l, "badcode") && !s.connected() && got.isEmpty());

    Log l = new Log(); Link k = new Link(l, null); k.start("ID1", "10.255.255.1", "ABCD2345");
    check("connects, even after the TV's address changed", until(l.l, "connected") && until(l.l, "addr " + ip));
    check("TV details arrive", until(l.l, "info [Living room, 0, 1280,720]"));
    k.key(3); k.button(0, true); k.button(0, false); k.text("Hello नमस्ते 😀 ₹5"); k.backspace(1500); k.scroll(240, 0); k.power(0);
    check("keys", until(got, "K[3]") && until(got, "B[0, 1]") && until(got, "B[0, 0]"));
    check("text in any language", until(got, "THello नमस्ते 😀 ₹5"));
    check("long delete split", until(got, "D[3, -24]") && until(got, "D[1, -12]"));
    check("scroll and power", until(got, "S[0, -16, 0, 0]") && until(got, "Z[0]"));
    s.field(2); check("password box reported", until(l.l, "field 2"));
    k.apps(false); k.apps(true); k.open("com.example.tv");
    check("asks for apps, opens one", until(got, "L[]") && until(got, "I[]") && until(got, "A" + Arrays.toString("com.example.tv".getBytes())));
    StringBuilder big = new StringBuilder("I\tcom.example.tv\t"); while (big.length() < 59000) big.append("QUJD");
    check("app list and a large picture arrive", s.tell("L\tcom.example.tv\tÉxample\t1") && s.tell(big.toString()) && until(l.l, "more 4 L com.example.tv 1") && until(l.l, "more 3 I com.example.tv " + (big.length() - 17)));
    Thread.sleep(6000); check("stays connected for 6s when idle", s.connected() && !l.l.contains("lost"));

    Log l2 = new Log(); Link k2 = new Link(l2, null); k2.start("ID1", ip, "ABCD2345");
    check("second phone takes over", until(l2.l, "connected") && until(l.l, "taken"));
    s.code("WXYZ6789"); check("new code drops the phone", until(l2.l, "lost") && until(l2.l, "badcode"));

    Socket j = new Socket(ip, Server.PORT); j.getOutputStream().write(new byte[500]); j.setSoTimeout(3000);
    boolean shut; try { shut = j.getInputStream().read() < 0; } catch (SocketTimeoutException e) { shut = false; } catch (IOException e) { shut = true; }
    check("junk is hung up on", shut);
    k2.stop(); s.stop();
    adb(true); adb(false);
    System.out.println(bad == 0 ? "ALL PASSED" : bad + " FAILED"); System.exit(bad);
  }

  /** A pretend TV debugging port that checks the key the way Android does. */
  static void adb(final boolean known) throws Exception {
    KeyPairGenerator g = KeyPairGenerator.getInstance("RSA"); g.initialize(2048);
    final KeyPair key = g.generateKeyPair();
    final List<String> said = Collections.synchronizedList(new ArrayList<String>());
    final ServerSocket ss = new ServerSocket(5555, 1, InetAddress.getByName("127.0.0.1"));
    Thread t = new Thread() { public void run() { try (Socket c = ss.accept()) {
      DataInputStream in = new DataInputStream(c.getInputStream()); OutputStream o = c.getOutputStream();
      byte[] token = new byte[20]; new SecureRandom().nextBytes(token);
      while (true) {
        byte[] h = new byte[24]; in.readFully(h); ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        int cmd = b.getInt(), a0 = b.getInt(), a1 = b.getInt(), n = b.getInt(), sum = b.getInt(), magic = b.getInt();
        byte[] d = new byte[n]; in.readFully(d); int z = 0; for (byte q : d) z += q & 255;
        if (z != sum || magic != ~cmd) said.add("bad packet");
        String name = new String(Arrays.copyOf(h, 4), "UTF-8");
        if (name.equals("CNXN")) put(o, "AUTH", 1, 0, token);
        else if (name.equals("AUTH") && a0 == 2) {
          Cipher v = Cipher.getInstance("RSA/ECB/PKCS1Padding"); v.init(Cipher.DECRYPT_MODE, key.getPublic());
          byte[] m = v.doFinal(d); if (m.length == 35 && Arrays.equals(Arrays.copyOfRange(m, 15, 35), token)) said.add("signed");
          if (known) put(o, "CNXN", 0x01000000, 4096, "device::".getBytes()); else put(o, "AUTH", 1, 0, token);
        } else if (name.equals("AUTH") && a0 == 3) {
          String p = new String(d, "UTF-8"); ByteBuffer k = ByteBuffer.wrap(Base64.getDecoder().decode(p.split(" ")[0])).order(ByteOrder.LITTLE_ENDIAN);
          int words = k.getInt(); long inv = k.getInt() & 0xffffffffL; byte[] mod = new byte[256], rr = new byte[256]; k.get(mod); k.get(rr); int e = k.getInt();
          BigInteger N = big(mod), W = BigInteger.ONE.shiftLeft(32);
          boolean ok = words == 64 && e == 65537 && !k.hasRemaining() && N.equals(((RSAPublicKey) key.getPublic()).getModulus())
            && N.multiply(BigInteger.valueOf(inv)).mod(W).equals(W.subtract(BigInteger.ONE)) && big(rr).equals(BigInteger.ONE.shiftLeft(4096).mod(N));
          said.add(ok ? "key ok" : "key wrong"); put(o, "CNXN", 0x01000000, 4096, "device::".getBytes());
        } else if (name.equals("OPEN")) { said.add(new String(d, 0, n - 1)); put(o, "OKAY", 7, a0, new byte[0]); put(o, "WRTE", 7, a0, "READY\n".getBytes()); }
        else if (name.equals("WRTE")) { said.add("in " + new String(d)); Thread.sleep(150); put(o, "OKAY", 7, a0, new byte[0]); }
      }
    } catch (Exception e) {} } };
    t.start();
    final List<String> st = Collections.synchronizedList(new ArrayList<String>());
    Adb x = new Adb(new Adb.Events() { public void onAdb(String q) { st.add(q); } }, key, Base64.getEncoder().encodeToString(Adb.publicKey((RSAPublicKey) key.getPublic())), "exec:go", !known);
    x.start();
    String who = known ? "known key: " : "first time: ";
    check(who + "key presser starts", until(st, "ready") && said.contains("signed") && said.contains("exec:go"));
    if (!known) check(who + "asks on the TV with a valid key", st.contains("waiting") && said.contains("key ok"));
    for (int i = 0; i < 20; i++) x.send("K " + i);
    Thread.sleep(900); StringBuilder all = new StringBuilder(), want = new StringBuilder(); for (String q : said) if (q.startsWith("in ")) all.append(q.substring(3));
    for (int i = 0; i < 20; i++) want.append("K ").append(i).append('\n');
    check(who + "presses arrive in order, none lost", all.toString().equals(want.toString()) && !said.contains("bad packet"));
    x.close(); check(who + "notices when it is cut off", until(st, "lost") && !x.send("K 1")); ss.close(); t.join(2000);
  }
  static BigInteger big(byte[] l) { byte[] b = new byte[l.length]; for (int i = 0; i < b.length; i++) b[i] = l[l.length - 1 - i]; return new BigInteger(1, b); }
  static void put(OutputStream o, String c, int a, int b, byte[] d) throws IOException {
    int s = 0; for (byte x : d) s += x & 255; int cmd = ByteBuffer.wrap(c.getBytes()).order(ByteOrder.LITTLE_ENDIAN).getInt();
    o.write(ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN).putInt(cmd).putInt(a).putInt(b).putInt(d.length).putInt(s).putInt(~cmd).put(d).array());
  }
}
