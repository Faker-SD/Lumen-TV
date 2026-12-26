package app.lumen.tv;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * What the screens behind the player can let go when a film starts (owner, 2026-12-02: a film's Play
 * ran Lumen out of memory, 1 GB, with home's photos, Movies' posters and their previews still held).
 * Each screen says what it can drop; the player asks them all as a film opens. They come back by
 * themselves when their screen is shown again.
 */
final class Mem {
    private Mem() { }

    /** What the player last had on, in a word or two: never its name. */
    static volatile String playing = "a title's page";

    private static final Map<Object, Runnable> DROPPERS = new WeakHashMap<>();

    /** {@code owner}'s way to let its pictures go; kept only while the owner is. */
    static synchronized void add(Object owner, Runnable drop) {
        DROPPERS.put(owner, drop);
    }

    /**
     * {@code owner} closed: forgotten at once. Its way to let go holds it (it's a piece of it), so the map being weak
     * never let one go: every title's screen ever opened stayed, pictures and all, until Android closed Lumen (the
     * owner's report, 2026-12-25).
     */
    static synchronized void remove(Object owner) {
        DROPPERS.remove(owner);
    }

    private static synchronized int screens() {
        return DROPPERS.size();
    }

    /** Everything droppable, let go now, on the main thread. */
    static void free() {
        Runnable[] all;
        synchronized (Mem.class) {
            all = DROPPERS.values().toArray(new Runnable[0]);
        }
        for (Runnable r : all) {
            try {
                r.run();
            } catch (RuntimeException e) {
                Trouble.caught("freeing memory for a film", e);
            }
        }
        FocusGif.drop();
        Runtime rt = Runtime.getRuntime();
        Trouble.note("MEM", "a film opens: " + ((rt.totalMemory() - rt.freeMemory()) >> 20) + " of " + (rt.maxMemory() >> 20) + " MB in use after freeing");
    }

    /**
     * The whole of Lumen's memory, pictures and the player included (PSS), noted off the main thread: the TV froze
     * after an episode, with no HANG noted, so the TV itself may have run short (the owner, 2026-12-23).
     */
    static void noteAll(final String when) {
        new SafeThread(() -> {
            try {
                android.os.Debug.MemoryInfo m = new android.os.Debug.MemoryInfo();
                android.os.Debug.getMemoryInfo(m);
                Runtime rt = Runtime.getRuntime();
                Trouble.note("MEM", when + ": all " + (m.getTotalPss() >> 10) + " MB (pictures and player included), " + ((rt.totalMemory() - rt.freeMemory()) >> 20) + " MB of " + (rt.maxMemory() >> 20) + " in Lumen's own; "
                        + screens() + " screens" + stat(m, "native-heap", "native") + stat(m, "graphics", "graphics") + stat(m, "code", "code") + stat(m, "private-other", "other") + stat(m, "system", "shared and swapped"));
            } catch (RuntimeException ignored) {
            }
        }).start();
    }

    /** One part of the whole, so the next report says where it went. */
    private static String stat(android.os.Debug.MemoryInfo m, String key, String name) {
        if (android.os.Build.VERSION.SDK_INT < 23) return "";
        String v = m.getMemoryStat("summary." + key);
        try {
            return v == null ? "" : ", " + name + " " + (Long.parseLong(v) >> 10) + " MB";
        } catch (NumberFormatException e) {
            return "";
        }
    }
}
