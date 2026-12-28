package app.lumen.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/**
 * The screensaver's films: Movies' spotlight as large as the screen, one title after another, its picture drifting slowly,
 * its logo and a few words (the owner, 2026-12-28: "a giant spotlight"). The titles are those of the person's own Movies:
 * TMDB's with their key, else their add-ons' first rows. The photographs lie beneath, shown when no title can be had.
 */
final class FilmSaver extends FrameLayout {
    interface Listener {
        /** A film fills the screen now. */
        void shown();

        /** None can be had: what lies beneath shows. */
        void lost();
    }

    private static final long SHOW_MS = 14_000, FADE_MS = 1_600;
    private static final int MOST = 60;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Compat.background("film-saver", android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private final Listener listener;
    private final ImageView[] pic = new ImageView[2];
    private final LinearLayout words;
    private final View shade;
    private final ImageView logo;
    private final TextView name, line, about;
    private final boolean light;
    private final int wide;
    private int top, turn, at, missed;
    private boolean running, showing, quiet;
    private List<Stremio.Preview> films;

    FilmSaver(Context c, Listener l) {
        super(c);
        listener = l;
        light = Perf.light(c);
        int w = Math.min(1920, c.getResources().getDisplayMetrics().widthPixels);
        // two of them at once as one gives way to the next: smaller where Lumen has little memory
        wide = light || Runtime.getRuntime().maxMemory() <= (256L << 20) ? Math.min(1280, w) : Math.max(1280, w);
        for (int i = 0; i < 2; i++) {
            pic[i] = new ImageView(c);
            pic[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic[i].setAlpha(0f);
            addView(pic[i], PlayHub.match());
        }
        shade = new View(c);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xB3050506, 0x4D050506, 0x00050506}));
        addView(shade, PlayHub.match());
        words = new LinearLayout(c);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setAlpha(0f);
        logo = new ImageView(c);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        logo.setAdjustViewBounds(true);
        logo.setMaxWidth(Ui.dp(360));
        logo.setMaxHeight(Ui.dp(120));
        words.addView(logo, new LinearLayout.LayoutParams(-2, -2));
        name = Ui.text(c, 38, Ui.heavy, 0xFFFFFFFF);
        name.setSingleLine(false);
        name.setMaxLines(2);
        words.addView(name, new LinearLayout.LayoutParams(Ui.dp(520), -2));
        line = Ui.text(c, 14, Ui.semibold, 0xE6FFFFFF);
        words.addView(line, PlayHub.lp(-2, -2, 0, 12, 0, 0));
        about = Ui.text(c, 13.5f, Ui.regular, 0xCCFFFFFF);
        about.setSingleLine(false);
        about.setMaxLines(3);
        about.setEllipsize(android.text.TextUtils.TruncateAt.END);
        about.setLineSpacing(Ui.dpf(2), 1f);
        words.addView(about, PlayHub.lp(Ui.dp(440), -2, 0, 8, 0, 0));
        LayoutParams l0 = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        // over the clock and the date
        l0.setMargins(Ui.dp(64), 0, 0, Ui.dp(212));
        addView(words, l0);
    }

    /** Only the pictures (music playing has the words). */
    void onlyPictures(boolean on) {
        quiet = on;
        if (on) words.animate().alpha(0f).setDuration(600).start();
    }

    void start() {
        if (running) return;
        running = true;
        missed = 0;
        next(++turn, 0);
    }

    void stop() {
        running = false;
        showing = false;
        turn++;
        main.removeCallbacksAndMessages(null);
        for (ImageView i : pic) {
            i.animate().cancel();
            i.setAlpha(0f);
            i.setImageDrawable(null);
        }
        words.animate().cancel();
        words.setAlpha(0f);
        logo.setImageDrawable(null);
    }

    /** For good: its thread too. */
    void release() {
        stop();
        io.shutdownNow();
    }

    /** The next film's picture and logo read, then shown once the one there has had its time. */
    private void next(final int mine, final long notBefore) {
        final Context app = getContext().getApplicationContext();
        io.execute(() -> {
            if (mine != turn) return;
            if (films == null || films.isEmpty()) films = titles(app);
            final List<Stremio.Preview> all = films;
            Bitmap b = null, lg = null;
            Stremio.Preview p = null;
            for (int k = 0; k < 6 && b == null && mine == turn && !all.isEmpty(); k++) {
                p = all.get(at++ % all.size());
                b = Posters.fetch(Posters.bestFor(p.raw.optString("background"), wide), wide);
                if (b == null) b = Posters.fetch(Posters.quickest(p.raw.optString("background")), wide);
            }
            if (b != null) {
                String u = p.id.startsWith("tmdb:") ? Tmdb.logo(app, p.id) : p.raw.optString("logo", "");
                if (u.isEmpty() && p.id.startsWith("tt")) u = "https://images.metahub.space/logo/medium/" + p.id + "/img";
                if (!u.isEmpty()) lg = Posters.fetch(u, Ui.dp(500));
            }
            final Bitmap picture = b, mark = lg;
            final Stremio.Preview film = p;
            main.post(() -> {
                if (mine != turn || !running) return;
                if (picture == null) {
                    // no internet, or no titles: the photographs, and another try later
                    if (++missed >= 2 || films == null || films.isEmpty()) {
                        if (showing || missed == 1) listener.lost();
                        showing = false;
                        for (ImageView i : pic) i.animate().alpha(0f).setDuration(FADE_MS).start();
                        words.animate().alpha(0f).setDuration(600).start();
                        films = null;
                    }
                    main.postDelayed(() -> next(mine, 0), 60_000);
                    return;
                }
                missed = 0;
                main.postDelayed(() -> show(mine, film, picture, mark), Math.max(0, notBefore - android.os.SystemClock.uptimeMillis()));
            });
        });
    }

    private void show(final int mine, final Stremio.Preview p, Bitmap b, Bitmap mark) {
        if (mine != turn || !running) return;
        final ImageView in = pic[1 - top], out = pic[top];
        top = 1 - top;
        in.animate().cancel();
        in.setImageBitmap(b);
        in.setAlpha(0f);
        in.setScaleX(1f);
        in.setScaleY(1f);
        in.bringToFront();
        // the shade and the words stay over it
        shade.bringToFront();
        words.bringToFront();
        in.animate().alpha(1f).setDuration(FADE_MS).setInterpolator(Ui.SOFT).withEndAction(() -> {
            out.animate().cancel();
            out.setAlpha(0f);
            out.setImageDrawable(null);
        }).start();
        if (!light) {
            android.animation.ObjectAnimator zoom = android.animation.ObjectAnimator.ofPropertyValuesHolder(in,
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.07f), android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.07f));
            zoom.setDuration(SHOW_MS + 2 * FADE_MS);
            zoom.setInterpolator(new android.view.animation.LinearInterpolator());
            zoom.start();
        }
        words.animate().alpha(0f).setStartDelay(0).setDuration(showing ? 600 : 0).withEndAction(() -> {
            if (mine != turn || !running) return;
            logo.setImageBitmap(mark);
            logo.setVisibility(mark != null ? VISIBLE : GONE);
            name.setText(p.name);
            name.setVisibility(mark != null ? GONE : VISIBLE);
            StringBuilder s = new StringBuilder(getContext().getString(p.type.equals("series") ? R.string.hero_series : R.string.hero_movie));
            if (!p.year.isEmpty()) s.append("  \u2022  ").append(p.year);
            String stars = p.raw.optString("imdbRating", "");
            if (!stars.isEmpty()) s.append("  \u2022  \u2605 ").append(stars);
            line.setText(s);
            String text = p.raw.optString("description", "");
            about.setText(text);
            about.setVisibility(text.isEmpty() ? GONE : VISIBLE);
            // never quite in the same place, for the screen's sake
            words.setTranslationX((float) (Math.random() * Ui.dp(20)));
            words.setTranslationY((float) (-Math.random() * Ui.dp(14)));
            if (!quiet) words.animate().alpha(1f).setStartDelay(500).setDuration(1000).withEndAction(null).start();
        }).start();
        if (!showing) {
            showing = true;
            listener.shown();
        }
        next(mine, android.os.SystemClock.uptimeMillis() + SHOW_MS);
    }

    /** Whether there's anywhere to take titles from, and they're for whoever is watching (a kids' profile has the photographs). */
    static boolean can(Context c) {
        return !Profiles.kids(c) && (Tmdb.on(c) || !Stremio.installed(c).isEmpty());
    }

    /** What Movies shows: this week's films and series, in no order. Off the main thread. */
    private static List<Stremio.Preview> titles(Context c) {
        List<Stremio.Preview> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (!can(c)) return out;
        if (Tmdb.on(c)) for (Tmdb.List_ r : new Tmdb.List_[]{Tmdb.HERO, Tmdb.ROWS[0], Tmdb.ROWS[1], Tmdb.ROWS[2]}) {
            try {
                take(out, seen, Tmdb.list(c, r, 1));
            } catch (IOException | RuntimeException ignored) {
                // the next row
            }
        }
        if (out.isEmpty()) {
            int asked = 0;
            for (Stremio.Addon a : Stremio.installed(c)) for (Stremio.Catalog k : a.catalogs) {
                if (asked >= 5 || out.size() >= MOST || !k.browsable() || !(k.type.equals("movie") || k.type.equals("series"))) continue;
                asked++;
                try {
                    take(out, seen, Stremio.catalog(a, k, null, 0));
                } catch (IOException | RuntimeException ignored) {
                    // the next row
                }
            }
        }
        Collections.shuffle(out);
        return out;
    }

    private static void take(List<Stremio.Preview> out, Set<String> seen, List<Stremio.Preview> of) {
        int n = 0;
        for (Stremio.Preview p : of) {
            if (n >= 20 || out.size() >= MOST) return;
            if (p.raw.optString("background", "").isEmpty() || !seen.add(p.id)) continue;
            out.add(p);
            n++;
        }
    }
}
