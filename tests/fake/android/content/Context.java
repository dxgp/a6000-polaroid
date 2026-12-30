package android.content;
public class Context { public static final int MODE_PRIVATE = 0; public int receivers; public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { receivers++; return null; } public void unregisterReceiver(BroadcastReceiver r) { if (receivers-- == 0) throw new IllegalArgumentException(); } }
