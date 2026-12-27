package com.mfc.print;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicBoolean;

/** An open connection to a printer. Use from a background thread. */
interface Link extends Closeable {
    void write(byte[] data) throws IOException;

    /** One byte from the printer, or -1 if none came in time or this connection cannot read. */
    int read(int timeoutMs) throws IOException;

    /**
     * Writes in pieces. A printer out of paper may simply stop taking data, and these streams have
     * no time limit of their own, so a piece that takes too long closes the connection.
     */
    static void send(OutputStream out, Closeable stuck, byte[] data, int pauseMs, long limitMs) throws IOException {
        Timer timer = new Timer(true);
        AtomicBoolean gaveUp = new AtomicBoolean();
        try {
            for (int i = 0; i < data.length; i += 1024) {
                TimerTask close = new TimerTask() {
                    @Override public void run() {
                        gaveUp.set(true);
                        try { stuck.close(); } catch (IOException ignored) { }
                    }
                };
                timer.schedule(close, limitMs);
                out.write(data, i, Math.min(1024, data.length - i));
                out.flush();
                close.cancel();
                if (pauseMs > 0 && data.length > 1024) Thread.sleep(pauseMs);
            }
        } catch (IOException e) {
            if (!gaveUp.get()) throw e;
            throw new IOException("the printer stopped accepting data. Check its paper.");
        } catch (InterruptedException e) {
            throw new IOException("stopped");
        } finally {
            timer.cancel();
        }
    }
}
