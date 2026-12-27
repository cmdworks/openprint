package com.mfc.print;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Run with ./test.sh. */
public class Tests {
    public static void main(String[] args) throws Exception {
        dots();
        job();
        System.out.println("OK");
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static int[] grey(int width, int height, int value) {
        int[] g = new int[width * height];
        Arrays.fill(g, value);
        return g;
    }

    private static int ones(byte[] dots) {
        int n = 0;
        for (byte b : dots) n += Integer.bitCount(b & 0xFF);
        return n;
    }

    private static void dots() {
        int[] row = {0, 255, 150, 255, 255, 255, 255, 255};
        check(Dots.pack(row, 8, 1, 0, false)[0] == (byte) 0x80, "light");
        check(Dots.pack(row, 8, 1, 1, false)[0] == (byte) 0xA0, "normal");
        check(Dots.pack(row, 8, 1, 2, false)[0] == (byte) 0xE0, "dark thickens black, not grey");
        check(Dots.pack(grey(9, 2, 0), 9, 2, 1, false).length == 4, "rows start on a new byte");
        int half = ones(Dots.pack(grey(64, 64, 128), 64, 64, 1, true));
        check(half > 1800 && half < 2300, "mid grey: " + half);
        for (int dark = 0; dark < 3; dark++) {
            check(ones(Dots.pack(grey(64, 64, 255), 64, 64, dark, true)) == 0, "white stays white");
            check(ones(Dots.pack(grey(64, 64, 0), 64, 64, dark, true)) == 4096, "black stays black");
        }
        check(ones(Dots.pack(grey(64, 64, 128), 64, 64, 2, true)) > half, "dark prints more");
        check(Dots.sample(8160, 576) == 8, "50 megapixels");
        check(Dots.sample(400, 576) == 1, "small picture");
        check(Dots.free(5, t -> t < 8) == 8, "a taken name moves on");
        check(Dots.free(5, t -> false) == 5, "a free name is kept");
    }

    /** A printer that answers from a list for each question; the last answer repeats, -1 is silence. */
    private static final class FakeLink implements Link {
        final int[] cover, paper, done;
        int covers, papers, dones, jobs;
        final ArrayDeque<Integer> unread = new ArrayDeque<>();

        FakeLink(int[] cover, int[] paper, int[] done) {
            this.cover = cover;
            this.paper = paper;
            this.done = done;
            unread.add(0x72); // left over from earlier, and must be ignored
        }

        private void reply(int[] from, int at) {
            int b = from[Math.min(at, from.length - 1)];
            if (b >= 0) unread.add(b);
        }

        @Override public void write(byte[] d) {
            if (Arrays.equals(d, new byte[] {0x10, 4, 2})) reply(cover, covers++);
            else if (Arrays.equals(d, new byte[] {0x10, 4, 4})) reply(paper, papers++);
            else if (Arrays.equals(d, new byte[] {0x1D, 'r', 1})) reply(done, dones++);
            else jobs++;
        }

        @Override public int read(int timeoutMs) { return unread.isEmpty() ? -1 : unread.poll(); }
        @Override public void close() { }
    }

    private static void job(String what, FakeLink link, int jobs, Object expected) {
        Object got;
        try {
            got = Job.run(link, new byte[] {1, 2, 3, 4});
        } catch (Job.Problem e) {
            got = e.getMessage();
        } catch (IOException e) {
            got = e;
        }
        check(expected.equals(got), what + ": " + got);
        check(link.jobs == jobs, what + " sent " + link.jobs);
    }

    private static int[] a(int... replies) { return replies; }

    private static void job() {
        job("all well", new FakeLink(a(0x12), a(0x12), a(0)), 1, true);
        job("silent", new FakeLink(a(-1), a(-1), a(-1)), 1, false);
        job("noise", new FakeLink(a(0xFF), a(0xFF), a(0xFF)), 1, false);
        job("paper out before", new FakeLink(a(0x12), a(0x72), a(0)), 0, "The printer is out of paper.");
        job("cover open before", new FakeLink(a(0x16), a(0x12), a(0)), 0, "The printer cover is open.");
        job("paper out after", new FakeLink(a(0x12), a(0x12, 0x72), a(-1)), 1, "The printer is out of paper. The slip may be incomplete.");
        job("cover open after", new FakeLink(a(0x12, 0x16), a(0x12), a(-1)), 1, "The printer cover is open. The slip may be incomplete.");
        job("never finishes", new FakeLink(a(0x12), a(0x12), a(-1)), 1, false);
        job("stops answering", new FakeLink(a(0x12, -1), a(0x12, -1), a(0)), 1, false);
    }
}
