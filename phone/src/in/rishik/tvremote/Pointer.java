package in.rishik.tvremote;

/**
 * Turns the way the phone is held into a spot on the screen, like a laser from its top edge.
 * Figma analogy: x and y are a layer's position inside a Frame, and the edges act as Constraints.
 */
public class Pointer {
    public double x, y;                 // -1..1 across the screen; y uses the same scale as x
    private double half = 19, ratio = 9 / 32.0;   // degrees from centre to edge; height / width
    private double[] f, r, u;           // forward, right, up at the moment of centring
    private double offX, offY, lastX, lastY, moved;
    private boolean pressed, frozen, aiming, keep, quiet, away;
    private long pressNs, thawNs, lastNs, awayNs;
    private final Euro ex = new Euro(), ey = new Euro();

    public synchronized void speed(double s) { half = 32 - 2.6 * Math.max(1, Math.min(10, s)); }
    public synchronized void area(int w, int h) { if (w > 0 && h > 0) ratio = (double) h / w; }
    public synchronized void recentre() { f = null; keep = false; }
    /** Keeps track of the phone without moving the pointer, so a calibration survives opening Settings. */
    public synchronized void quiet(boolean on) { if (quiet && !on) { away = true; awayNs = lastNs; } quiet = on; }
    /** While true the pointer holds still, so you can aim at it. Letting go matches your aim to where it is. */
    public synchronized void aim(boolean on) { if (aiming && !on) { f = null; keep = true; } aiming = on; }

    /** A thumb press nudges the phone, so the pointer holds still until you clearly start to drag. */
    public synchronized void press() { pressed = frozen = true; moved = 0; pressNs = lastNs; }
    public synchronized void release() { pressed = false; frozen = true; moved = 0; thawNs = lastNs + 130000000L; }

    /** R is Android's 3x3 rotation matrix. Returns true if the pointer has a new position to send. */
    public synchronized boolean update(float[] R, long ns) {
        if (aiming) { lastNs = ns; return false; }
        double[] v = {R[1], R[4], R[7]};                       // where the phone's top edge points
        if (f != null && ns - lastNs > 1000000000L) f = null;  // sensor was asleep: start afresh
        double dt = Math.max(0.002, Math.min(0.1, (ns - lastNs) / 1e9));
        lastNs = ns;
        if (f == null) {
            f = v;
            r = cross(v, new double[]{0, 0, 1});
            if (len(r) < 0.35) r = new double[]{R[0], R[3], R[6]};   // held almost straight up or down
            double d = dot(r, f);
            for (int i = 0; i < 3; i++) r[i] -= d * f[i];
            d = len(r);
            for (int i = 0; i < 3; i++) r[i] /= d;
            u = cross(r, f);
            if (!keep) x = y = 0;
            keep = away = false;
            offX = -x * half; offY = -y * half; lastX = lastY = 0;
            ex.reset(); ey.reset(); frozen = pressed;
            return true;
        }
        double fwd = dot(v, f);
        if (fwd < 0.17) return false;                          // turned right away from the screen
        double ax = ex.next(Math.toDegrees(Math.atan2(dot(v, r), fwd)), dt);
        double ay = ey.next(-Math.toDegrees(Math.atan2(dot(v, u), fwd)), dt);
        double dx = ax - lastX, dy = ay - lastY;
        lastX = ax; lastY = ay;
        if (quiet) return false;
        if (frozen) {
            moved += Math.hypot(dx, dy) > 0.02 ? Math.hypot(dx, dy) : 0;
            boolean thaw = pressed ? moved > 2.5 || ns - pressNs > 450000000L : ns >= thawNs;
            if (!thaw) { offX += dx; offY += dy; return false; }
            frozen = false;
        }
        double nx = (ax - offX) / half, ny = (ay - offY) / half;
        if (away) {                                            // back from Settings: give you 2s to aim at the screen again
            if (Math.abs(nx) <= 1 && Math.abs(ny) <= ratio || ns - awayNs > 2000000000L) away = false;
            else return false;
        }
        // Overshooting an edge drags the centre along, so turning back responds at once.
        // This also quietly cancels sensor drift.
        if (nx > 1) { offX = ax - half; nx = 1; } else if (nx < -1) { offX = ax + half; nx = -1; }
        if (ny > ratio) { offY = ay - half * ratio; ny = ratio; } else if (ny < -ratio) { offY = ay + half * ratio; ny = -ratio; }
        if (Math.abs(nx - x) < 0.0002 && Math.abs(ny - y) < 0.0002) return false;  // still: leave the real mouse alone
        x = nx; y = ny;
        return true;
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static double len(double[] a) { return Math.sqrt(dot(a, a)); }
    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    /** One Euro filter: strong smoothing when the hand is still, almost none when it moves fast. */
    private static class Euro {
        double v, d; boolean set;
        void reset() { set = false; d = 0; }
        double next(double n, double dt) {
            if (!set) { set = true; v = n; return n; }
            d += a(1, dt) * ((n - v) / dt - d);
            v += a(0.9 + 0.25 * Math.abs(d), dt) * (n - v);
            return v;
        }
        static double a(double cut, double dt) { return 1 / (1 + 1 / (2 * Math.PI * cut * dt)); }
    }
}
