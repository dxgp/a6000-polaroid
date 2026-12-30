package android.view;
public interface SurfaceHolder { int SURFACE_TYPE_PUSH_BUFFERS = 3; interface Callback { void surfaceCreated(SurfaceHolder h); void surfaceChanged(SurfaceHolder h, int f, int w, int hh); void surfaceDestroyed(SurfaceHolder h); } void addCallback(Callback c); void setType(int t); }
