package android.os;
public class HandlerThread { Looper l; public HandlerThread(String n, int p) { l = new Looper(n); } public void start() {} public Looper getLooper() { return l; } }
