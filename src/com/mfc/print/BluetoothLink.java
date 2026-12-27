package com.mfc.print;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.SystemClock;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/** Ordinary Bluetooth. */
@SuppressLint("MissingPermission")
final class BluetoothLink implements Link {
    private static final UUID SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final BluetoothSocket socket;

    private BluetoothLink(BluetoothSocket socket) { this.socket = socket; }

    static Link open(BluetoothDevice device) throws IOException {
        BluetoothSocket socket = device.createRfcommSocketToServiceRecord(SERIAL);
        try {
            socket.connect();
        } catch (IOException first) {
            // Many cheap printers only accept the unpaired-style socket.
            socket.close();
            socket = device.createInsecureRfcommSocketToServiceRecord(SERIAL);
            try {
                socket.connect();
            } catch (IOException second) {
                socket.close();
                throw second;
            }
        }
        return new BluetoothLink(socket);
    }

    @Override public void write(byte[] data) throws IOException {
        OutputStream out = socket.getOutputStream();
        for (int i = 0; i < data.length; i += 1024) {
            out.write(data, i, Math.min(1024, data.length - i));
            out.flush();
            if (data.length > 1024) SystemClock.sleep(30);
        }
    }

    @Override public int read(int timeoutMs) throws IOException {
        InputStream in = socket.getInputStream(); // it has no time limit of its own
        long end = SystemClock.elapsedRealtime() + timeoutMs;
        while (in.available() == 0) {
            if (SystemClock.elapsedRealtime() >= end) return -1;
            SystemClock.sleep(10);
        }
        return in.read();
    }

    @Override public void close() {
        SystemClock.sleep(1500); // closing at once cuts the slip short
        try { socket.close(); } catch (IOException ignored) { } // the slip is already out
    }
}
