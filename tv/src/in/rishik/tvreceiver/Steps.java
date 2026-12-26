package in.rishik.tvreceiver;

/** Turns finger movement on the phone's scroll strip into whole steps. No Android code, so it can be tested on a computer. */
class Steps {
    static final int SIZE = 240;                // what the phone sends for one tap on the strip
    private int sum;
    private long last;

    /** @return how many steps to take now: above 0 is up, below 0 is down */
    int add(int d, long ms) {
        if (ms - last > 600 || (d > 0) != (sum > 0)) sum = 0;      // a new drag, or a change of direction
        last = ms;
        sum += d;
        int n = sum / SIZE;
        sum -= n * SIZE;
        return n;
    }
}
