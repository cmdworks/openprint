package com.mfc.print;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.SystemClock;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** Bluetooth LE. */
@SuppressLint({"MissingPermission", "deprecation"})
final class LowEnergyLink extends BluetoothGattCallback implements Link {
    private static final UUID NOTIFY = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB");
    private final Semaphore step = new Semaphore(0);
    private final LinkedBlockingQueue<Integer> replies = new LinkedBlockingQueue<>();
    private volatile int status, mtu = 23;
    private volatile boolean connected;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic target;

    private LowEnergyLink() { }

    static Link open(Context context, BluetoothDevice device) throws IOException {
        LowEnergyLink link = new LowEnergyLink();
        link.gatt = device.connectGatt(context, false, link, BluetoothDevice.TRANSPORT_LE);
        if (link.gatt == null) throw new IOException("could not connect");
        try {
            link.start();
            return link;
        } catch (IOException e) {
            link.end();
            throw e;
        }
    }

    private void start() throws IOException {
        await("connect");
        if (!connected) throw new IOException("connection refused (" + status + ")");
        if (gatt.requestMtu(247)) await("set up");
        if (!gatt.discoverServices()) throw new IOException("could not look for services");
        await("find the print channel");
        target = writable(gatt);
        if (target == null) throw new IOException("this device has no print channel. Is it the printer?");
        listen();
    }

    /** Asks for the printer's answers. Without them it still prints, so failing here is fine. */
    private void listen() {
        for (BluetoothGattCharacteristic c : target.getService().getCharacteristics()) {
            boolean notify = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0;
            if (!notify && (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_INDICATE) == 0) continue;
            BluetoothGattDescriptor d = c.getDescriptor(NOTIFY);
            if (d == null || !gatt.setCharacteristicNotification(c, true)) continue;
            d.setValue(notify ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);
            step.drainPermits();
            if (gatt.writeDescriptor(d)) {
                try { await("listen"); } catch (IOException ignored) { }
            }
            return;
        }
    }

    @Override public void onConnectionStateChange(BluetoothGatt g, int s, int state) {
        connected = state == BluetoothProfile.STATE_CONNECTED && s == BluetoothGatt.GATT_SUCCESS;
        status = s;
        step.release();
    }

    @Override public void onMtuChanged(BluetoothGatt g, int value, int s) {
        if (s == BluetoothGatt.GATT_SUCCESS) mtu = value;
        step.release();
    }

    @Override public void onServicesDiscovered(BluetoothGatt g, int s) {
        status = s;
        step.release();
    }

    @Override public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int s) { step.release(); }

    @Override public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int s) {
        status = s;
        step.release();
    }

    @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
        byte[] value = c.getValue();
        if (value != null) for (byte b : value) replies.add(b & 0xFF);
    }

    @Override public void write(byte[] data) throws IOException {
        boolean reply = (target.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        target.setWriteType(reply ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        int chunk = Math.min(512, Math.max(20, mtu - 3)); // one value holds 512 bytes at most
        for (int i = 0; i < data.length; i += chunk) {
            if (!connected) throw new IOException("the printer disconnected");
            target.setValue(Arrays.copyOfRange(data, i, Math.min(data.length, i + chunk)));
            step.drainPermits();
            int tries = 0;
            while (!gatt.writeCharacteristic(target)) {
                if (++tries > 200) throw new IOException("the printer stopped accepting data");
                SystemClock.sleep(10);
            }
            await("send");
            if (!connected) throw new IOException("the printer disconnected");
            if (status != BluetoothGatt.GATT_SUCCESS) throw new IOException("sending failed (" + status + ")");
            if (!reply) SystemClock.sleep(15);
        }
    }

    @Override public int read(int timeoutMs) throws IOException {
        try {
            Integer b = replies.poll(timeoutMs, TimeUnit.MILLISECONDS);
            return b == null ? -1 : b;
        } catch (InterruptedException e) {
            throw new IOException("stopped");
        }
    }

    @Override public void close() {
        SystemClock.sleep(1500); // closing at once cuts the slip short
        end();
    }

    private void end() {
        gatt.disconnect();
        gatt.close();
    }

    private void await(String what) throws IOException {
        try {
            if (step.tryAcquire(10, TimeUnit.SECONDS)) return;
        } catch (InterruptedException e) {
            throw new IOException("stopped");
        }
        throw new IOException("no answer while trying to " + what);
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
