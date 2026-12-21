package app.lumen.tv;

import android.content.Context;

/**
 * Lumen's own colour: orange unless the owner picks another in Settings → General, and then every place that was
 * orange takes it, in Sports, Movies, Live TV, the player and the settings (the owner, 2026-12-21).
 */
final class Tint {
    static final int ORANGE = 0xFFFF6A3D;
    static final String KEY = "lumen_colour";
    static final int[] COLOURS = {ORANGE, 0xFFE5304A, 0xFFEC4899, 0xFF8B5CF6, 0xFF3B82F6, 0xFF06B6D4, 0xFF14B8A6, 0xFF22C55E, 0xFFF2A100, 0xFFFFFFFF};
    static final int[] NAMES = {R.string.tint_orange, R.string.tint_red, R.string.tint_pink, R.string.tint_purple, R.string.tint_blue,
            R.string.tint_cyan, R.string.tint_teal, R.string.tint_green, R.string.tint_gold, R.string.tint_white};

    /** The colour now; read once each time an activity starts, and again when it's changed. */
    static volatile int main = ORANGE;

    private Tint() {
    }

    static void read(Context c) {
        main = Prefs.of(c).getInt(KEY, ORANGE);
    }

    static void set(Context c, int colour) {
        main = colour;
        Prefs.of(c).edit().putInt(KEY, colour).apply();
    }

    /** The colour with its own see-through amount (0x00 to 0xFF). */
    static int a(int alpha) {
        return (alpha << 24) | (main & 0xFFFFFF);
    }

    /**
     * Behind white words (a key picked, a row in focus): the colour itself, but white made a soft grey there, so
     * the words still read (the owner, 2026-12-21: white as Lumen's colour).
     */
    static int fill() {
        return main == 0xFFFFFFFF ? 0xFF6B6E78 : main;
    }

    /** A little lighter, where the orange was a softer one. */
    static int light() {
        return Ui.mix(main, 0xFFFFFFFF, 0.25f);
    }

    static int index() {
        for (int i = 0; i < COLOURS.length; i++) if (COLOURS[i] == main) return i;
        return 0;
    }
}
