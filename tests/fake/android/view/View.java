package android.view;
public class View { public volatile int draws; public View(android.content.Context c) {} public int getWidth() { return 640; } public int getHeight() { return 480; } public void invalidate() { draws++; } protected void onDraw(android.graphics.Canvas c) {} public final void measure(int a, int b) {} }
