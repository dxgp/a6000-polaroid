package android.graphics;
import java.awt.*; import java.awt.geom.*; import java.awt.image.BufferedImage;
public class Canvas { public final BufferedImage i; final Graphics2D g; public Canvas(BufferedImage i) { this.i = i; g = i.createGraphics(); g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON); g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); }
 void c(int c) { g.setColor(new java.awt.Color(c, true)); } public void drawColor(int c) { c(c); g.fillRect(0, 0, i.getWidth(), i.getHeight()); }
 public void drawRect(float a, float b, float x, float y, Paint p) { c(p.c); g.fill(new Rectangle2D.Float(a, b, x - a, y - b)); }
 public void drawLine(float a, float b, float x, float y, Paint p) { c(p.c); g.setStroke(new BasicStroke(p.w)); g.draw(new Line2D.Float(a, b, x, y)); }
 public void drawCircle(float x, float y, float r, Paint p) { c(p.c); g.fill(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r)); }
 public void drawBitmap(Bitmap b, float x, float y, Paint p) { if (x != (int) x || y != (int) y) throw new RuntimeException("blurred"); g.drawImage(b.i, (int) x, (int) y, null); }
 public void drawBitmap(Bitmap b, Rect s, RectF d, Paint p) { AffineTransform t = new AffineTransform(); t.translate(d.l, d.t); t.scale((d.r - d.l) / b.getWidth(), (d.b - d.t) / b.getHeight()); g.drawImage(b.i, t, null); }
 public void drawText(String s, float x, float y, Paint p) { Font f = new Font("Helvetica", 0, 1).deriveFont(AffineTransform.getScaleInstance(p.size * p.sx, p.size)); g.setFont(f); float w = (float) f.getStringBounds(s, g.getFontRenderContext()).getWidth(); if (p.a == Paint.Align.RIGHT) x -= w; if (p.shadow != 0) { c(p.shadow); g.drawString(s, x + 1, y + 1); } c(p.c); g.drawString(s, x, y); } }
