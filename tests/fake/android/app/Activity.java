package android.app;
import android.os.*; import android.view.*; import android.content.*;
public class Activity extends Context { public boolean finished; public static SharedPreferences prefs = new SharedPreferences();
 protected void onCreate(Bundle b) {} protected void onResume() {} protected void onPause() {} protected void onDestroy() {} public void setContentView(View v) {} public SharedPreferences getPreferences(int m) { return prefs; }
 public void finish() { finished = true; } public boolean onKeyDown(int k, KeyEvent e) { return false; } public boolean onKeyUp(int k, KeyEvent e) { return false; } }
