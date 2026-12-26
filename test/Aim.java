/** Checks calibration with a pretend phone. Compiled once against each app's Pointer. */
public class Aim {
  static Pointer p; static long t = 1000000000L; static int bad;
  static float[] mat(double yaw, double pitch) {     // phone pointing yaw degrees right and pitch degrees up
    double a = Math.toRadians(yaw), b = Math.toRadians(pitch);
    double[] f = {Math.sin(a) * Math.cos(b), Math.cos(a) * Math.cos(b), Math.sin(b)}, r = {Math.cos(a), -Math.sin(a), 0};
    double[] u = {r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0]};
    return new float[]{(float) r[0], (float) f[0], (float) u[0], (float) r[1], (float) f[1], (float) u[1], (float) r[2], (float) f[2], (float) u[2]};
  }
  static void go(double yaw, double pitch) { for (int i = 0; i < 200; i++) p.update(mat(yaw, pitch), t += 10000000L); }
  static void want(String n, double x, double y) { boolean ok = Math.abs(p.x - x) < .03 && Math.abs(p.y - y) < .03; if (!ok) bad++;
    System.out.printf("%s %s: %.2f, %.2f (want %.2f, %.2f)%n", ok ? "ok   " : "FAIL ", n, p.x, p.y, x, y); }
  public static void main(String[] a) {
    for (int[] s : new int[][]{{3840, 1080}, {1280, 720}}) {
      p = new Pointer(); p.speed(5); p.area(s[0], s[1]); System.out.println(s[0] + "x" + s[1]);
      go(0, 10); go(9.5, 10); want("points right", .5, 0);
      p.aim(true); go(30, 14); want("holds still while you aim", .5, 0);
      p.aim(false); go(30, 14); want("stays put when you let go", .5, 0);
      go(20.5, 14); want("then follows your aim, left 9.5", 0, 0);
      go(30, 14); want("and comes back to the same spot", .5, 0);
      p.quiet(true); go(70, -40); want("Settings open: pointer waits", .5, 0);
      p.quiet(false); go(20.5, 14); want("Settings closed: still calibrated", 0, 0);
      p.quiet(true); go(80, 14); p.quiet(false); go(80, 14); go(80, 14); go(70.5, 14); boolean ok = p.x < .6; if (!ok) bad++;
      System.out.println((ok ? "ok   " : "FAIL ") + " Settings closed while turned away: not stuck, x " + p.x);
      p.recentre(); go(0, 0); go(30, 0); want("stops at the edge", 1, 0);
      p.aim(true); p.aim(false); go(30, 0); want("quick tap doesn't move it", 1, 0);
      go(20.5, 0); want("works from the edge", .5, 0);
      p.recentre(); go(0, 0); want("fresh connection starts in the middle", 0, 0);
    }
    System.out.println(bad == 0 ? "ALL PASSED" : bad + " FAILED"); System.exit(bad);
  }
}
