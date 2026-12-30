package android.graphics;
import java.awt.image.BufferedImage;
public class Bitmap { public enum Config { ARGB_8888, RGB_565 } public BufferedImage i; public Bitmap(BufferedImage i) { this.i = i; } public int getWidth() { return i.getWidth(); } public int getHeight() { return i.getHeight(); }
 public static Bitmap createScaledBitmap(Bitmap b, int w, int h, boolean f) { BufferedImage o = new BufferedImage(w, h, 2); o.createGraphics().drawImage(b.i.getScaledInstance(w, h, 16), 0, 0, null); return new Bitmap(o); }
 public void getPixels(int[] p, int off, int stride, int x, int y, int w, int h) { i.getRGB(x, y, w, h, p, off, stride); }
 public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(new BufferedImage(w, h, 2)); }
 public static Bitmap createBitmap(int[] p, int off, int stride, int w, int h, Config c) { if (off + stride * (h - 1) + w > p.length || w <= 0 || h <= 0) throw new ArrayIndexOutOfBoundsException(); BufferedImage i = new BufferedImage(w, h, 2); i.setRGB(0, 0, w, h, p, off, stride); return new Bitmap(i); } }
