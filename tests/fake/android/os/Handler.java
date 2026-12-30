package android.os;
import java.util.*; import java.util.concurrent.*;
public class Handler { final Looper l; final Map<Runnable, List<Future<?>>> q = new HashMap<Runnable, List<Future<?>>>();
 public Handler() { l = Looper.main; } public Handler(Looper l) { this.l = l; }
 public boolean post(Runnable r) { return postDelayed(r, 0); }
 public synchronized boolean postDelayed(final Runnable r, long ms) { List<Future<?>> a = q.get(r); if (a == null) q.put(r, a = new ArrayList<Future<?>>());
  a.add(l.x.schedule(new Runnable() { public void run() { try { r.run(); } catch (Throwable t) { t.printStackTrace(); System.out.println("FAIL crash " + t); System.exit(3); } } }, ms, TimeUnit.MILLISECONDS)); return true; }
 public synchronized void removeCallbacks(Runnable r) { List<Future<?>> a = q.remove(r); if (a != null) for (Future<?> f : a) f.cancel(false); } }
