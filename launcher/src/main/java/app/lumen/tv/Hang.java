package app.lumen.tv;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Watches the screen's own thread (the owner, 2026-12-23: the TV froze after an episode, and as it turned on, and
 * only closing Lumen from the apps list freed it; nothing was in the report, since a frozen Lumen notes nothing).
 * A background thread asks the screen every two seconds; unanswered for five, it notes where the screen is stuck,
 * as a few lines of Lumen's own code (no addresses, no names), once per freeze.
 */
final class Hang {
    private Hang() { }

    private static volatile long answered = SystemClock.uptimeMillis();
    private static boolean started;

    static synchronized void watch() {
        if (started) return;
        started = true;
        final Handler main = new Handler(Looper.getMainLooper());
        final Runnable pong = () -> answered = SystemClock.uptimeMillis();
        Thread t = new Thread(() -> {
            boolean noted = false;
            while (true) {
                main.post(pong);
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
                long late = SystemClock.uptimeMillis() - answered;
                if (late < 5000) {
                    noted = false;
                    continue;
                }
                if (noted) continue;
                noted = true;
                try {
                    StringBuilder b = new StringBuilder("the screen didn't answer for " + (late / 1000) + " s, at:");
                    int n = 0;
                    for (StackTraceElement e : Looper.getMainLooper().getThread().getStackTrace()) {
                        b.append('\n').append(e.getClassName().replace("app.lumen.tv.", "")).append('.').append(e.getMethodName())
                                .append(':').append(e.getLineNumber());
                        if (++n >= 14) break;
                    }
                    Trouble.note("HANG", b.toString());
                } catch (RuntimeException e) {
                    // nothing to note
                }
            }
        }, "hang watch");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }
}
