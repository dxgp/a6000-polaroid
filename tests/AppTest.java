package com.polaroidcam;

import android.hardware.Camera;
import android.os.*;
import android.view.KeyEvent;
import com.sony.scalar.hardware.CameraEx;
import com.sony.scalar.sysutil.ScalarInput;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.Callable;

/** Runs the real app on this Mac against a pretend camera: args = work folder, a photo, engine for comparison. */
public class AppTest {
    static PolaroidActivity a; static File dcim, pol, out; static byte[] photo; static int shot = 100; static boolean bad; static BufferedImage scene;
    static <T> T ui(Callable<T> c) throws Exception { return Looper.main.x.submit(c).get(); }
    static void ok(boolean c, String s) { System.out.println((c ? "pass  " : "FAIL  ") + s); bad |= !c; }
    static boolean key(final int k, final boolean down) throws Exception { return ui(new Callable<Boolean>() { public Boolean call() { KeyEvent e = new KeyEvent(k, 0); return down ? a.onKeyDown(0, e) : a.onKeyUp(0, e); } }); }
    static void press(int k) throws Exception { key(k, true); key(k, false); }
    static Object f(String n) throws Exception { java.lang.reflect.Field x = PolaroidActivity.class.getDeclaredField(n); x.setAccessible(true); return x.get(a); }
    static Screen scr() throws Exception { return (Screen) f("screen"); }
    interface Test { boolean ok() throws Exception; }
    static boolean until(int ms, final Test t) throws Exception { long end = System.currentTimeMillis() + ms; do { if (ui(new Callable<Boolean>() { public Boolean call() throws Exception { return t.ok(); } })) return true; Thread.sleep(5); } while (System.currentTimeMillis() < end); return false; }
    static File pic(int n) { return new File(pol, String.format("POL%05d.JPG", n)); }
    static void write(final File f, final byte[] d, final int ms) { new Thread() { public void run() { try { FileOutputStream o = new FileOutputStream(f); int n = d.length / 5 + 1; for (int i = 0; i < d.length; i += n) { o.write(d, i, Math.min(n, d.length - i)); o.flush(); Thread.sleep(ms / 5); } o.close(); } catch (Exception e) { throw new RuntimeException(e); } } }.start(); }
    static boolean shoot(byte[] d, int ms) throws Exception { key(ScalarInput.ISV_KEY_S1_1, true); CameraEx.focus.onDone(1, null, null); boolean passed = !key(ScalarInput.ISV_KEY_S2, true); key(ScalarInput.ISV_KEY_S2, false); key(ScalarInput.ISV_KEY_S1_1, false); if (passed && d != null) write(new File(dcim, String.format("DSC%05d.JPG", shot++)), d, ms); return passed; }
    static void draw(final String name) throws Exception { ui(new Callable<Object>() { public Object call() throws Exception {
        BufferedImage i = new BufferedImage(640, 480, 1); if (scene != null) { android.graphics.Rect r = new android.graphics.Rect(50, 0, 590, 480); i.createGraphics().drawImage(scene, r.left, r.top, r.right - r.left, r.height(), null); }
        scr().onDraw(new android.graphics.Canvas(i)); BufferedImage w = new BufferedImage(854, 480, 1); java.awt.Graphics2D g = w.createGraphics(); g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC); g.drawImage(i, 0, 0, 854, 480, null);
        javax.imageio.ImageIO.write(w, "png", new File(out, name)); return null; } }); }
    static boolean same(File p, int style, String engine) throws Exception { File t = new File(out, "ref.jpg"); ProcessBuilder b = new ProcessBuilder(engine, new File(out, "photo.jpg").getPath(), t.getPath(), "" + style, "0"); b.environment().put("JSIMD_FORCENONE", "1"); b.start().waitFor(); return Arrays.equals(Files.readAllBytes(p.toPath()), Files.readAllBytes(t.toPath())); }
    /** What the camera's screen does to it: 16 levels. */
    static void levels(String what) throws Exception { java.lang.reflect.Field x = Screen.class.getDeclaredField("print"); x.setAccessible(true); BufferedImage i = ((android.graphics.Bitmap) x.get(scr())).i; boolean all = true; for (int y = 0; y < i.getHeight(); y++) for (int c = 0; c < i.getWidth(); c++) { int p = i.getRGB(c, y); all &= (p >> 24 & 255) == 255 && (p >> 16 & 255) % 17 == 0 && (p >> 8 & 255) % 17 == 0 && (p & 255) % 17 == 0; } ok(all && i.getHeight() > 440 && Math.abs(i.getWidth() * 4 / 3. / i.getHeight() - 1148 / 1388.) < .01, what + ": exact screen colours, right size and shape (" + i.getWidth() + "x" + i.getHeight() + ")"); }
    static void start() throws Exception { ui(new Callable<Object>() { public Object call() { a = new PolaroidActivity(); a.onCreate(null); a.onResume(); a.surfaceCreated(null); a.surfaceChanged(null, 0, 640, 480); return null; } }); }
    static void stop() throws Exception { ui(new Callable<Object>() { public Object call() { a.onPause(); a.surfaceDestroyed(null); return null; } }); }

    public static void main(String[] v) throws Exception {
        out = new File(v[0]); photo = Files.readAllBytes(new File(v[1]).toPath()); Files.write(new File(out, "photo.jpg").toPath(), photo); scene = javax.imageio.ImageIO.read(new File(v[1]));
        Environment.root = new File(out, "card"); dcim = new File(Environment.root, "DCIM/103MSDCF"); dcim.mkdirs(); pol = new File(Environment.root, "POLAROID"); pol.mkdirs();
        for (int i = 1; i < 60; i++) Files.write(new File(dcim, String.format("DSC%05d.JPG", i)).toPath(), new byte[2000]);
        Files.write(new File(pol, "POL00007.TMP").toPath(), new byte[9]); Files.write(new File(pol, "holiday.txt").toPath(), new byte[9]);
        Map<String, String> before = new HashMap<String, String>(); String[] kv = { "focus-area-type", "flex-spot-m", "focus-area-type-values", "wide, center,flex-spot-m", "focus-point-x", "120", "focus-point-y", "-40", "iso-sensitivity", "800", "ev", "2", "scene-mode", "program-auto" };
        for (int i = 0; i < kv.length; i += 2) before.put(kv[i], kv[i + 1]); Camera.now = new HashMap<String, String>(before);
        start(); ok(until(3000, new Test() { public boolean ok() throws Exception { return (Boolean) f("ready"); } }), "starts and reads the card");
        ok(Camera.now.get("focus-area-type").equals("center") && Camera.now.get("iso-sensitivity").equals("0") && Camera.now.get("drive").equals("single"), "centre focus, auto ISO, single shots");
        ok(!new File(pol, "POL00007.TMP").exists() && new File(pol, "holiday.txt").exists(), "clears a half-written print, nothing else");
        draw("1-live.png"); press(ScalarInput.ISV_KEY_PLAY); ok(scr().note.equals("No prints yet"), "PLAY with no prints");
        // one photo
        File z = new File(out, "zeros.jpg"); Files.write(z.toPath(), Arrays.copyOf(photo, photo.length + 40000)); long z0 = System.currentTimeMillis(); ok(Card.whole(z) && System.currentTimeMillis() - z0 < 600, "no waiting for a photo padded with zeros, as the camera writes them");
        long t = System.currentTimeMillis(); ok(shoot(photo, 400), "the shutter reaches the camera"); ok(until(500, new Test() { public boolean ok() throws Exception { return scr().focus == 0; } }), "focus mark clears afterwards");
        ok(until(6000, new Test() { public boolean ok() throws Exception { return scr().showing(); } }), "print appears"); ok(scr().note.equals(""), "nothing written over the print"); levels("after the shot"); draw("2-print.png");
        ok(until(6000, new Test() { public boolean ok() throws Exception { return (Integer) f("saving") == 0; } }) && pic(1).exists() && same(pic(1), 0, v[2]), "Classic print saved, exactly the engine's");
        ok(until(6000, new Test() { public boolean ok() throws Exception { return !scr().showing(); } }), "review closes by itself");
        // Modern, brightness, three quick shots
        press(ScalarInput.ISV_KEY_RIGHT); ok(scr().look.equals("MODERN"), "right: Modern"); press(ScalarInput.ISV_KEY_UP); ok(scr().note.equals("Brightness +1.0") && Camera.now.get("ev").equals("3"), "up: brighter (" + scr().note + ")");
        CameraEx.focus.onDone(1, null, null); Thread.sleep(50); draw("3-modern.png");
        for (int i = 0; i < 3; i++) { ok(shoot(photo, 200), "quick shot " + (i + 1) + " goes through"); Thread.sleep(300); }
        ok(until(15000, new Test() { public boolean ok() throws Exception { return pic(4).exists() && (Integer) f("saving") == 0; } }) && same(pic(2), 1, v[2]) && same(pic(4), 1, v[2]) && !pic(5).exists(), "three quick shots, three Modern prints");
        ok(until(6000, new Test() { public boolean ok() throws Exception { return scr().showing(); } }), "last one is on screen"); key(ScalarInput.ISV_KEY_S1_1, true); ok(!scr().showing(), "half-press: straight back to live view"); key(ScalarInput.ISV_KEY_S1_1, false);
        // looking through
        press(ScalarInput.ISV_KEY_PLAY); ok(scr().foot.equals("4 / 4"), "PLAY: newest first"); levels("PLAY"); draw("4-play.png"); press(ScalarInput.ISV_KEY_RIGHT); ok(scr().foot.equals("1 / 4"), "wraps round"); press(ScalarInput.ISV_KEY_LEFT); press(ScalarInput.ISV_DIAL_KURU_COUNTERCW); ok(scr().foot.equals("3 / 4"), "left and wheel go back");
        press(ScalarInput.ISV_KEY_MENU); ok(!scr().showing() && !a.finished, "MENU closes the prints, not the app");
        ok(key(ScalarInput.ISV_KEY_MODE_DIAL, true) && key(ScalarInput.ISV_KEY_MODE_INVALID, true), "mode dial cannot close the app");
        // trouble
        shoot(Arrays.copyOf(photo, photo.length / 2), 100); ok(until(9000, new Test() { public boolean ok() throws Exception { return scr().note.startsWith("Print not saved"); } }) && (Integer) f("saving") == 0 && pol.list().length == 6, "damaged photo: says so, leaves nothing behind");
        shoot(null, 0); Files.write(new File(dcim, "DSC00900.ARW").toPath(), new byte[5000]); ok(until(9000, new Test() { public boolean ok() throws Exception { return scr().note.startsWith("RAW only"); } }), "RAW only: explains");
        // leaving while a print is being made
        shoot(photo, 100); until(5000, new Test() { public boolean ok() throws Exception { return (Integer) f("saving") > 0; } }); press(ScalarInput.ISV_KEY_MENU); boolean waited = !a.finished; ok(waited && scr().note.startsWith("Saving"), "MENU waits for the print"); ok(!shoot(null, 0), "no new shots while leaving");
        ok(until(9000, new Test() { public boolean ok() { return a.finished; } }) && pic(5).exists(), "then leaves, print saved"); stop();
        ok(Camera.log.lastIndexOf("stopPreview") < Camera.log.lastIndexOf("release") && Camera.log.lastIndexOf("release") == Camera.log.size() - 1 && Collections.frequency(Camera.log, "release") == 1, "live view stops before the camera is let go");
        before.put("drive", "single"); ok(Camera.now.equals(before), "camera settings put back"); ok(a.receivers == 0, "nothing left listening");
        for (File p : dcim.listFiles()) if (p.getName().equals("DSC00100.JPG")) ok(Arrays.equals(Files.readAllBytes(p.toPath()), photo), "original photo untouched");
        CameraEx.broken = true; start(); until(3000, new Test() { public boolean ok() throws Exception { return (Boolean) f("ready"); } }); ok(scr().note.startsWith("Camera did not start") && scr().look.equals("MODERN"), "camera busy: explains; look remembered"); press(ScalarInput.ISV_KEY_MENU); ok(a.finished, "and MENU still leaves"); stop();
        System.exit(bad ? 1 : 0);
    }
}
