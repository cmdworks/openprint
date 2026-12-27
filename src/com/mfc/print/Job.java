package com.mfc.print;

import java.io.IOException;

/** Sends one print job and finds out what became of it. */
final class Job {
    /** Something the printer itself reported; the message is ready to show. */
    static final class Problem extends IOException {
        Problem(String message) { super(message); }
    }

    private static final String INCOMPLETE = " The slip may be incomplete.";
    private static final int COVER = 2, PAPER = 4; // the two DLE EOT questions

    /** The whole job: reset, open the cash drawer if asked, then each copy, cut off if asked. */
    static byte[] build(byte[] pages, int copies, boolean cut, boolean drawer) {
        java.io.ByteArrayOutputStream job = new java.io.ByteArrayOutputStream();
        job.write(0x1B); job.write('@');
        if (drawer) { job.write(0x1B); job.write('p'); job.write(0); job.write(25); job.write(250); }
        for (int i = 0; i < copies; i++) {
            job.write(pages, 0, pages.length);
            if (cut) { job.write(0x1D); job.write('V'); job.write(66); job.write(0); }
        }
        return job.toByteArray();
    }

    /**
     * @return true if the printer says it finished, false if it cannot say.
     * Many cheap printers never answer, so silence is not an error.
     */
    static boolean run(Link link, byte[] data) throws IOException {
        boolean answers = check(link, "");
        try {
            link.write(data);
        } catch (IOException e) {
            if (answers) {
                try {
                    check(link, INCOMPLETE); // throws if the printer can say why
                } catch (Problem reason) {
                    throw reason;
                } catch (IOException ignored) { }
            }
            throw e;
        }
        if (!answers) return false;
        try {
            boolean finished = finished(link, Math.min(60_000, 5_000 + data.length / 8));
            return check(link, INCOMPLETE) && finished;
        } catch (Problem e) {
            throw e;
        } catch (IOException e) {
            return false; // everything was sent, so calling it failed would invite a second copy
        }
    }

    /** @return whether the printer answered both questions. */
    private static boolean check(Link link, String after) throws IOException {
        int cover = ask(link, COVER), paper = ask(link, PAPER);
        if (paper >= 0 && (paper & 0x60) != 0) throw new Problem("The printer is out of paper." + after);
        if (cover >= 0 && (cover & 0x04) != 0) throw new Problem("The printer cover is open." + after);
        return cover >= 0 && paper >= 0;
    }

    private static int ask(Link link, int question) throws IOException {
        // A real answer has these bits fixed; anything else is noise.
        return reply(link, new byte[] {0x10, 0x04, (byte) question}, 500, 0x93, 0x12);
    }

    /** GS r is answered only once everything sent before it is done, unlike DLE EOT. */
    private static boolean finished(Link link, int timeoutMs) throws IOException {
        return reply(link, new byte[] {0x1D, 'r', 1}, timeoutMs, 0x90, 0) >= 0;
    }

    private static int reply(Link link, byte[] question, int timeoutMs, int mask, int fixed) throws IOException {
        for (int i = 0; i < 4096 && link.read(0) >= 0; i++) { } // answers left from before
        link.write(question);
        long end = System.nanoTime() + timeoutMs * 1_000_000L;
        while (true) {
            int left = (int) ((end - System.nanoTime()) / 1_000_000L);
            if (left <= 0) return -1;
            int b = link.read(left);
            if (b < 0) return -1;
            if ((b & mask) == fixed) return b;
        }
    }
}
