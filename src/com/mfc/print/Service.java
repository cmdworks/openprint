package com.mfc.print;

import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.print.PrintAttributes;
import android.print.PrintJobInfo;
import android.print.PrinterCapabilitiesInfo;
import android.print.PrinterId;
import android.print.PrinterInfo;
import android.printservice.PrintJob;
import android.printservice.PrintService;
import android.printservice.PrinterDiscoverySession;
import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Puts MFC Print in Android's own printer list, so any app's Print button can use the chosen printer. */
public class Service extends PrintService {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService queue = Executors.newSingleThreadExecutor();

    @Override protected PrinterDiscoverySession onCreatePrinterDiscoverySession() {
        return new PrinterDiscoverySession() {
            @Override public void onStartPrinterDiscovery(List<PrinterId> known) { addPrinters(Collections.singletonList(printer())); }
            @Override public void onStartPrinterStateTracking(PrinterId id) { addPrinters(Collections.singletonList(printer())); }
            @Override public void onStopPrinterDiscovery() { }
            @Override public void onStopPrinterStateTracking(PrinterId id) { }
            @Override public void onValidatePrinters(List<PrinterId> ids) { }
            @Override public void onDestroy() { }
        };
    }

    private PrinterInfo printer() {
        PrinterId id = generatePrinterId("thermal");
        boolean narrow = Printer.prefs(this).getInt("width", 576) == 384;
        String name = Printer.prefs(this).getString("name", null);
        // The margin matches what Doc cuts from a slip's sides.
        String kind = Printer.kind(Printer.prefs(this));
        boolean sheets = !kind.equals(Printer.RECEIPT);
        int ink = kind.equals(Printer.OFFICE) && Printer.prefs(this).getBoolean("colour", true)
            ? PrintAttributes.COLOR_MODE_COLOR : PrintAttributes.COLOR_MODE_MONOCHROME;
        PrinterCapabilitiesInfo can = new PrinterCapabilitiesInfo.Builder(id)
            .addMediaSize(new PrintAttributes.MediaSize("roll80", "Roll 80 mm", 3150, 11690), !sheets && !narrow)
            .addMediaSize(new PrintAttributes.MediaSize("roll58", "Roll 58 mm", 2280, 11690), !sheets && narrow)
            .addMediaSize(PrintAttributes.MediaSize.ISO_A4, sheets)
            .addResolution(new PrintAttributes.Resolution("600", "600 dpi", 600, 600), true)
            .setColorModes(ink, ink)
            .setMinMargins(new PrintAttributes.Margins(100, 0, 100, 0))
            .build();
        return new PrinterInfo.Builder(id, "MFC Print" + (name == null ? "" : " \u00b7 " + name), PrinterInfo.STATUS_IDLE)
            .setCapabilities(can)
            .build();
    }

    @Override protected void onPrintJobQueued(PrintJob job) {
        job.start();
        final PrintJobInfo info = job.getInfo();
        final ParcelFileDescriptor document = job.getDocument().getData();
        PrintAttributes.MediaSize paper = info.getAttributes().getMediaSize();
        final int width = paper != null && paper.getWidthMils() < 2700 ? 384 : 576;
        final int copies = Math.max(1, info.getCopies());
        queue.execute(() -> {
            String error = null;
            try {
                File slip = Doc.save(this, new ParcelFileDescriptor.AutoCloseInputStream(document));
                Printer.print(this, slip, width, copies);
            } catch (OutOfMemoryError e) {
                error = "Could not print: the file is too large for this phone.";
            } catch (Exception e) {
                error = e instanceof Job.Problem ? e.getMessage() : "Could not print: " + e.getMessage();
            }
            final String failed = error;
            ui.post(() -> {
                if (job.isCancelled()) return;
                if (failed == null) job.complete();
                else job.fail(failed);
            });
        });
    }

    @Override protected void onRequestCancelPrintJob(PrintJob job) { job.cancel(); }
}
