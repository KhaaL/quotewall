package android.os;
import java.util.concurrent.*;
public class Handler {
    private static final ScheduledExecutorService MAIN = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "main-looper"); t.setDaemon(true); return t; });
    public Handler(Looper l) {}
    public boolean post(Runnable r) { MAIN.execute(r); return true; }
    public boolean postDelayed(Runnable r, long ms) { MAIN.schedule(r, ms, TimeUnit.MILLISECONDS); return true; }
    public void removeCallbacksAndMessages(Object o) {}
}
