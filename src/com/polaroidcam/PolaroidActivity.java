package com.polaroidcam;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import com.sony.scalar.sysutil.ScalarInput;
import java.io.File;
import java.util.List;
import java.util.Locale;

/**
 * Take a photo, see a Polaroid.
 *
 * left / right     Classic or Modern
 * up / down, dials brighter or darker
 * half-press       focus in the middle; full press takes the photo
 * PLAY             look through the prints
 * MENU, trash      leave
 *
 * The original photo is never touched. A small print shows first; the full one is saved behind it, so shooting goes on.
 */
public class PolaroidActivity extends Activity implements SurfaceHolder.Callback {
    private static final String[] LOOKS = { "CLASSIC", "MODERN" };
    private static final int SHOW_MS = 4000, WATCH_MS = 75000, LOOK_MS = 100;

    private final Handler ui = new Handler();
    private final Eye eye = new Eye();
    private Handler finder, printer;            // finder: new photos and the small print. printer: the full print
    private Screen screen;
    private Card card;
    private volatile int style;
    private volatile long watchUntil;
    private volatile boolean ready;             // the card has been read once
    private int saving;                         // photos still being printed
    private boolean leaving, playing;
    private List<File> prints; private int at;

    private final Runnable hide = new Runnable() { public void run() { if (!playing) clear(); } };
    private final Runnable hideNote = new Runnable() { public void run() { screen.note = ""; screen.invalidate(); } };
    private final BroadcastReceiver news = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { if (i.getAction().endsWith("AVINDEX_DATABASE_UPDATED")) watch(); }
        // The other actions are the mode dial. Listening to them keeps the camera from closing the app.
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        style = getPreferences(MODE_PRIVATE).getInt("style", 0) & 1;
        screen = new Screen(this); screen.look = LOOKS[style];
        SurfaceView live = new SurfaceView(this);
        live.getHolder().addCallback(this);
        live.getHolder().setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
        FrameLayout f = new FrameLayout(this);
        f.addView(live, new FrameLayout.LayoutParams(-1, -1)); f.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        setContentView(f);
        finder = thread("finder", Process.THREAD_PRIORITY_DEFAULT); printer = thread("printer", 5);
        finder.post(new Runnable() { public void run() {
            card = new Card(); Log.file = new File(card.folder(), "LOG.TXT"); Log.write("start 1.2");
            card.tidy(); card.fresh(); ready = true;
        } });
    }

    private static Handler thread(String name, int priority) {
        HandlerThread t = new HandlerThread(name, priority); t.start(); return new Handler(t.getLooper());
    }

    @Override protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter("com.sony.scalar.database.avindex.action.AVINDEX_DATABASE_UPDATED");
        f.addAction("com.sony.scalar.hardware.action.MODE_DIAL_CHANGED");
        f.addAction("com.android.server.DAConnectionManagerService.HardwareStateChanged");
        registerReceiver(news, f);
    }

    @Override protected void onPause() {
        super.onPause();
        try { unregisterReceiver(news); } catch (Exception e) { }
        eye.close();
    }

    @Override protected void onDestroy() { super.onDestroy(); System.exit(0); }

    public void surfaceCreated(SurfaceHolder h) {
        eye.open(h, new Eye.Focus() { public void done(final int status) {
            ui.post(new Runnable() { public void run() { screen.focus = status == 1 ? Screen.LOCKED : status == 2 ? Screen.MISSED : Screen.NONE; screen.invalidate(); } });
        } });
        if (!eye.isOpen()) note("Camera did not start. Press MENU, then open again.", 0);
    }
    public void surfaceChanged(SurfaceHolder h, int format, int w, int hh) { screen.shape(w, hh); screen.invalidate(); }
    public void surfaceDestroyed(SurfaceHolder h) { eye.close(); }

    // ---- new photos ----

    private void watch() {
        watchUntil = SystemClock.uptimeMillis() + WATCH_MS;
        finder.removeCallbacks(find); finder.post(find);
    }

    private final Runnable find = new Runnable() {
        private int rawWait;
        public void run() {
            if (!ready) return;
            List<File> all = card.fresh();
            if (card.rawSeen) rawWait = 50;
            for (File f : all) { rawWait = 0; develop(f); }
            if (rawWait > 0 && --rawWait == 0) tell("RAW only: set Quality to RAW & JPEG", 6000);
            long now = SystemClock.uptimeMillis();
            if (!all.isEmpty()) watchUntil = Math.min(watchUntil, now + 10000);      // another shot may be on its way
            if (now < watchUntil) finder.postDelayed(this, LOOK_MS);
        }
    };

    private void tell(final String s, final int ms) { ui.post(new Runnable() { public void run() { note(s, ms); } }); }

    private void develop(final File photo) {
        final int look = style; final long t0 = SystemClock.uptimeMillis();
        count(1);
        int[] small = null;
        try {
            if (Card.whole(photo)) small = Print.quick(photo.getPath(), look, screen.getWidth(), Screen.room(screen.getHeight()), screen.dot());
        } catch (Throwable t) { Log.write("small print: " + t); }
        final long t1 = SystemClock.uptimeMillis();
        if (small != null) {
            final int w = small[0]; final Bitmap b = Bitmap.createBitmap(small, 1, w, w, (small.length - 1) / w, Bitmap.Config.ARGB_8888);
            ui.post(new Runnable() { public void run() { review(b); } });
        }
        printer.post(new Runnable() { public void run() {
            boolean ok = false; long t2 = SystemClock.uptimeMillis(); File to = null;
            try {
                to = card.next(); File tmp = new File(to.getPath().replace(".JPG", ".TMP"));
                ok = Print.full(photo.getPath(), tmp.getPath(), look) && tmp.renameTo(to);
                if (!ok) tmp.delete();
            } catch (Throwable t) { Log.write("print: " + t); }
            Log.write(photo.getName() + " " + LOOKS[look] + " on screen " + (t1 - t0) + " ms, saved " + (ok ? to.getName() + " " + (SystemClock.uptimeMillis() - t2) + " ms" : "FAILED"));
            if (!ok) tell("Print not saved. Your photo is safe.", 6000);
            count(-1);
        } });
    }

    private void count(final int d) {
        ui.post(new Runnable() { public void run() {
            saving += d; screen.lamp = saving > 0; screen.invalidate();
            if (leaving && saving == 0) finish();
        } });
    }

    private void review(Bitmap b) {
        if (playing || leaving) return;
        note("", 0); screen.show(b); ui.removeCallbacks(hide); ui.postDelayed(hide, SHOW_MS);
    }

    private void clear() { ui.removeCallbacks(hide); playing = false; screen.foot = ""; screen.show(null); }

    private void note(String s, int ms) {
        ui.removeCallbacks(hideNote); screen.note = s; screen.invalidate();
        if (ms > 0) ui.postDelayed(hideNote, ms);
    }

    // ---- looking through the prints ----

    private void play(int step) {
        if (!playing) {
            if (!ready) return;
            prints = card.prints(); at = prints.size() - 1;
            if (at < 0) { note("No prints yet", 2000); return; }
            playing = true; note("", 0); ui.removeCallbacks(hide);
        } else at = (at + step + prints.size()) % prints.size();
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 4; o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = null;
        try { b = screen.ready(BitmapFactory.decodeFile(prints.get(at).getPath(), o)); } catch (Throwable t) { Log.write("showing a print: " + t); }
        screen.foot = (at + 1) + " / " + prints.size() + (b == null ? "  cannot be shown" : "");
        screen.show(b != null ? b : Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565));
    }

    // ---- buttons ----

    private static boolean modeDial(int k) {
        return k == 624 || k == ScalarInput.ISV_KEY_MODE_DIAL || k >= ScalarInput.ISV_KEY_MODE_INVALID && k <= ScalarInput.ISV_KEY_MODE_CUSTOM3;
    }
    private static boolean shutter(int k) { return k == ScalarInput.ISV_KEY_S1_1 || k == ScalarInput.ISV_KEY_S1_2 || k == ScalarInput.ISV_KEY_S2; }

    /** What a button does here: L R U D (or dials), P play, M leave, S half-press, F full press, X swallow, 0 not ours. */
    static char meaning(int code, int scan) {
        if (modeDial(code) || modeDial(scan)) return 'X';
        if (scan == ScalarInput.ISV_KEY_S1_1 || code == ScalarInput.ISV_KEY_S1_1) return 'S';
        if (shutter(scan) || shutter(code)) return 'F';
        if (scan == ScalarInput.ISV_KEY_PLAY || code == ScalarInput.ISV_KEY_PLAY || code == KeyEvent.KEYCODE_MEDIA_PLAY) return 'P';
        if (scan == ScalarInput.ISV_KEY_MENU || code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_BACK
                || scan == ScalarInput.ISV_KEY_DELETE || code == KeyEvent.KEYCODE_DEL) return 'M';
        if (scan == ScalarInput.ISV_KEY_LEFT || code == KeyEvent.KEYCODE_DPAD_LEFT) return 'L';
        if (scan == ScalarInput.ISV_KEY_RIGHT || code == KeyEvent.KEYCODE_DPAD_RIGHT) return 'R';
        if (scan == ScalarInput.ISV_KEY_UP || code == KeyEvent.KEYCODE_DPAD_UP) return 'U';
        if (scan == ScalarInput.ISV_KEY_DOWN || code == KeyEvent.KEYCODE_DPAD_DOWN) return 'D';
        if (scan == ScalarInput.ISV_DIAL_1_CLOCKWISE || scan == ScalarInput.ISV_DIAL_2_CLOCKWISE || scan == ScalarInput.ISV_DIAL_3_CLOCKWISE || scan == ScalarInput.ISV_DIAL_KURU_CLOCKWISE) return '+';
        if (scan == ScalarInput.ISV_DIAL_1_COUNTERCW || scan == ScalarInput.ISV_DIAL_2_COUNTERCW || scan == ScalarInput.ISV_DIAL_3_COUNTERCW || scan == ScalarInput.ISV_DIAL_KURU_COUNTERCW) return '-';
        if (scan == ScalarInput.ISV_KEY_ENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_DPAD_CENTER) return 'E';
        return 0;
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        char m = meaning(code, e.getScanCode());
        switch (m) {
            case 0: return super.onKeyDown(code, e);
            case 'S': case 'F':
                if (leaving || !ready) return true;                  // nothing new while leaving, or before the card is read
                if (screen.showing()) clear();                       // half-press: straight back to live view
                if (m == 'F' && e.getRepeatCount() == 0) watch();
                return super.onKeyDown(code, e);                     // the camera itself focuses and shoots
            case 'X': return true;
        }
        if (e.getRepeatCount() > 0 && m != 'U' && m != 'D') return true;
        if (leaving) { if (m == 'M') finish(); return true; }        // MENU again: leave without waiting
        if (playing) {
            if (m == 'P' || m == 'M' || m == 'E') clear();
            else play(m == 'L' || m == 'U' || m == '-' ? -1 : 1);
            return true;
        }
        if (m == 'P') { play(0); return true; }
        if (m == 'M') {
            if (screen.showing()) clear();
            leaving = true;
            if (saving == 0) finish(); else note("Saving your print...", 0);
            return true;
        }
        if (screen.showing()) clear();
        if (m == 'L' || m == 'R') {
            style = 1 - style; screen.look = LOOKS[style]; screen.invalidate();
            getPreferences(MODE_PRIVATE).edit().putInt("style", style).commit();
        } else if (m != 'E') {
            float v = eye.brighten(m == 'U' || m == '+' ? 1 : -1);
            note(Math.abs(v) < .05f ? "Brightness 0" : String.format(Locale.US, "Brightness %+.1f", v), 2000);
        }
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        char m = meaning(code, e.getScanCode());
        if (m == 0) return super.onKeyUp(code, e);
        if (m != 'S' && m != 'F') return true;
        if (m == 'S') { screen.focus = Screen.NONE; screen.invalidate(); }
        return super.onKeyUp(code, e);
    }
}
