package android.view;
public class SurfaceView extends View { public SurfaceView(android.content.Context c) { super(c); } public SurfaceHolder getHolder() { return new SurfaceHolder() { public void addCallback(Callback c) {} public void setType(int t) {} }; } }
