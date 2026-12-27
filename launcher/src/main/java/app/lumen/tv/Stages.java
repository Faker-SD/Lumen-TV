package app.lumen.tv;

import android.os.SystemClock;
import android.view.View;

import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/**
 * A long page drawn a piece at a time: what the screen shows at once, the rest between frames, so opening it holds
 * neither the picture nor the remote (the owner, 2026-12-26: Sports took a second to show and longer to go down into;
 * every game of the day was drawn before either). On the main thread.
 */
final class Stages {
    /** Of a frame's 16 ms, how long goes to it. */
    private static final long EACH_MS = 5;
    private final View on;
    private final ArrayDeque<Runnable> left = new ArrayDeque<>();
    private final Runnable some = this::some;

    Stages(View on) {
        this.on = on;
    }

    /** Drawn again from the start: what was still to come of the last time is dropped. */
    void clear() {
        left.clear();
        on.removeCallbacks(some);
    }

    void add(Runnable piece) {
        left.add(piece);
    }

    /** The first {@code n} pieces now, the others a few a frame. */
    void go(int n) {
        while (n-- > 0 && !left.isEmpty()) left.poll().run();
        if (!left.isEmpty()) on.postOnAnimation(some);
    }

    /** Pieces drawn now until {@code there} (the game that had focus, say); whether it came. */
    boolean until(BooleanSupplier there) {
        while (!there.getAsBoolean()) {
            if (left.isEmpty()) return false;
            left.poll().run();
        }
        return true;
    }

    private void some() {
        on.removeCallbacks(some);
        long end = SystemClock.uptimeMillis() + EACH_MS;
        do {
            if (left.isEmpty()) return;
            left.poll().run();
        } while (SystemClock.uptimeMillis() < end);
        if (!left.isEmpty()) on.postOnAnimation(some);
    }
}
