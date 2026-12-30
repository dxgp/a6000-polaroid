package android.graphics;
import java.awt.image.BufferedImage;
public class BitmapFactory { public static class Options { public int inSampleSize; public Bitmap.Config inPreferredConfig; } public static Bitmap decodeFile(String f, Options o) { try { BufferedImage a = javax.imageio.ImageIO.read(new java.io.File(f)); int w = a.getWidth() / o.inSampleSize, h = a.getHeight() / o.inSampleSize; BufferedImage b = new BufferedImage(w, h, 2); b.createGraphics().drawImage(a.getScaledInstance(w, h, 16), 0, 0, null); return new Bitmap(b); } catch (Exception e) { return null; } } }
