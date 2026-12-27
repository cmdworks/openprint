package com.mfc.print;

import java.io.Closeable;
import java.io.IOException;

/** An open connection to a printer. Use from a background thread. */
interface Link extends Closeable {
    void write(byte[] data) throws IOException;

    /** One byte from the printer, or -1 if none came in time or this connection cannot read. */
    int read(int timeoutMs) throws IOException;
}
