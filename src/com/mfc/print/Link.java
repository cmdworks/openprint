package com.mfc.print;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import java.io.IOException;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Sends bytes to a printer over ordinary Bluetooth or Bluetooth LE. Call from a background thread. */
@SuppressLint({"MissingPermission", "deprecation"})
final class Link {
    private static final UUID SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    static void classic(BluetoothDevice device, byte[] data) throws Exception {
        BluetoothSocket socket = device.createRfcommSocketToServiceRecord(SERIAL);
        try {
            try {
                socket.connect();
            } catch (IOException first) {
                // Many cheap printers only accept the unpaired-style socket.
                socket.close();
                socket = device.createInsecureRfcommSocketToServiceRecord(SERIAL);
                socket.connect();
            }
            OutputStream out = socket.getOutputStream();
            for (int i = 0; i < data.length; i += 1024) {
                out.write(data, i, Math.min(1024, data.length - i));
                out.flush();
                Thread.sleep(30);
            }
            Thread.sleep(1500); // closing at once cuts the slip short
        } finally {
            socket.close();
        }
    }

    static void lowEnergy(Context context, BluetoothDevice device, byte[] data) throws Exception {
        final Semaphore step = new Semaphore(0);
        final int[] status = {0};
        final int[] mtu = {23};
        final boolean[] connected = {false};
        BluetoothGatt gatt = device.connectGatt(context, false, new BluetoothGattCallback() {
            @Override public void onConnectionStateChange(BluetoothGatt g, int s, int state) {
                connected[0] = state == BluetoothProfile.STATE_CONNECTED && s == BluetoothGatt.GATT_SUCCESS;
                status[0] = s;
                step.release();
            }
            @Override public void onMtuChanged(BluetoothGatt g, int value, int s) {
                if (s == BluetoothGatt.GATT_SUCCESS) mtu[0] = value;
                step.release();
            }
            @Override public void onServicesDiscovered(BluetoothGatt g, int s) {
                status[0] = s;
                step.release();
            }
            @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int s) {
                status[0] = s;
                step.release();
            }
        }, BluetoothDevice.TRANSPORT_LE);
        try {
            await(step, "connect");
            if (!connected[0]) throw new IOException("connection refused (" + status[0] + ")");
            if (gatt.requestMtu(247)) await(step, "set up");
            if (!gatt.discoverServices()) throw new IOException("could not look for services");
            await(step, "find the print channel");
            BluetoothGattCharacteristic target = writable(gatt);
            if (target == null) throw new IOException("this device has no print channel. Is it the printer?");
            boolean reply = (target.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
            target.setWriteType(reply ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
            int chunk = Math.max(20, mtu[0] - 3);
            for (int i = 0; i < data.length; i += chunk) {
                byte[] part = java.util.Arrays.copyOfRange(data, i, Math.min(data.length, i + chunk));
                target.setValue(part);
                int tries = 0;
                while (!gatt.writeCharacteristic(target)) {
                    if (++tries > 200) throw new IOException("the printer stopped accepting data");
                    Thread.sleep(10);
                }
                await(step, "send");
                if (status[0] != BluetoothGatt.GATT_SUCCESS) throw new IOException("sending failed (" + status[0] + ")");
                if (!reply) Thread.sleep(15);
            }
            Thread.sleep(1500);
        } finally {
            gatt.disconnect();
            gatt.close();
        }
    }

    private static void await(Semaphore step, String what) throws Exception {
        if (!step.tryAcquire(10, TimeUnit.SECONDS)) throw new IOException("no answer while trying to " + what);
    }

    /** Printer makers use a few known services; otherwise take the first channel that accepts writing. */
    private static BluetoothGattCharacteristic writable(BluetoothGatt gatt) {
        String[] known = {"000018f0", "0000ff00", "0000ffe0", "49535343", "e7810a71"};
        BluetoothGattCharacteristic fallback = null;
        for (BluetoothGattService s : gatt.getServices()) {
            String id = s.getUuid().toString();
            if (id.startsWith("00001800") || id.startsWith("00001801")) continue;
            for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                if ((c.getProperties() & (BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) == 0) continue;
                for (String k : known) if (id.startsWith(k)) return c;
                if (fallback == null) fallback = c;
            }
        }
        return fallback;
    }
}
