package com.polaroidcam;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import com.sony.scalar.hardware.avio.DisplayManager;

/** Everything drawn over live view: the near-square frame, the look's name, and the print. */
final class Screen extends android.view.View {
    static final int NONE = 0, LOCKED = 1, MISSED = 2;
    String look = "", note = "", foot = "";
    int focus; boolean lamp;
    private Bitmap print;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect live = new Rect(); private float par = 1;

    Screen(Context c) { super(c); }

    /** How much wider than tall one screen dot is: the a6000 stretches its picture over a wider panel. */
    float dot() { return par; }

    void shape(int w, int h) {
        par = 1; Rect r = null;
        try {
            DisplayManager m = new DisplayManager();
            try {
                DisplayManager.DeviceInfo i = m.getDeviceInfo(m.getActiveDevice());
                float a = i == null ? 0 : i.aspect == DisplayManager.ASPECT_RATIO_16_9 ? 16 / 9f : i.aspect == DisplayManager.ASPECT_RATIO_3_2 ? 1.5f
                        : i.aspect == DisplayManager.ASPECT_RATIO_4_3 ? 4 / 3f : i.aspect == DisplayManager.ASPECT_RATIO_5_3 ? 5 / 3f : 0;
                if (a > 0) par = a * h / w;
                DisplayManager.VideoRect v = m.getDisplayedVideoRect();
                if (v != null && v.pxRight - v.pxLeft > w / 3 && v.pxBottom - v.pxTop > h / 3) r = new Rect(v.pxLeft, v.pxTop, v.pxRight, v.pxBottom);
            } finally { m.finish(); }
        } catch (Throwable t) { Log.write("screen shape: " + t); }
        set(w, h, par, r);
        Log.write("screen " + w + "x" + h + " dot " + par + " live view " + live.toShortString() + (r == null ? " (worked out)" : ""));
    }

    /** picture: where live view is, or null to work it out for a 3:2 photo. */
    void set(int w, int h, float dot, Rect picture) {
        par = dot;
        if (picture != null) { live.set(picture); return; }
        float iw = w, ih = w * par / 1.5f;
        if (ih > h) { ih = h; iw = h * 1.5f / par; }
        live.set(Math.round((w - iw) / 2), Math.round((h - ih) / 2), Math.round((w + iw) / 2), Math.round((h + ih) / 2));
    }

    /** b must be the right size and shape already: scaling it would blur the dots that hide the screen's few colours. */
    void show(Bitmap b) { print = b; invalidate(); }

    /** Any picture, made ready for show(). */
    Bitmap ready(Bitmap b) {
        int w = getWidth(), h = room(getHeight()); float k = Math.min(w * par / b.getWidth(), (float) h / b.getHeight());
        int pw = Math.max(1, Math.round(b.getWidth() * k / par)), ph = Math.max(1, Math.round(b.getHeight() * k));
        Bitmap s = Bitmap.createScaledBitmap(b, pw, ph, true); int[] dots = new int[pw * ph];
        s.getPixels(dots, 0, pw, 0, 0, pw, ph); Print.dither(dots, pw);
        return Bitmap.createBitmap(dots, 0, pw, pw, ph, Bitmap.Config.ARGB_8888);
    }
    boolean showing() { return print != null; }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        if (print != null) {
            c.drawColor(Color.rgb(17, 17, 17));
            c.drawBitmap(print, (w - print.getWidth()) / 2, (room(h) - print.getHeight()) / 2 + 4, null);
        } else {
            // The picture is 1000 x 1025. With the camera upright it is a touch wider: the thin line marks that.
            int ih = live.height(), cx = live.centerX(), half = Math.round(ih / 2f / 1.025f / par), wide = Math.round(ih / 2f * 1.025f / par);
            paint.setColor(Color.argb(190, 0, 0, 0));
            c.drawRect(0, 0, cx - wide, h, paint); c.drawRect(cx + wide, 0, w, h, paint);
            c.drawRect(cx - half - 1, 0, cx - half, h, paint); c.drawRect(cx + half, 0, cx + half + 1, h, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2);
            paint.setColor(focus == LOCKED ? Color.rgb(90, 220, 110) : focus == MISSED ? Color.rgb(235, 90, 70) : Color.argb(170, 255, 255, 255));
            int cy = live.centerY(), sy = 34, sx = Math.round(sy / par), b = 11;
            for (int i = -1; i < 2; i += 2) for (int j = -1; j < 2; j += 2) {
                c.drawLine(cx + i * sx, cy + j * sy, cx + i * (sx - b), cy + j * sy, paint);
                c.drawLine(cx + i * sx, cy + j * sy, cx + i * sx, cy + j * (sy - b), paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }
        if (print == null) text(c, look, 14, h - 16, 24, Paint.Align.LEFT, Color.WHITE);
        if (note.length() > 0) text(c, note, w - 14, h - 16, 20, Paint.Align.RIGHT, Color.WHITE);
        if (foot.length() > 0) text(c, foot, 14, 28, 18, Paint.Align.LEFT, Color.WHITE);
        if (lamp) { paint.setColor(Color.rgb(240, 150, 60)); c.drawCircle(w - 20, 20, 7, paint); }     // a print is being saved
    }

    static int room(int h) { return h - 8; }

    private void text(Canvas c, String s, float x, float y, float size, Paint.Align at, int colour) {
        paint.setTextAlign(at); paint.setTextSize(size); paint.setTextScaleX(1 / par);
        paint.setShadowLayer(3, 0, 1, Color.BLACK); paint.setColor(colour); c.drawText(s, x, y, paint); paint.setShadowLayer(0, 0, 0, 0);
    }
}
