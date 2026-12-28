package com.mfc.print;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;

/** A printer on the Wi-Fi network, taking plain bytes on a port. */
final class NetLink implements Link {
    private final Socket socket = new Socket();

    private final long limitMs;

    private NetLink(long limitMs) { this.limitMs = limitMs; }

    /** @return "ip:port", or an IllegalArgumentException whose message can be shown. */
    static String address(String host, String port) {
        host = host.trim();
        port = port.trim();
        if (!host.matches("((25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(?!$)|$)){4}"))
            throw new IllegalArgumentException("Type the printer's IP address, for example 192.168.1.50.");
        if (port.isEmpty()) port = "9100";
        if (!port.matches("\\d{1,5}") || Integer.parseInt(port) < 1 || Integer.parseInt(port) > 65535)
            throw new IllegalArgumentException("The port is a number from 1 to 65535, usually 9100.");
        return host + ":" + port;
    }

    static Link open(String address) throws IOException { return open(address, 30_000); }

    /** @param limitMs how long the printer may stop taking data before it counts as stuck. */
    static Link open(String address, long limitMs) throws IOException {
        int colon = address.lastIndexOf(':');
        NetLink link = new NetLink(limitMs);
        try {
            link.socket.connect(new InetSocketAddress(address.substring(0, colon), Integer.parseInt(address.substring(colon + 1))), 5000);
        } catch (IOException e) {
            link.socket.close();
            throw e;
        }
        return link;
    }

    @Override public void write(byte[] data) throws IOException {
        Link.send(socket.getOutputStream(), socket, data, 0, limitMs);
    }

    @Override public int read(int timeoutMs) throws IOException {
        InputStream in = socket.getInputStream();
        if (timeoutMs <= 0) return in.available() > 0 ? in.read() : -1;
        socket.setSoTimeout(timeoutMs);
        try {
            return in.read();
        } catch (SocketTimeoutException e) {
            return -1;
        }
    }

    /** Lets the last bytes through: closing with an answer unread would throw them away. */
    @Override public void close() {
        try {
            socket.shutdownOutput();
            long end = System.nanoTime() + 1_500_000_000L;
            while (System.nanoTime() < end) {
                socket.setSoTimeout(1500);
                if (socket.getInputStream().read() < 0) break;
            }
        } catch (IOException ignored) {
        } finally {
            try { socket.close(); } catch (IOException ignored) { }
        }
    }
}
