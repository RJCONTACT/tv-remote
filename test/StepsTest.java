package in.rishik.tvreceiver;
public class StepsTest {
    static int bad;
    static void is(String t, int got, int want) { if (got != want) bad++; System.out.println((got == want ? "ok   " : "FAIL ") + t + ": " + got); }
    static int drag(Steps s, int each, int times, long at) { int n = 0; for (int i = 0; i < times; i++) n += s.add(each, at + i * 16); return n; }
    public static void main(String[] a) {
        Steps s = new Steps();
        is("tap top half", s.add(240, 1000), 1);
        is("tap bottom half", s.add(-240, 1100), -1);
        is("tap again", s.add(-240, 1200), -1);
        is("small nudge does nothing", drag(s, 20, 5, 5000), 0);
        is("later nudge starts fresh", drag(s, 20, 8, 9000), 0);
        is("long drag down the strip", drag(s, 30, 50, 20000), 6);
        is("fast flick in one message", s.add(-1000, 30000), -4);
        is("turning back responds within one step", drag(s, 40, 6, 30050), 1);
        System.out.println(bad == 0 ? "ALL PASSED" : bad + " FAILED");
    }
}
