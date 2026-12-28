package com.mfc.print;

import android.app.Dialog;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.Arrays;

/** The camera, looking for one barcode. The older camera API is used as it needs far less code and works on every phone. */
@SuppressWarnings("deprecation")
final class ScanScreen implements SurfaceHolder.Callback {
    interface Found { void code(String code); }

    private final MainActivity owner;
    private final Found found;
    private final Dialog dialog;
    private final SurfaceView view;
    private final TextView hint;
    private Camera camera;

    ScanScreen(MainActivity owner, Found found) {
        this.owner = owner;
        this.found = found;
        dialog = new Dialog(owner, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout all = new FrameLayout(owner);
        view = new SurfaceView(owner);
        all.addView(view, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        hint = new TextView(owner);
        hint.setText("Point the camera at the barcode");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(18);
        hint.setGravity(Gravity.CENTER);
        hint.setBackgroundColor(0xAA000000);
        hint.setPadding(owner.dp(16), owner.dp(16), owner.dp(16), owner.dp(16));
        all.addView(hint, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-1, owner.dp(54), Gravity.BOTTOM);
        at.setMargins(owner.dp(16), 0, owner.dp(16), owner.dp(32));
        all.addView(owner.button("Cancel", Color.WHITE, MainActivity.BLUE, v -> dialog.dismiss()), at);
        dialog.setContentView(all);
        view.setKeepScreenOn(true);
        view.getHolder().addCallback(this);
        owner.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED); // or the picture would lie on its side
        dialog.setOnDismissListener(d -> owner.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        dialog.show();
    }

    @Override public void surfaceCreated(SurfaceHolder holder) { }

    /** Also when the app comes back. */
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        close();
        try {
            camera = Camera.open(); // the one on the back
            if (camera == null) throw new RuntimeException("this phone has no back camera");
            Camera.Parameters set = camera.getParameters();
            Camera.Size best = null;
            for (Camera.Size each : set.getSupportedPreviewSizes())
                if (best == null || Math.abs(each.width - 1280) + Math.abs(each.height - 720) < Math.abs(best.width - 1280) + Math.abs(best.height - 720)) best = each;
            set.setPreviewSize(best.width, best.height);
            set.setPreviewFormat(ImageFormat.NV21); // the grey picture comes first
            if (set.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                set.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(set);
            int turn = turn();
            camera.setDisplayOrientation(turn);
            fit(turn % 180 == 0 ? best.width : best.height, turn % 180 == 0 ? best.height : best.width);
            camera.setPreviewDisplay(holder);
            camera.startPreview();
            look(best.width, best.height);
        } catch (IOException | RuntimeException e) { // another app may hold the camera
            close();
            hint.setText("The camera did not open: " + e.getMessage());
        }
    }

    /** One picture at a time, so a slow phone does not fall behind. */
    private void look(int width, int height) {
        camera.setOneShotPreviewCallback((picture, from) -> {
            if (camera != from) return; // closed meanwhile
            String code = Barcode.read(picture, width, height);
            if (code == null) {
                look(width, height);
                return;
            }
            dialog.dismiss();
            found.code(code);
        });
    }

    private int turn() {
        Camera.CameraInfo info = new Camera.CameraInfo();
        for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
            Camera.getCameraInfo(i, info);
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) break;
        }
        int held = Arrays.asList(Surface.ROTATION_0, Surface.ROTATION_90, Surface.ROTATION_180, Surface.ROTATION_270)
            .indexOf(owner.getWindowManager().getDefaultDisplay().getRotation()) * 90;
        return (info.orientation - held + 360) % 360;
    }

    /** Keeps the picture's shape; setting the same size again changes nothing, so this does not loop. */
    private void fit(int wide, int tall) {
        ViewGroup all = (ViewGroup) view.getParent();
        float scale = Math.min(all.getWidth() / (float) wide, all.getHeight() / (float) tall);
        ViewGroup.LayoutParams at = view.getLayoutParams();
        int w = Math.round(wide * scale), h = Math.round(tall * scale);
        if (at.width == w && at.height == h) return;
        at.width = w;
        at.height = h;
        view.setLayoutParams(at);
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) { close(); }

    private void close() {
        if (camera == null) return;
        camera.setOneShotPreviewCallback(null);
        camera.release();
        camera = null;
    }
}
