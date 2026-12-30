package com.polaroidcam;

import android.hardware.Camera;
import android.view.SurfaceHolder;
import com.sony.scalar.hardware.CameraEx;

/** The camera: live view, centre focus, auto ISO, brightness. Puts back every setting it changed. */
final class Eye {
    interface Focus { void done(int status); }

    private CameraEx ex;
    private Camera cam;
    private String area, areaX, areaY, iso;
    private int ev;

    boolean isOpen() { return cam != null; }

    void open(SurfaceHolder holder, final Focus focus) {
        if (ex != null) return;
        try {
            ex = CameraEx.open(0, null);
            cam = ex.getNormalCamera();
            ex.startDirectShutter();
            CameraEx.AutoPictureReviewControl review = new CameraEx.AutoPictureReviewControl();
            ex.setAutoPictureReviewControl(review);
            review.setPictureReviewTime(0);                  // our print takes the place of the camera's own review
            cam.setPreviewDisplay(holder);
            cam.startPreview();
        } catch (Throwable t) { Log.write("camera did not open: " + t); close(); return; }
        try {
            Camera.Parameters p = cam.getParameters();
            area = p.get("focus-area-type"); areaX = p.get("focus-point-x"); areaY = p.get("focus-point-y");
            iso = p.get("iso-sensitivity"); ev = p.getExposureCompensation();
            ex.createParametersModifier(p).setDriveMode(CameraEx.ParametersModifier.DRIVE_MODE_SINGLE);
            cam.setParameters(p);
        } catch (Throwable t) { Log.write("single shot: " + t); }
        try {
            Camera.Parameters p = cam.getParameters();
            String areas = p.get("focus-area-type-values");
            if (area != null && (areas == null || ("," + areas.replace(" ", "") + ",").contains(",center,"))) {
                p.set("focus-area-type", "center"); cam.setParameters(p);
            }
            p = cam.getParameters();
            if (iso != null && !"0".equals(iso) && !"manual-exposure".equals(p.getSceneMode())) {
                p.set("iso-sensitivity", "0"); cam.setParameters(p);
            }
        } catch (Throwable t) { Log.write("focus or ISO: " + t); }
        try {
            ex.setAutoFocusDoneListener(new CameraEx.AutoFocusDoneListener() {
                public void onDone(int status, int[] areas, CameraEx c) { focus.done(status); }
            });
        } catch (Throwable t) { Log.write("focus signal: " + t); }
    }

    /** One step brighter or darker. Returns the new value in stops. */
    float brighten(int step) {
        if (cam == null) return 0;
        try {
            Camera.Parameters p = cam.getParameters();
            int v = Math.max(p.getMinExposureCompensation(), Math.min(p.getMaxExposureCompensation(), p.getExposureCompensation() + step));
            if (step != 0) { p.setExposureCompensation(v); cam.setParameters(p); }
            return v * p.getExposureCompensationStep();
        } catch (Throwable t) { Log.write("brightness: " + t); return 0; }
    }

    void close() {
        if (cam != null) {
            // Live view must stop before the camera is let go, or the camera crashes.
            try { cam.cancelAutoFocus(); } catch (Throwable t) { }
            try { cam.stopPreview(); } catch (Throwable t) { }
            try {
                for (int i = 0; i < 2 && area != null; i++) {        // twice: the spot's place is dropped the first time
                    Camera.Parameters p = cam.getParameters();
                    p.set("focus-area-type", area);
                    if (area.startsWith("flex") && areaX != null && areaY != null) { p.set("focus-point-x", areaX); p.set("focus-point-y", areaY); }
                    if (iso != null) p.set("iso-sensitivity", iso);
                    p.setExposureCompensation(ev);
                    cam.setParameters(p);
                }
                Thread.sleep(300);
            } catch (Throwable t) { Log.write("putting settings back: " + t); }
        }
        if (ex != null) try { ex.release(); } catch (Throwable t) { }
        ex = null; cam = null; area = iso = null;
    }
}
