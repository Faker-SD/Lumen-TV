package app.lumen.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import java.io.IOException;
import android.widget.Toast;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Play's player, on ExoPlayer (AndroidX Media3): HLS, DASH, MPEG-TS, MP4 and MKV, with the headers
 * a stream asks for. It keeps going the way Vesper's engine does: a picture that hasn't moved for
 * 12 seconds is a stall and the stream is opened again, a dropped connection reconnects with a
 * longer wait each time, and once a stream has played 20 seconds without trouble its count starts
 * over. Only when that fails does it say so; then OK (or Menu at any time) hands the stream to
 * another app (VLC, MX Player, Just Player).
 *
 * <p>The remote as on a TV: on a channel Up and Down (or CH+ / CH−) change channel; on a film OK
 * pauses and Left / Right skip ten seconds. Back stops.
 */
public class PlayVideo extends Activity {
    private static final long SKIP_MS = 10_000;
    /** Settings → Player: how long the controls stay up; the wait before a stream plays; audio and subtitle languages. */
    static final String HIDE_MS = "ctl_hide_ms", BUFFER_MS = "play_buffer_ms", AUDIO_LANG = "audio_lang", SUB_LANG = "sub_lang", SUB_AUTO = "sub_auto";
    /** Subtitles: forced ones only when the sound is in their language; sound descriptions and speakers taken out. */
    static final String SUB_FORCED = "sub_forced", SUB_SDH = "sub_sdh";
    /** OpenSubtitles' free subtitles when no add-on gives any (on by default; the owner, 2026-12-23). */
    static final String BUILTIN_SUBS = "builtin_subs";

    private static final java.util.regex.Pattern SDH = java.util.regex.Pattern.compile(
            "\\[[^\\]]*\\]|\\([^)]*\\)|♪[^♪]*♪|^\\s*[-–]?\\s*[A-ZÀ-Ý][A-ZÀ-Ý0-9 .'’-]{1,24}:\\s*", java.util.regex.Pattern.MULTILINE);

    /** A subtitle without its sound descriptions and speaker names, when asked (empty lines dropped). */
    private CharSequence plainSub(CharSequence text) {
        if (text == null || text.length() == 0 || !Prefs.of(this).getBoolean(SUB_SDH, false)) return text;
        String t = SDH.matcher(text.toString()).replaceAll("");
        StringBuilder b = new StringBuilder();
        for (String line : t.split("\n")) {
            String l = line.trim();
            if (l.isEmpty() || l.equals("-")) continue;
            if (b.length() > 0) b.append('\n');
            b.append(l);
        }
        return b.toString();
    }

    private long barMs() {
        int ms = Prefs.of(this).getInt(HIDE_MS, 4000);
        // a live channel or a game: its name and buttons go after 2 s (owner, 2026-12-01), sooner if so set
        return queue != null && !queue.isEmpty() && item().live ? Math.min(ms, 2000) : ms;
    }
    /** Vesper's numbers: a still picture this long is a stall; this long without one, and the tries start over. */
    private static final long STALL_MS = 12_000, STABLE_MS = 20_000;
    private static final int LIVE_TRIES = 6, FILM_TRIES = 2;

    static final class Item {
        final String title, url, logo, kicker;
        final Map<String, String> headers;
        final boolean live;
        /** A film's source as its add-on gave it: the add-on, its name ("1080P ⚡ Remux"), its description. */
        String addon = "", name = "", desc = "";
        /** The file's own size in bytes (0: not said) and the release it belongs to (a season pack), for the next episode. */
        long bytes;
        String pack = "";
        /** Its release group ("qxr"), from the file's name first (an aggregator's description is its own words), else
         *  its description's; else "n:" its name as the add-on gives it ("2K · SEL"), for the next episode. */
        String rel = "";
        /** A live channel's language ("en", "es"…; "" not known), for the player's Language button. */
        String lang = "";
        /** Subtitles the source carries itself ({url, lang, add-on}). */
        List<String[]> subs = new ArrayList<>();

        Item(String title, String url, String logo, String kicker, boolean live, Map<String, String> headers) {
            this.title = title;
            this.url = url;
            this.logo = logo == null ? "" : logo;
            this.kicker = kicker == null ? "" : kicker;
            this.live = live;
            // the channel's own map, not a copy: a queue of a whole list stays small
            this.headers = headers != null ? headers : java.util.Collections.<String, String>emptyMap();
        }
    }

    /** What plays and what the channel keys step through; set just before the player opens. */
    private static List<Item> queue = new ArrayList<>();
    /**
     * Counted at each opening, and which one this player is. Android can close the last player seconds after the next has
     * opened: it emptied the list the new one was to play, which then closed without a word, the next episode never on
     * (the owner, 2026-12-28), or stopped Lumen (report 19).
     */
    private static int starts;
    private int mine;

    /** A newer player has been opened: what's shared is that one's now. */
    private boolean replaced() {
        return mine != starts;
    }

    static List<Item> queue() {
        return queue;
    }

    /** A source its add-on marks locked (🔒: a premium one not paid for). */
    static boolean locked(Item it) {
        String t = it.name + " " + it.desc + " " + it.kicker;
        return t.contains("\uD83D\uDD12") || t.contains("\uD83D\uDD10");
    }

    /** The locked ones after the rest, each kept in its order (the owner, 2026-12-21). */
    static void lockedLast(List<Item> l) {
        List<Item> open = new ArrayList<>(), shut = new ArrayList<>();
        for (Item it : l) (locked(it) ? shut : open).add(it);
        if (shut.isEmpty()) return;
        l.clear();
        l.addAll(open);
        l.addAll(shut);
    }

    /** More sources for what plays, after its own (another add-on's for the same game), none twice. */
    static void addSources(List<Item> more) {
        List<Item> all = new ArrayList<>(queue);
        java.util.Set<String> had = new java.util.HashSet<>();
        for (Item it : all) had.add(it.url);
        for (Item it : more) if (had.add(it.url)) all.add(it);
        queue = all;
    }
    private static int startAt;
    /** The queue is a film's sources, best first: one that won't play gives way to the next. */
    private static boolean sources;
    /** A game's options (its feeds and their versions): Up and Down step through them, as the remote's channel keys do. */
    private static boolean options;
    /** How many sources are tried before the list is shown to choose from. */
    static final String TRIED_KEY = "movies_sources_tried", UPDOWN = "live_updown_zap";

    /** Settings → Movies: how many sources are tried before they're shown to choose from. */
    static int sourcesTried(Context c) {
        return Math.max(1, Math.min(8, Prefs.of(c).getInt(TRIED_KEY, 3)));
    }
    /** What the player says back when no source it tried would play: show them all. */
    static final int NONE_PLAYED = Activity.RESULT_FIRST_USER;

    /** A film's picture (its background), shown with Loading till the picture comes; and the film it's for. */
    static volatile String cover, coverId;
    /** The same film's logo, name and IMDb rating, for the Loading screen (the owner, 2026-12-22). */
    static volatile String coverLogo, coverName, coverRating;
    /** The episode about to play ("S2 E37"), under the name on the loading screen; "" for a film. */
    static volatile String coverWhat = "";
    private FrameLayout coverBox;

    /** The film's picture for {@code w}: the one its page showed, else its poster. */
    static String coverFor(Progress.Entry w) {
        if (w == null) return null;
        if (cover != null && coverId != null && coverId.equals(w.metaId)) return cover;
        // not from its page (a card, Search, a collection): its wide picture by its IMDb id, not the tall poster cut
        // down (the owner, 2026-12-25, Elf: the picture looked wrong and no logo)
        if (w.metaId != null && w.metaId.matches("tt\\d+")) return "https://images.metahub.space/background/large/" + w.metaId + "/img";
        return w.poster == null || w.poster.isEmpty() ? null : w.poster;
    }

    /** The film's picture full screen, darkened, a ring and "Loading" in the middle. */
    static FrameLayout loadingCover(Context c, Posters art, String img) {
        FrameLayout f = new FrameLayout(c);
        f.setBackgroundColor(0xFF000000);
        f.setClickable(true);
        if (img != null && !img.isEmpty() && art != null) {
            ImageView iv = new ImageView(c);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(iv, new FrameLayout.LayoutParams(-1, -1));
            // the whole screen's width, from the largest picture the server has (it came soft: owner, 2026-11-29)
            String big = img.replace("/background/medium/", "/background/large/").replace("/background/small/", "/background/large/")
                    .replace("/poster/small/", "/poster/large/").replace("/poster/medium/", "/poster/large/")
                    .replaceAll("image\\.tmdb\\.org/t/p/w\\d+/", "image.tmdb.org/t/p/original/");
            // at the spotlight's own size: the picture home's spotlight already holds shows at once, no black while
            // another size is fetched (the owner, 2026-12-24, a video)
            int w = Math.min(1920, c.getResources().getDisplayMetrics().widthPixels);
            boolean small = Perf.light(c) || Runtime.getRuntime().maxMemory() <= (256L << 20);
            art.into(iv, big, small ? Math.min(1280, w) : Math.max(w, 1280));
        }
        // darker toward the foot, where the logo and the bar sit
        View dim = new View(c);
        dim.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66000000, 0x8C000000, 0xE6000000}));
        f.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        // the film's logo (else its name), its rating, and a bar, in the middle a little low (the owner, 2026-12-22:
        // as another app shows a film opening, but in the middle and lower, and clearer)
        LinearLayout mid = new LinearLayout(c);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean same = img != null && img.equals(cover) && coverId != null;
        String logo = same ? coverLogo : null, name = same ? coverName : null, rating = same ? coverRating : null;
        // its logo by the same IMDb id when its page didn't give one
        if ((logo == null || logo.isEmpty()) && img != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("metahub\\.space/background/\\w+/(tt\\d+)/").matcher(img);
            if (m.find()) logo = "https://images.metahub.space/logo/medium/" + m.group(1) + "/img";
        }
        if (logo != null && !logo.isEmpty() && art != null) {
            ImageView lg = new ImageView(c);
            lg.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.into(lg, logo, Ui.dp(520));
            mid.addView(lg, new LinearLayout.LayoutParams(Ui.dp(320), Ui.dp(96)));
        } else if (name != null && !name.isEmpty()) {
            TextView n = Ui.text(c, 30, Ui.heavy, 0xFFFFFFFF);
            n.setGravity(Gravity.CENTER);
            n.setText(name);
            mid.addView(n, new LinearLayout.LayoutParams(-2, -2));
        }
        if (rating != null && !rating.isEmpty()) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView imdb = Ui.text(c, 10, Ui.heavy, 0xFF000000);
            imdb.setText("IMDb");
            imdb.setPadding(Ui.dp(5), Ui.dp(1), Ui.dp(5), Ui.dp(1));
            android.graphics.drawable.GradientDrawable y = new android.graphics.drawable.GradientDrawable();
            y.setColor(0xFFF5C518);
            y.setCornerRadius(Ui.dpf(3));
            imdb.setBackground(y);
            row.addView(imdb);
            TextView r = Ui.text(c, 13, Ui.bold, 0xFFFFFFFF);
            r.setText("  " + rating);
            row.addView(r);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
            rl.topMargin = Ui.dp(10);
            mid.addView(row, rl);
        }
        String what = coverWhat;
        if (what != null && !what.isEmpty()) {
            TextView w = Ui.text(c, 16, Ui.bold, 0xE6FFFFFF);
            w.setText(what);
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
            wl.topMargin = Ui.dp(10);
            mid.addView(w, wl);
        }
        android.widget.ProgressBar bar = new android.widget.ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        bar.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Tint.main));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Ui.dp(200), Ui.dp(6));
        bl.topMargin = Ui.dp(22);
        mid.addView(bar, bl);
        TextView t = Ui.text(c, 14, Ui.semibold, 0xFFFFFFFF);
        t.setText(R.string.pv_loading);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = Ui.dp(10);
        mid.addView(t, tl);
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        ml.bottomMargin = (int) (c.getResources().getDisplayMetrics().heightPixels * 0.16f);
        f.addView(mid, ml);
        return f;
    }

    private void hideCover() {
        final FrameLayout c = coverBox;
        if (c == null) return;
        coverBox = null;
        c.animate().alpha(0f).setDuration(250).withEndAction(() -> root.removeView(c)).start();
    }

    /** What's playing, for Continue watching (a film or an episode; null for a channel), and where it starts. */
    static Progress.Entry watching;
    /** Where a phone was when it sent this here (the owner, 2026-12-08): the TV starts there, once. */
    static long sentPos;

    /**
     * The source played last (the owner, 2026-12-06: "LAST PLAYED" on it in Sources): this very film's or
     * episode's, or for a new episode the same release (season pack) the last one played from.
     */
    static boolean playedLast(android.content.Context c, String videoId, String metaId, String addon, String desc, String pack) {
        android.content.SharedPreferences p = Prefs.of(c);
        String file = videoId == null ? null : p.getString("last_file:" + videoId, null);
        if (file != null) return file.equals(addon + "\n" + desc);
        String pk = metaId == null ? null : p.getString("pack:" + metaId, null);
        return pk != null && pack != null && !pack.isEmpty() && pk.equals(addon + "\n" + pack);
    }

    /** A release's group: the word after its last dash ("...H265-QxR"), or its last [bracketed] word; "" if none. */
    /** The release an episode's source belongs to, for the next one (see {@link Item#rel}). */
    static String relOf(String filename, String desc, String name) {
        String g = releaseOf(filename);
        if (g.isEmpty()) g = releaseOf(desc);
        if (g.isEmpty() && name != null && !name.trim().isEmpty()) g = "n:" + name.trim().replace('\n', ' ');
        return g;
    }

    static String releaseOf(String desc) {
        if (desc == null) return "";
        String first = desc.split("\n")[0].trim();
        java.util.regex.Matcher b = java.util.regex.Pattern.compile("\\[([^\\]]+)\\]\\s*$").matcher(first);
        if (b.find()) return b.group(1).toLowerCase(java.util.Locale.ROOT);
        java.util.regex.Matcher d = java.util.regex.Pattern.compile("-([A-Za-z0-9]+)(\\.[a-z0-9]{2,4})?\\s*$").matcher(first);
        return d.find() ? d.group(1).toLowerCase(java.util.Locale.ROOT) : "";
    }

    /** [s] with an orange LAST PLAYED tag after it. */
    static CharSequence lastTag(CharSequence s) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(s);
        b.append("   ");
        int from = b.length();
        b.append(" LAST PLAYED ");
        b.setSpan(new android.text.style.BackgroundColorSpan(Tint.main), from, b.length(), 0);
        b.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFFFFF), from, b.length(), 0);
        b.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), from, b.length(), 0);
        b.setSpan(new android.text.style.RelativeSizeSpan(0.8f), from, b.length(), 0);
        return b;
    }

    /** A film's sources: the first that plays, trying the next when one won't; NONE_PLAYED back when none did. */
    static void startSources(Activity a, List<Item> items, int request) {
        startSources(a, items, request, null);
    }

    /** The same, remembered in Continue watching as {@code what} and opened at its {@code pos}. */
    static void startSources(Activity a, List<Item> items, int request, Progress.Entry what) {
        options = false;
        sentFilm = false;
        watching = what;
        queue = items;
        starts++;
        startAt = 0;
        sources = true;
        a.startActivityForResult(new Intent(a, PlayVideo.class), request);
    }

    /** One source chosen by hand: played as itself (not tried in turn), remembered as {@code what}. */
    static void startChosen(Activity a, List<Item> items, int request, Progress.Entry what) {
        options = false;
        sentFilm = false;
        watching = what;
        queue = items;
        starts++;
        startAt = 0;
        sources = false;
        a.startActivityForResult(new Intent(a, PlayVideo.class), request);
    }

    static void start(Context c, List<Item> items, int at) {
        start(c, items, at, false);
    }

    /** {@code gameOptions}: the list is the ways to watch one game, and Up / Down move between them. */
    static void start(Context c, List<Item> items, int at, boolean gameOptions) {
        options = gameOptions;
        sentFilm = false;
        sources = false;
        watching = null;
        queue = items;
        starts++;
        startAt = Math.max(0, Math.min(at, items.size() - 1));
        Intent i = new Intent(c, PlayVideo.class);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** {@code it} in another app: Android asks which, each time, unless one was set as the default. */
    static Intent external(Item it) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse(it.url), "video/*");
        i.putExtra("title", it.title);
        // MX Player, Just Player and others read headers as a flat array: name, value, name, value
        if (!it.headers.isEmpty()) {
            String[] h = new String[it.headers.size() * 2];
            int n = 0;
            for (Map.Entry<String, String> e : it.headers.entrySet()) {
                h[n++] = e.getKey();
                h[n++] = e.getValue();
            }
            i.putExtra("headers", h);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return Intent.createChooser(i, it.title);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    FrameLayout root;
    private SurfaceView surface;
    private LinearLayout bar;
    /** The bottom's dark band (a film's controls, a channel's name): off behind a live channel's buttons. */
    private android.graphics.drawable.Drawable panelBg;
    private TextView kicker, title, status;
    private ImageView logo;
    Posters art;
    ExoPlayer player;
    int at;
    /** Given up on this stream: OK hands it to another app. */
    private boolean failed;
    private int tries;
    /** When the picture last moved, and where it was then; when the stream last (re)opened. */
    private long movedAt, lastPos = -1, openedAt;
    private int videoW, videoH;
    /** This stream showed a picture; and how many sources have been tried. */
    private boolean started;
    private int triedSources = 1;
    /** Gone back to where Continue watching left it; when it was last saved. */
    private boolean resumed;
    private long savedAt;
    /** A source that hasn't started in this long counts as not working. */
    private static final long START_MS = 20_000;
    private final Runnable hideBar = () -> {
        // the controls left alone a while: they go as Nuvio's do (paused, they stay)
        if (this.panels != null && this.panels.isOpen()) {
            main.postDelayed(this.hideBar, barMs());
            return;
        }
        if (this.ctlOpen) {
            if (player != null && !player.getPlayWhenReady()) {
                main.postDelayed(this.hideBar, barMs());
                return;
            }
            this.ctlOpen = false;
            for (int i = 0; i < this.buttons.getChildCount(); i++) this.buttons.getChildAt(i).setFocusable(false);
        }
        this.panel.animate().alpha(0f).setDuration(400).withEndAction(() -> {
            // the bar gone: Skip is OK's again
            skipUp = false;
            paintSkip();
            // "…" left open: shut with the bar, not found open the next time
            if (!this.ctlOpen) closeMore();
        }).start();
    };
    private LinearLayout panel, controls, buttons;
    private boolean ctlOpen;
    private android.widget.ProgressBar seek;
    private View marks;
    private View dot;
    private static final int DOT = 18;

    /** The dot where the film is: shown while the line is what Left / Right move (not on the buttons, not live). */
    private void placeDot(long pos, long dur) {
        if (dot == null) return;
        boolean on = !ctlOpen && !item().live && dur > 0;
        dot.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        // kept whole inside the line's ends (at the start, half of it was cut off: the owner, 2026-12-05)
        if (on) dot.setTranslationX(Math.max(0f, Math.min(seek.getWidth() - Ui.dp(DOT),
                seek.getWidth() * Math.max(0f, Math.min(1f, (float) pos / dur)) - Ui.dp(DOT) / 2f)));
    }
    private TextView clock, line2, line3;
    /** The subtitles, drawn here with an outline (text), and pictures for those that are pictures (PGS). */
    private PlayerSubs.Outlined subs;
    private FrameLayout cueBox;
    final PlayerPanels panels = new PlayerPanels(this);
    /** Picture: 0 fit, 1 fill (cropped), 2 stretched. */
    private int aspect = -1;
    float speed = 1f;
    /** Subtitles from the add-ons (url, language, add-on), read once per title; the one chosen. */
    List<String[]> extSubs;
    String extChosen;
    /** The add-ons are being asked; subtitles turned off by the viewer. */
    boolean extLoading, subsOff;
    /** The add-on's subtitle chosen, read here: drawn by the clock so it can be moved earlier or later. */
    private List<PlayerSubs.Line> extLines;
    private PlayerSubs.Style subStyle;
    /** The series this episode is from, for Episodes; this episode's name. */
    List<Stremio.Video> series;
    private String episodeTitle = "";
    /** The next episode, when this is one and the series has another. */
    static Progress.Entry nextUp;
    static final int NEXT_EPISODE = Activity.RESULT_FIRST_USER + 1;
    /** The end seen once (by the player or by the ticker): not handled twice. */
    private boolean endedSeen;
    private int stuckAtEnd;

    /**
     * A film is over; an episode: the next one, by itself in 10 s or asked first, as set in Settings → Movies (owner,
     * 2026-12-01).
     */
    private void ended() {
        if (endedSeen || endCard != null) return;
        endedSeen = true;
        // its decoder let go here, at the end, the picture still on screen: let go later, as the player closed,
        // the TV's screen stopped showing anything new while Lumen still took the remote (the owner, 2026-12-24,
        // after episodes and films ended, on two onn TVs)
        try {
            if (player != null) player.stop();
        } catch (RuntimeException e) {
            Trouble.caught("end stop", e);
        }
        if (nextUp != null && Prefs.of(this).getInt(NEXT_MODE, 0) != 2) {
            remember();
            endCard(Prefs.of(this).getInt(NEXT_MODE, 0) == 1 || stillAsk(this));
        } else finish();
    }
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (replaced() || queue.isEmpty()) return;
            if (player != null && !item().live) {
                long pos = player.getCurrentPosition(), dur = player.getDuration();
                long at = seekPending >= 0 ? seekPending : pos;
                // the very end reached but the player never says "ended" (a file a little shorter than it says, held
                // there loading): the episode is over all the same (the owner, 2026-12-24: "by itself" did nothing)
                if (dur > 60_000 && pos >= dur - 1500 && endCard == null && !endedSeen && player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED) {
                    if (++stuckAtEnd >= 6) {
                        stuckAtEnd = 0;
                        ended();
                    }
                } else stuckAtEnd = 0;
                if (dur > 0) {
                    seek.setProgress((int) (at * 1000 / dur));
                    if (marks != null && skips.length > 0) marks.invalidate();
                    seek.setSecondaryProgress((int) (Math.min(dur, player.getBufferedPosition()) * 1000 / dur));
                    clock.setText(time(at) + " / " + time(dur));
                }
                // the next episode's sources asked for quietly, so it starts at once (the owner, 2026-12-25, as on the PC)
                if (nextUp != null && dur > 60_000 && dur - pos < NEXT_READY_MS && !nextUp.videoId.equals(readied)) readyNext();
                placeDot(at, dur);
                if (skips.length > 0 || skipShown != null) checkSkip(pos);
            } else if (player != null) paintLive();
            main.postDelayed(this, 500);
        }
    };
    /** Channel keys pressed quickly: only the last one is tuned, a moment after. */
    private final Runnable tune = () -> open(true);
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            check();
            main.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mine = starts;
        Tint.read(this);
        // home's tab is gone back to after this (the owner, 2026-12-07: Back always gave All apps)
        Prefs.device(this).edit().putLong(HomeActivity.PLAYER_AT, System.currentTimeMillis()).apply();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Ui.init(this);
        if (queue == null || queue.isEmpty()) {
            Trouble.note("PLAY", "a player opened with nothing to play");
            finish();
            return;
        }
        art = new Posters();
        at = startAt;
        // a film needs the memory the screens behind hold: they let it go now, and load it again later
        if (!item().live) Mem.free();
        // what was on, for the memory notes: 1.4 GB once after something, and nothing said after what (issue 5)
        dropOldGame();
        Mem.playing = addonGame != null ? "an add-on's event" : item().live ? "a channel" : "a film";
        main.postDelayed(() -> Mem.noteAll("a minute into " + Mem.playing), 60_000);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        status = Ui.text(this, 16, Ui.semibold, 0xE6FFFFFF);
        status.setGravity(Gravity.CENTER);
        status.setSingleLine(false);
        Ui.lift(status, 8);
        root.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(48), Ui.dp(40), Ui.dp(48), Ui.dp(30));
        bar.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xD9000000, 0x00000000}));
        logo = new ImageView(this);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(Ui.dp(96), Ui.dp(56));
        ll.rightMargin = Ui.dp(20);
        bar.addView(logo, ll);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        kicker = Ui.caps(this, 8f, 0xB3FFFFFF, 0.24f);
        col.addView(kicker);
        title = Ui.text(this, 22, Ui.semibold, 0xFFFFFFFF);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = Ui.dp(6);
        col.addView(title, tl);
        // a film's lines under its name, as Nuvio's: "S2 E1 • Seven Thirty-Seven", then the source
        line2 = Ui.text(this, 15, Ui.medium, 0xD9FFFFFF);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l2.topMargin = Ui.dp(4);
        col.addView(line2, l2);
        line3 = Ui.text(this, 13, Ui.medium, 0x99FFFFFF);
        line3.setSingleLine(true);
        line3.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams l3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l3.topMargin = Ui.dp(4);
        col.addView(line3, l3);
        bar.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        // a film's controls, as Nuvio's: the time line, then the buttons, the time at the right
        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        // the time at the right, over the line, as Vesper's ("00:07 / 2:52:35")
        clock = Ui.text(this, 13, Ui.medium, 0xE6FFFFFF);
        LinearLayout.LayoutParams ckl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ckl.gravity = Gravity.END;
        ckl.bottomMargin = Ui.dp(6);
        controls.addView(clock, ckl);
        seek = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        seek.setMax(1000);
        seek.setProgressDrawable(seekDrawable());
        // the line, and on it a big blue dot while Left / Right move through the film (owner, 2026-12-01)
        FrameLayout seekBox = new FrameLayout(this);
        seekBox.setClipChildren(false);
        seekBox.addView(seek, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(3), Gravity.CENTER_VERTICAL));
        // the intro's, recap's and credits' edges as breaks in the line, as Lumen on a PC shows them (owner, 2026-12-02)
        marks = new View(this) {
            final android.graphics.Paint gap = new android.graphics.Paint();

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                long d = player == null ? 0 : player.getDuration();
                if (d <= 0 || skips.length == 0 || item().live) return;
                gap.setColor(0xFF000000);
                float w = getWidth(), h = getHeight(), half = Ui.dp(2) / 2f;
                for (Segments.Part p : skips) {
                    for (long at : new long[]{p.from, p.to}) {
                        if (at <= 0 || at >= d) continue;
                        float x = w * at / d;
                        c.drawRect(x - half, 0, x + half, h, gap);
                    }
                }
            }
        };
        seekBox.addView(marks, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(3), Gravity.CENTER_VERTICAL));
        dot = new View(this);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(Tint.fill());
        dg.setStroke(Ui.dp(2), 0xFFFFFFFF);
        dot.setBackground(dg);
        dot.setElevation(Ui.dpf(3));
        // hidden till a film's line has its place (a live game showed it over Pause: owner, 2026-12-01)
        dot.setVisibility(View.INVISIBLE);
        seekBox.addView(dot, new FrameLayout.LayoutParams(Ui.dp(DOT), Ui.dp(DOT), Gravity.CENTER_VERTICAL | Gravity.START));
        controls.addView(seekBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(DOT)));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(buttons, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.dp(12);
        controls.addView(row, bl);
        LinearLayout full = new LinearLayout(this);
        full.setOrientation(LinearLayout.VERTICAL);
        full.setPadding(Ui.dp(28), Ui.dp(50), Ui.dp(28), Ui.dp(20));
        panelBg = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x99000000, 0x00000000});
        full.setBackground(panelBg);
        bar.setPadding(0, 0, 0, 0);
        bar.setBackground(null);
        full.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams ctl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctl.topMargin = Ui.dp(16);
        full.addView(controls, ctl);
        panel = full;
        // the subtitles, drawn here (Lumen has no player screen of Media3's own): text with an
        // outline, as the viewer styled it; picture subtitles (PGS, DVB) placed where they belong
        cueBox = new FrameLayout(this);
        root.addView(cueBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        subs = new PlayerSubs.Outlined(this);
        subs.setGravity(Gravity.CENTER);
        // each title starts with its subtitles in time: one film's delay isn't another's (owner, 2026-12-01)
        PlayerSubs.Style fresh = PlayerSubs.style(this);
        if (fresh.delay != 0) {
            fresh.delay = 0;
            PlayerSubs.save(this, fresh);
        }
        subStyle = PlayerSubs.style(this);
        PlayerSubs.apply(subStyle, subs);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sl.setMargins(Ui.dp(80), 0, Ui.dp(80), Ui.dp(56));
        root.addView(subs, sl);
        placeSubs();
        root.addView(full, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        // a film: its picture and Loading over everything till it plays
        if (watching != null && !queue.isEmpty() && !queue.get(Math.min(startAt, queue.size() - 1)).live) {
            coverBox = loadingCover(this, art, coverFor(watching));
            root.addView(coverBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        setContentView(root);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitPicture());
        try {
            makePlayer();
        } catch (RuntimeException | LinkageError e) {
            // a TV whose decoders refuse even to be asked: the stream goes to another app
            Trouble.caught("player", e);
            failed = true;
            status.setText(R.string.play_cant_here);
            return;
        }
        if (took) {
            // the game page's preview carries on here: same stream, no second connection
            tries = 0;
            showItem(item());
            openedAt = movedAt = SystemClock.uptimeMillis();
            lastPos = -1;
            if (player.getPlaybackState() == Player.STATE_READY) {
                started = true;
                status.setText("");
            }
        } else open(true);
        main.postDelayed(watch, 1000);
        main.post(ticker);
        extSubs = null;
        if (!item().live) findSubs();
        findNext();
        findSkips();
    }

    // ---- Skip intro / recap / outro (IntroDB), as Nuvio's ----------------------------------------------

    private Segments.Part[] skips = new Segments.Part[0];
    private Segments.Part skipShown;
    private TextView skipPill;
    private final java.util.Set<String> skipDone = new java.util.HashSet<>();

    // ---- a source far shorter than the title: a clip ("no stream"), not the film ----------------------

    /** How long the title runs (its details' runtime), 0 till known. */
    private long expectMs;
    private final java.util.Set<Integer> lenChecked = new java.util.HashSet<>();

    /** "120 min", "2h 10min", "45" → ms; 0 when it doesn't say. */
    static long runtimeMs(String r) {
        if (r == null) return 0;
        java.util.regex.Matcher h = java.util.regex.Pattern.compile("(\\d+)\\s*h").matcher(r), m = java.util.regex.Pattern.compile("(\\d+)\\s*m").matcher(r);
        long mins = 0;
        if (h.find()) mins += Long.parseLong(h.group(1)) * 60;
        if (m.find()) mins += Long.parseLong(m.group(1));
        if (mins == 0 && r.trim().matches("\\d+")) mins = Long.parseLong(r.trim());
        return mins * 60_000L;
    }

    /**
     * Ready, its length known: a film under 5 minutes, an episode under 90 seconds, or under 40% of what the title
     * runs, is a clip ("no stream", a trailer), not it. The next source plays instead, by itself (owner, 2026-12-01:
     * a 30-second "no stream" played while another source had the film). True when it moved on.
     */
    private boolean shortClip() {
        if (player == null || item().live || watching == null || !lenChecked.add(at)) return false;
        // an add-on's live event (not a film or a series): a live stream's length is its window, not a clip's
        // (the owner, 2026-12-05: every source skipped, down to the premium one)
        if (player.isCurrentMediaItemLive() || !watching.type.equals("movie") && !watching.type.equals("series") && !watching.type.equals("anime")) return false;
        long d = player.getDuration();
        if (d <= 0 || queue.size() < 2) return false;
        boolean film = !watching.type.equals("series");
        boolean clip = d < (film ? 5 * 60_000L : 90_000L) || expectMs > 0 && d < expectMs * 0.4;
        if (!clip) return false;
        int next = -1;
        for (int k = 1; k < queue.size() && next < 0; k++) {
            int i = (at + k) % queue.size();
            if (!lenChecked.contains(i)) next = i;
        }
        if (next < 0) return false;
        Trouble.note("PLAY", "source " + at + " too short (" + d / 1000 + " s), next");
        resumed = false;
        at = next;
        final int go = next;
        main.post(() -> {
            if (!isFinishing() && at == go) open(true);
        });
        return true;
    }

    /** This episode's (or film's) parts to skip, asked once it starts; not at all when Skip is set to off. */
    private void findSkips() {
        skips = new Segments.Part[0];
        skipDone.clear();
        hideSkip();
        final Progress.Entry w = watching;
        // how long the title runs, for a source that's only a clip
        if (w != null && !item().live && expectMs == 0 && !IptvVod.is(w.metaId)) {
            final android.content.Context app = getApplicationContext();
            new SafeThread(() -> {
                Stremio.Meta m = Stremio.meta(Stremio.installed(app), w.type, w.metaId);
                final long ms = m != null ? runtimeMs(m.runtime) : 0;
                String g = m != null ? m.genres.toLowerCase(Locale.ROOT) : "", country = m != null ? m.raw.optString("country", "").toLowerCase(Locale.ROOT) : "";
                final boolean anime = g.contains("anime") || g.contains("animation") && country.contains("japan");
                main.post(() -> {
                    if (watching != w) return;
                    expectMs = ms;
                    // anime found by its details: Japanese first, the dub after
                    if (anime && player != null && (audioWant.isEmpty() || !audioWant.get(0).equals("ja"))) {
                        audioWant.remove("ja");
                        audioWant.add(0, "ja");
                        audioAsked = "ja";
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguage("ja").build());
                    }
                });
            }, "runtime").start();
        }
        if (w == null || item().live || Prefs.of(this).getInt(Segments.MODE, 0) == 2) return;
        final String vid = w.videoId != null && !w.videoId.isEmpty() ? w.videoId : w.metaId;
        new SafeThread(() -> {
            final Segments.Part[] got = Segments.of(vid);
            main.post(() -> {
                if (!isFinishing() && watching == w) skips = got;
            });
        }, "skips").start();
    }

    /** Each tick: inside a part, its Skip button (or, set so, skipped by itself); outside, no button. */
    private void checkSkip(long pos) {
        Segments.Part in = null;
        for (Segments.Part p : skips) if (pos >= p.from && pos < p.to - 1500) in = p;
        // a copy that can't be moved in (no index of its own, or its server won't start part-way): no Skip it
        // couldn't do (the owner, 2026-12-14: Skip intro did nothing on Spider-Man)
        if (in == null || player == null || !player.isCurrentMediaItemSeekable()) {
            hideSkip();
            return;
        }
        if (Prefs.of(this).getInt(Segments.MODE, 0) == 1) {
            String key = in.kind + in.from;
            if (skipDone.add(key) && player != null) player.seekTo(in.to);
            return;
        }
        if (skipShown == in) return;
        skipShown = in;
        if (skipPill == null) {
            // blue, as a focused key: it's what OK presses while it shows (owner, 2026-12-02)
            skipPill = Ui.text(this, 13, Ui.bold, 0xFFFFFFFF);
            skipPill.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(16), Ui.dp(8));
            GradientDrawable g = new GradientDrawable();
            g.setColor(Tint.fill());
            g.setStroke(Ui.dp(2), 0xFFFFFFFF);
            g.setCornerRadius(Ui.dpf(20));
            skipPill.setBackground(g);
            skipPill.setElevation(Ui.dpf(4));
            // blue while OK presses it; grey while the controls have OK (Down took focus to them)
            root.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> paintSkip());
            FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
            l.setMargins(0, 0, Ui.dp(40), Ui.dp(120));
            root.addView(skipPill, l);
        }
        int words = in.kind.equals("intro") ? R.string.skip_intro : in.kind.equals("recap") ? R.string.skip_recap : R.string.skip_outro;
        skipPill.setText("OK   " + getString(words) + "  ⏭");
        skipPill.setVisibility(View.VISIBLE);
        skipPill.setAlpha(0f);
        skipPill.animate().alpha(controlsFocused() ? 0.75f : 1f).setDuration(200).withEndAction(this::paintSkip).start();
    }

    private void paintSkip() {
        if (skipPill == null || skipPill.getVisibility() != View.VISIBLE) return;
        // a panel open (Subtitles, Sources, Episodes): Skip waits under it, not on it (the owner, 2026-12-07)
        if (panels != null && panels.isOpen()) {
            skipPill.setAlpha(0f);
            return;
        }
        // ours: OK skips — with nothing else on screen, or Up taken to it from the time line
        boolean ours = !controlsFocused() && (skipUp || panel.getAlpha() <= 0.5f);
        GradientDrawable g = new GradientDrawable();
        g.setColor(ours ? Tint.fill() : 0x99141820);
        g.setCornerRadius(Ui.dpf(20));
        if (ours) g.setStroke(Ui.dp(2), 0xFFFFFFFF);
        skipPill.setBackground(g);
        skipPill.setAlpha(ours ? 1f : 0.75f);
    }

    private void hideSkip() {
        skipShown = null;
        skipUp = false;
        if (skipPill != null) skipPill.setVisibility(View.GONE);
    }

    private long unseekableSaid;
    /** Up taken from the time line to Skip: OK skips. */
    private boolean skipUp;

    /** OK while the Skip button shows: past that part. */
    private boolean skipNow() {
        if (skipShown == null || skipPill == null || skipPill.getVisibility() != View.VISIBLE || player == null || panels != null && panels.isOpen()) return false;
        player.seekTo(skipShown.to);
        hideSkip();
        return true;
    }

    /**
     * An Xtream live channel's ending, .ts or .m3u8: servers differ in which they serve (some have
     * HLS off for the account, others won't stream TS to every player). The one that last showing a
     * picture is kept; a channel that shows nothing tries the other.
     */
    static final String LIVE_EXT = "live_ext";
    private static final java.util.regex.Pattern XT_LIVE = java.util.regex.Pattern.compile("(/live/[^/]+/[^/]+/[^/?.]+)\\.(ts|m3u8)$");

    static String liveUrl(Context c, String url) {
        java.util.regex.Matcher m = XT_LIVE.matcher(url);
        if (!m.find()) return url;
        String ext = Prefs.of(c).getString(LIVE_EXT, "ts");
        return url.substring(0, m.start()) + m.group(1) + "." + ext;
    }

    /** The other ending next time (this one showed nothing); true when the address is an Xtream channel's. */
    static boolean otherExt(Context c, String url) {
        if (!XT_LIVE.matcher(url).find()) return false;
        String now = Prefs.of(c).getString(LIVE_EXT, "ts");
        Prefs.of(c).edit().putString(LIVE_EXT, now.equals("ts") ? "m3u8" : "ts").apply();
        Trouble.note("PLAY", "live channels: trying ." + (now.equals("ts") ? "m3u8" : "ts"));
        return true;
    }

    /** The names a live channel is asked under, in turn after a refusal. */
    static final String[] LIVE_AGENTS = {"libmpv", "VLC/3.0.20 LibVLC/3.0.20", "okhttp/4.12.0", "Dalvik/2.1.0 (Linux; U; Android 11)", "Lavf/60.16.100", PlayNet.UA};
    static final String AGENT_KEY = "live_agent";

    /** How many ways a live channel is tried before giving up: each name with each ending. */
    static final int LIVE_WAYS = 2 * 6;

    /**
     * The next way to ask for a live channel that showed nothing: the other ending (.ts / .m3u8),
     * and every second time the next player's name too, so each name meets each ending. Kept, so
     * the way that works is the one every channel starts with.
     */
    static void nextLiveWay(Context c, String url) {
        boolean xt = otherExt(c, url);
        if (!xt || Prefs.of(c).getString(LIVE_EXT, "ts").equals("ts")) liveAgent = (liveAgent + 1) % LIVE_AGENTS.length;
        Prefs.of(c).edit().putInt(AGENT_KEY, liveAgent).apply();
        Trouble.note("PLAY", "live channels: asking as " + LIVE_AGENTS[liveAgent].split("/")[0]);
    }

    /** The player's name the owner typed (Settings → Live TV), used for every channel when set. */
    static final String OWN_AGENT = "live_agent_own";

    static String liveAgent(Context c) {
        String own = Prefs.of(c).getString(OWN_AGENT, "").trim();
        if (!own.isEmpty()) return own;
        loadAgent(c);
        return LIVE_AGENTS[liveAgent % LIVE_AGENTS.length];
    }

    /** A way of asking (ending, name) has shown a picture on this server: failures now are the channel's own. */
    static boolean wayKnown(Context c) {
        return Prefs.of(c).getBoolean("live_way_ok", false);
    }

    static void wayWorked(Context c) {
        if (!wayKnown(c)) Prefs.of(c).edit().putBoolean("live_way_ok", true).apply();
    }

    /** Worth asking another way: no way has worked yet, and the server didn't say the channel is gone or broken. */
    static boolean wayWorth(Context c, PlaybackException e) {
        if (wayKnown(c)) return false;
        int code = Why.code(e);
        return !(code == 404 || code == 410 || code >= 500);
    }

    static void loadAgent(Context c) {
        if (agentLoaded) return;
        agentLoaded = true;
        liveAgent = Math.max(0, Prefs.of(c).getInt(AGENT_KEY, 0)) % LIVE_AGENTS.length;
    }

    private static volatile boolean agentLoaded;
    /** The one that worked last (kept for the next channel). */
    static volatile int liveAgent;

    /** Dolby / DTS sent to the TV as it is (passthrough), or decoded here to plain sound (the default). */
    static final String PASSTHROUGH = "audio_passthrough";

    /**
     * The player's renderers. Sound is decoded here and sent to the TV as plain PCM unless the owner
     * turns passthrough on: a stream whose sound kept switching made the TV switch its Dolby mode
     * every few seconds, a black screen each time (owner, 2026-11-28).
     */
    static DefaultRenderersFactory renderers(final Context c) {
        final boolean pass = Prefs.of(c).getBoolean(PASSTHROUGH, false);
        return new DefaultRenderersFactory(c) {
            @Override
            protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(Context ctx, boolean floatOut, boolean params) {
                if (pass) return super.buildAudioSink(ctx, floatOut, params);
                return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(ctx)
                        .setAudioCapabilities(androidx.media3.exoplayer.audio.AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES).build();
            }
        }.setEnableDecoderFallback(true);
    }

    /** The muted preview playing now (a game's page, Live TV's panel), for Volume up to unmute. */
    static volatile ExoPlayer preview;

    /** Volume up over a muted preview: its sound on. True when there was one. */
    /** A trailer in YouTube's own player (a card's): its sound on, run on the screen's thread. */
    static volatile Runnable previewSound;

    private static long soundNoted;

    static boolean unmutePreview() {
        ExoPlayer p = preview;
        Runnable web = previewSound;
        // whether Volume up reached Lumen at all, and what it found (the owner, 2026-12-25: trailers stayed silent)
        long now = android.os.SystemClock.uptimeMillis();
        if (now - soundNoted > 60_000) {
            soundNoted = now;
            Trouble.note("SOUND", "volume up: " + (p != null ? "a trailer playing here" : "") + (web != null ? (p != null ? " and " : "") + "YouTube's trailer" : "")
                    + (p == null && web == null ? "no trailer to unmute" : ""));
        }
        // YouTube's trailer too when a player's preview is still held (it went to that one alone)
        if (web != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(web);
        if (p == null) return web != null;
        try {
            p.setVolume(1f);
        } catch (RuntimeException e) {
            return false;
        }
        return true;
    }

    /** The game being watched (from its page): Down shows the other games on now. */
    static volatile Sports.Game game;
    /** A game picked from those: its page opens it full screen. */
    static volatile Sports.Game goGame;
    /** Opened straight from another game: if it won't play, back to that game's channels. */
    static volatile boolean exitOnFail;

    /** A player handed over by the game page, playing {@link #handOffUrl}; taken (or let go) by the next player screen. */
    static ExoPlayer handOff;
    private static final long LIVE_START_MS = 9_000;
    private int extFlips;
    static String handOffUrl;
    private boolean took;

    /** The full player's buffer, also a game's and a channel's preview's: full screen carries that very player
     *  on (one connection), and the preview's smaller one (20 s, 16 MB) made games stall more (owner, 2026-12-01). */
    static DefaultLoadControl loadControl(Context c) {
        // a quarter of what Lumen may hold, up to 160 MB: 48 MB was five seconds of a 4K Remux (80 Mbps) and ten of a
        // 1080p one, so it stopped, filled, played, stopped again every few seconds (the owner, 2026-12-20, Friends
        // Remux on the onn 4K); 16 MB at least on the smallest TVs, whose heap stays three quarters free
        long heap = Runtime.getRuntime().maxMemory() >> 20;
        int cap = (int) Math.min(160L << 20, Math.max(16L << 20, (heap << 20) / 4));
        return new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 50_000, Math.max(1_000, Prefs.of(c).getInt(BUFFER_MS, 1_500)), 3_000)
                .setTargetBufferBytes(cap)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build();
    }

    private void makePlayer() {
        DefaultRenderersFactory renderers = renderers(this);
        // a few seconds to start, up to a minute ahead: room for an IPTV server's slow moments
        // never more than about 48 MB held, whatever the minute holds: a 4K film's minute was hundreds
        // of MB, and Android closed Lumen for it (out of memory, 900 MB)
        DefaultLoadControl load = loadControl(this);
        // the game page's preview of this very channel: taken over, not opened again (a provider that
        // allows one connection turned the second away, while the preview's was still counted)
        ExoPlayer given = handOff;
        String givenUrl = handOffUrl;
        handOff = null;
        handOffUrl = null;
        took = given != null && givenUrl != null && givenUrl.equals(item().url);
        if (given != null && !took) {
            try {
                given.release();
            } catch (RuntimeException ignored) {
            }
        }
        player = took ? given : new ExoPlayer.Builder(this, renderers).setLoadControl(load).build();
        // a film opened part way (Continue watching): it starts at the picture's nearest key frame, so the
        // sound and the picture start together (owner, 2026-12-01: the sound ran on a still picture till it
        // caught up); exact again once it plays, for the 10-second steps
        if (!took && !item().live) player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC);
        if (took) {
            player.setVideoTextureView(null);
            player.setVolume(1f);
        }
        // the languages wanted (Settings → Player): the audio track in it, and subtitles on in it when asked
        if (!took) {
            try {
                String dev = Locale.getDefault().getLanguage(), al = Prefs.of(this).getString(AUDIO_LANG, ""), sl = Prefs.of(this).getString(SUB_LANG, "");
                // up to three, in order (as set on the phone): the first the film has plays
                String a2 = Prefs.of(this).getString(AUDIO_LANG + "2", ""), a3 = Prefs.of(this).getString(AUDIO_LANG + "3", "");
                audioWant.clear();
                for (String x : new String[]{al.isEmpty() ? dev : al, a2, a3}) if (!x.isEmpty() && !audioWant.contains(x)) audioWant.add(x);
                // anime: its own Japanese first, not a dub (owner, 2026-12-01)
                String mid = watching != null ? watching.metaId : "";
                if (mid.startsWith("kitsu:") || mid.startsWith("mal:") || mid.startsWith("anilist:") || mid.startsWith("anidb:")) {
                    audioWant.remove("ja");
                    audioWant.add(0, "ja");
                }
                androidx.media3.common.TrackSelectionParameters.Builder tb = player.getTrackSelectionParameters().buildUpon()
                        .setPreferredAudioLanguage(audioAsked = audioWant.get(0));
                String s2 = Prefs.of(this).getString(SUB_LANG + "2", "");
                String sWant = sl.isEmpty() ? dev : sl;
                // forced only: the sound already in the subtitles' language: no full subtitles, only forced ones (signs)
                boolean forcedOnly = Prefs.of(this).getBoolean(SUB_FORCED, false) && PlayerSubs.key(sWant).equals(PlayerSubs.key(audioAsked));
                if (Prefs.of(this).getBoolean(SUB_AUTO, false) && !forcedOnly) {
                    if (s2.isEmpty() || s2.equals(sWant)) tb.setPreferredTextLanguage(sWant);
                    else tb.setPreferredTextLanguages(sWant, s2);
                    tb.setSelectUndeterminedTextLanguage(true);
                }
                player.setTrackSelectionParameters(tb.build());
            } catch (RuntimeException ignored) {
            }
        }
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setVideoSurfaceView(surface);
        player.addListener(listener = new Player.Listener() {
            @Override
            public void onCues(final androidx.media3.common.text.CueGroup g) {
                // an add-on's file read here draws itself; the stream's own, later by the delay set
                if (extLines != null) return;
                int d = subStyle != null ? subStyle.delay : 0;
                if (d > 0) main.postDelayed(() -> {
                    if (extLines == null && !subsOff) showCues(g.cues);
                }, d);
                else showCues(g.cues);
            }

            @Override
            public void onPositionDiscontinuity(Player.PositionInfo was, Player.PositionInfo is, int why) {
                if (why == Player.DISCONTINUITY_REASON_SEEK) PlayLog.moved();
            }

            @Override
            public void onIsPlayingChanged(boolean on) {
                if (on) Lights.playing(PlayVideo.this, PlayVideo.this, filmLike());
            }

            @Override
            public void onPlayWhenReadyChanged(boolean on, int why) {
                // the lights up a little in a pause, once it's one: a jump stops it for a moment too
                main.removeCallbacks(litPause);
                if (!on) main.postDelayed(litPause, 1500);
            }

            @Override
            public void onPlaybackStateChanged(int s) {
                if (s == Player.STATE_BUFFERING) {
                    if (player.getPlayWhenReady()) PlayLog.loading();
                    status.setText(R.string.play_loading);
                } else if (s == Player.STATE_READY) {
                    if (shortClip()) return;
                    PlayLog.playing();
                    // after the jump back to where it was left (the first ready makes it): exact again
                    if (started && !item().live && player.getSeekParameters() != androidx.media3.exoplayer.SeekParameters.DEFAULT)
                        player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.DEFAULT);
                    // Continue watching: back where it was left, once
                    if (!started && watching != null && watching.pos > Progress.MIN_MS && !resumed) {
                        resumed = true;
                        player.seekTo(Math.max(0, watching.pos - Prefs.of(PlayVideo.this).getInt(PlayerSettings.REWIND, 0) * 1000L));
                    } else if (!started && sentPos > 0 && !resumed && !item().live) {
                        resumed = true;
                        long p = sentPos;
                        sentPos = 0;
                        player.seekTo(p);
                    }
                    // a film's first time playing: its buttons up with Play in focus, so an arrow
                    // moves between them and doesn't jump the film (owner, 2026-11-29)
                    if (!started && !item().live && !ctlOpen && buttons != null && buttons.getChildCount() > 0) {
                        showBar(false);
                        openControls();
                    }
                    started = true;
                    if (item().live) hideCover();
                    else main.postDelayed(PlayVideo.this::hideCover, 1500);
                    if (item().live) wayWorked(PlayVideo.this);
                    status.setText("");
                    main.removeCallbacks(hideBar);
                    main.postDelayed(hideBar, barMs());
                } else if (s == Player.STATE_ENDED) {
                    // a channel that "ends" dropped: back on it
                    if (item().live) retry("ended");
                    else ended();
                }
            }

            @Override
            public void onPlayerError(PlaybackException e) {
                // the episode's over and the card asks: a late error from its source closes nothing,
                // only the owner's answer does (Friends closed by itself under "Keep watching?": owner, 2026-12-02)
                if (endCard != null) return;
                // a live window the player fell behind: straight back to the live edge, not a failure
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    return;
                }
                Trouble.note("PLAY", "stream error " + e.getErrorCodeName() + (Why.code(e) > 0 ? " http " + Why.code(e) : ""));
                // the reason in plain words, kept for the screen (Vesper's: too many connections, refused…)
                lastWhy = Why.words(PlayVideo.this, e);
                if (!item().live && !sources) hideCover();
                refusedCode = Why.code(e);
                // the TV can't decode or read this one (an 8K / RAW version, a format it lacks): asking
                // again won't help; the next of the game's options instead, as CH+ would
                if (item().live && !started && e.errorCode >= 3000 && e.errorCode < 5000 && options && queue.size() > 1 && skipped < queue.size() - 1) {
                    skipped++;
                    lastWhy = getString(R.string.play_cant_decode);
                    step(1);
                    return;
                }
                // a playlist whose address doesn't say so, read as one plain file: asked again as what it is (the
                // owner's report, 2026-12-26: every game of an add-on "never opened")
                if (!started && e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED && hlsNext(item())) {
                    open(false);
                    return;
                }
                // never started: the next way to ask (the other ending, another player's name)
                if (item().live && !started && extFlips < LIVE_WAYS - 1 && wayWorth(PlayVideo.this, e)) {
                    extFlips++;
                    nextLiveWay(PlayVideo.this, item().url);
                    // after a pause: tries in a burst look like a flood
                    main.postDelayed(() -> {
                        if (!isFinishing()) open(false);
                    }, 3_000);
                    return;
                }
                retry(e.getErrorCodeName());
            }

            @Override
            public void onTracksChanged(androidx.media3.common.Tracks t) {
                subTrackBack();
                audioFirstWanted(t);
                // the film's own tracks known now: an add-on's subtitles were waiting on them
                if (extSubs != null) autoSub();
            }

            @Override
            public void onRenderedFirstFrame() {
                // the picture's here: the film's cover goes (not on its sound alone)
                hideCover();
                // the very source it plays from, for Resume next time (its add-on and name, never its link)
                try {
                    Item it = item();
                    if (watching != null && it != null && !it.live && watching.videoId != null && !watching.videoId.isEmpty())
                    {
                        Prefs.of(PlayVideo.this).edit().putString("last_file:" + watching.videoId, it.addon + "\n" + it.desc)
                                .putString("last_rel:" + watching.videoId, it.name + "\n" + it.rel).apply();
                        // an episode: its release kept for the series, so the next episode plays from the same pack
                        if (watching.type.equals("series") && !it.pack.isEmpty())
                            Prefs.of(PlayVideo.this).edit().putString("pack:" + watching.metaId, it.addon + "\n" + it.pack).apply();
                        String g = it.rel;
                        if (watching.type.equals("series") && !g.isEmpty())
                            Prefs.of(PlayVideo.this).edit().putString("rel:" + watching.metaId, it.addon + "\n" + g).apply();
                    }
                } catch (RuntimeException ignored) {
                }
            }

            @Override
            public void onVideoSizeChanged(VideoSize size) {
                videoW = Math.round(size.width * (size.pixelWidthHeightRatio > 0 ? size.pixelWidthHeightRatio : 1f));
                videoH = size.height;
                fitPicture();
            }
        });
    }

    /** The picture as large as fits, its shape kept, centred. */
    private void fitPicture() {
        if (videoW <= 0 || videoH <= 0 || root.getWidth() == 0) return;
        float sw = root.getWidth(), sh = root.getHeight();
        float s = aspect == 1 ? Math.max(sw / videoW, sh / videoH) : Math.min(sw / videoW, sh / videoH);
        int w = aspect == 2 ? (int) sw : Math.round(videoW * s), h = aspect == 2 ? (int) sh : Math.round(videoH * s);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (lp.width == w && lp.height == h) return;
        lp.width = w;
        lp.height = h;
        lp.gravity = Gravity.CENTER;
        surface.setLayoutParams(lp);
    }

    private Item item() {
        Item sw = swapped.get(at);
        return sw != null ? sw : queue.get(at);
    }

    // ---- a channel's other resolutions (Bein Sport 01 FHD, HD, 4K…), chosen inside the player ------

    /** By each copy's address (as played): the channel's copies, best first, each {label, channel}. */
    static final Map<String, List<Object[]>> versions = new java.util.concurrent.ConcurrentHashMap<>();
    /** A copy chosen in place of the list's own, by its place in the list. */
    private final Map<Integer, Item> swapped = new java.util.HashMap<>();
    /** A game's channel left with Back: its page previews it again (owner, 2026-11-29). */
    static volatile String backToPreview;
    /** Set by a game's page as it opens one of its add-on events: the event's name, so Back hands it to the preview. */
    static volatile String addonGame;
    /** That event's id, to know it from a film opened later: its page left with nothing played, the mark stayed. */
    static volatile String addonGameId = "";
    /** A film or an episode sent from another device: its copies come as a list, as a game's ways to watch do. */
    static volatile boolean sentFilm;
    /** Back from this one skips its game's page (Settings → Sports): its player isn't handed to the page's preview. */
    static volatile boolean straightBack;
    /** The game it came from and every add-on's event for it, as its page found them: Sources offers the others. */
    static volatile Sports.Game addonFor;
    static volatile List<AddonEvents.Found> addonEvents;
    /** The full screen's player given back to the game page (Back from a game's channel), and what it plays. */
    static volatile ExoPlayer handBack;
    /** This screen's listener on its player, taken off when the player is handed back. */
    private Player.Listener listener;
    static volatile String handBackUrl;

    /** Offers {@code chans} (labelled) as one channel's resolutions, wherever one of them plays. */
    static void offerVersions(List<M3u.Playlist> lists, List<String> labels, List<M3u.Channel> chans) {
        if (chans.size() < 2) return;
        List<Object[]> l = new ArrayList<>();
        for (int i = 0; i < chans.size(); i++) l.add(new Object[]{labels.get(i), chans.get(i)});
        for (M3u.Channel ch : chans) versions.put(M3u.resolve(lists, ch.url), l);
    }

    private void chooseVersion(final List<Object[]> vs) {
        List<String[]> rows = new ArrayList<>();
        int chosen = 0;
        List<M3u.Playlist> lists = M3u.lists(this);
        for (int i = 0; i < vs.size(); i++) {
            M3u.Channel ch = (M3u.Channel) vs.get(i)[1];
            rows.add(new String[]{(String) vs.get(i)[0], Countries.shown(this, ch.name)});
            if (M3u.resolve(lists, ch.url).equals(item().url)) chosen = i;
        }
        final int was = chosen;
        panels.pick("res", getString(R.string.live_resolution), rows, chosen, i -> {
            if (i == was) return;
            M3u.Channel ch = (M3u.Channel) vs.get(i)[1];
            swapped.put(at, PlayHub.channelItems(this, java.util.Collections.singletonList(ch)).get(0));
            if (player != null) player.stop();
            if (shift != null) {
                shift.stop();
                shift = null;
            }
            // one connection at a time: the old one let go before the new one's asked
            main.postDelayed(() -> {
                if (!isFinishing()) open(true);
            }, M3u.maxConnections(this) == 1 ? 1_500 : 100);
        });
    }

    /** The current item opened from the start ({@code fresh}: a new item, its tries counted from none). */
    private void open(boolean fresh) {
        // the episode over and the next one asked about: a try still waiting its turn opens nothing under the question
        if (endCard != null) return;
        Item it = item();
        if (fresh) {
            tries = 0;
            extFlips = 0;
            showItem(it);
        }
        failed = false;
        started = false;
        PlayLog.asked(this, addonGame != null ? "event" : it.live ? "channel" : "film", it.live ? "" : it.addon, it.url);
        status.setText(R.string.play_loading);
        Lights.playing(this, this, filmLike());
        Lights.near(this, this);
        try {
            // Continue watching: opened where it was left, not from the start and moved there once
            // playing (the sound ran on a frozen picture till the jump caught up: owner, 2026-11-29)
            if (!it.live && !resumed && watching != null && watching.pos > Progress.MIN_MS) {
                resumed = true;
                // a few seconds back on resume, as set in the player's settings
                player.setMediaSource(source(this, it), Math.max(0, watching.pos - Prefs.of(this).getInt(PlayerSettings.REWIND, 0) * 1000L));
            } else player.setMediaSource(it.live && shiftOn(it) ? shiftSource(it) : source(this, it));
            player.prepare();
            player.setPlayWhenReady(true);
        } catch (RuntimeException e) {
            Trouble.caught("player open", e);
            giveUp();
            return;
        }
        openedAt = movedAt = SystemClock.uptimeMillis();
        lastPos = -1;
    }

    // ---- live: stop, back, ahead, live again (as Vesper's) -------------------------------------

    /** Settings → Live TV → Playback: a live channel kept on the TV as it plays, so it can stop and go back. */
    static final String SHIFT = "live_shift";
    /** The channel as kept on the TV; the offset the player reads from now; Left / Right pressed, not yet done. */
    private LiveShift shift;
    private long shiftFrom, pendingShift;
    private TextView livePill;

    private boolean shiftOn(Item it) {
        if (!Prefs.of(this).getBoolean(SHIFT, true)) return false;
        // an HLS address (one of the ways tried) keeps its own window; a plain stream is kept here
        return !liveUrl(this, it.url).toLowerCase(Locale.ROOT).contains("m3u8");
    }

    private androidx.media3.exoplayer.source.MediaSource shiftSource(Item it) {
        if (shift != null) shift.stop();
        java.util.Map<String, String> h = new java.util.HashMap<>(it.headers);
        // the channel's own name for its player, when its list gives one
        if (agentOf(h) == null) h.put("User-Agent", liveAgent(this));
        shift = new LiveShift(this, liveUrl(this, it.url), h);
        return shiftAt(0);
    }

    private androidx.media3.exoplayer.source.MediaSource shiftAt(long o) {
        shiftFrom = o;
        return new androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(shift.from(o))
                .createMediaSource(new MediaItem.Builder().setUri(Uri.parse("lumen-shift://live")).build());
    }

    /** How far behind live the picture is, in ms (0 with nothing kept). */
    private long lagMs() {
        if (shift == null || player == null) return 0;
        long anchor = shift.timeOf(shiftFrom);
        return Math.max(0, SystemClock.elapsedRealtime() - anchor - player.getCurrentPosition());
    }

    /** Left / Right: back or ahead, 5 s a press; a few presses in a row go as one. */
    private void shiftBy(long ms) {
        if (shift == null) {
            // a preview's player carried on here: from now on kept on the TV, so it can go back
            if (!Prefs.of(this).getBoolean(SHIFT, true) || failed) return;
            Toast.makeText(this, R.string.live_shift_starting, Toast.LENGTH_SHORT).show();
            player.stop();
            main.postDelayed(() -> {
                if (!isFinishing()) open(false);
            }, M3u.maxConnections(this) == 1 ? 2_500 : 300);
            return;
        }
        pendingShift += ms;
        main.removeCallbacks(applyShift);
        main.postDelayed(applyShift, 450);
        showBar(true);
        paintLive();
    }

    private final Runnable applyShift = () -> {
        if (shift == null || player == null) return;
        long now = SystemClock.elapsedRealtime();
        long target = shift.timeOf(shiftFrom) + player.getCurrentPosition() + pendingShift;
        pendingShift = 0;
        if (target >= now - 3_000) goLive();
        else reopenAt(shift.offsetAt(target));
    };

    /** Live again: the newest the TV has. */
    private void goLive() {
        if (shift == null) {
            open(false);
            return;
        }
        reopenAt(shift.liveOffset());
    }

    private void reopenAt(long o) {
        try {
            player.setMediaSource(shiftAt(o));
            player.prepare();
            player.setPlayWhenReady(true);
        } catch (RuntimeException e) {
            Trouble.caught("live shift", e);
        }
        openedAt = movedAt = SystemClock.uptimeMillis();
        lastPos = -1;
        paintPlay();
    }

    private void togglePause() {
        if (player == null) return;
        player.setPlayWhenReady(!player.getPlayWhenReady());
        paintPlay();
        showBar(true);
        paintLive();
    }

    /** A live channel's buttons: Pause, back 5 s, ahead 5 s, and LIVE (red when live, grey and pressable when behind). */
    private void buildLiveButtons() {
        buttons.removeAllViews();
        button(R.drawable.mi_pause, this::togglePause);
        playIcon = (ImageView) buttons.getChildAt(0);
        paintPlay();
        // Restart: the channel opened again, as it is now (owner, 2026-11-29: no 5 s back or ahead)
        button(R.drawable.mi_refresh, () -> {
            pendingShift = 0;
            open(false);
        });
        // a game's channels in more than one language: the one wanted, straight to its first channel
        final List<String> langs = new ArrayList<>();
        // a game's few ways to watch (a whole country's list would build every channel to ask)
        if (queue.size() <= 150) for (Item q : queue) {
            String l = q.lang;
            if (!l.isEmpty() && !langs.contains(l)) langs.add(l);
        }
        if (langs.size() > 1) button(R.drawable.mi_language, () -> chooseLanguage(langs));
        // the channel in other resolutions: beside Language, to go sharper or lighter
        final List<Object[]> vs = versions.get(item().url);
        if (vs != null && vs.size() > 1) button(R.drawable.mi_hd, () -> chooseVersion(vs));
        if (PlayerSettings.barKeys(this).contains("light") && Lights.any(this)) button(R.drawable.mi_lightbulb, this::lightKey);
        button(R.drawable.mi_flag, this::didntWork);
        // small, plain white over the picture: no coloured circle, no band behind them (owner, 2026-11-29)
        for (int i = 0; i < buttons.getChildCount(); i++) {
            final ImageView b = (ImageView) buttons.getChildAt(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.width = lp.height = Ui.dp(30);
            lp.rightMargin = Ui.dp(4);
            int pad = Ui.dp(6);
            b.setPadding(pad, pad, pad, pad);
            b.setLayoutParams(lp);
            b.setBackground(null);
            b.setColorFilter(0xFFFFFFFF);
            b.setElevation(Ui.dpf(2));
            b.setOnFocusChangeListener((v, has) -> b.setBackground(has ? circle(0x59FFFFFF, 0) : null));
        }
        livePill = Ui.text(this, 11, Ui.bold, 0xFFFFFFFF);
        livePill.setGravity(Gravity.CENTER);
        livePill.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5));
        livePill.setFocusable(ctlOpen);
        livePill.setClickable(true);
        livePill.setOnClickListener(v -> {
            pendingShift = 0;
            goLive();
        });
        livePill.setOnFocusChangeListener((v, has) -> paintLive());
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.leftMargin = Ui.dp(6);
        buttons.addView(livePill, l);
        paintLive();
    }

    /** Language: the game's channels in the one chosen, the first of them tuned. */
    private void chooseLanguage(final List<String> langs) {
        List<String[]> rows = new ArrayList<>();
        String now = item().lang;
        int chosen = Math.max(0, langs.indexOf(now));
        for (String l : langs) {
            int n = 0;
            for (Item q : queue) if (l.equals(q.lang)) n++;
            rows.add(new String[]{PlayerSubs.name(this, l), getString(R.string.live_n_channels, n)});
        }
        panels.pick("lang", getString(R.string.live_language), rows, chosen, i -> {
            String want = langs.get(i);
            Prefs.of(this).edit().putString(GamePage.FEED_LANG, want).apply();
            // the first of that language in the list (its best, as the game page ranks them)
            for (int j = 0; j < queue.size(); j++) {
                if (want.equals(queue.get(j).lang)) {
                    if (j != at) step(j - at);
                    return;
                }
            }
        });
    }

    private void paintLive() {
        if (livePill == null || !item().live) return;
        long lag = lagMs() - pendingShift;
        boolean live = shift == null || lag < 6_000 && pendingShift == 0;
        boolean has = livePill.hasFocus();
        livePill.setText(live ? "●  " + getString(R.string.live_now_pill) : getString(R.string.live_now_pill));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dpf(20));
        g.setColor(has ? 0xFFFFFFFF : live ? 0xFFE53935 : 0x40FFFFFF);
        livePill.setBackground(g);
        livePill.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
        // how far behind, beside the buttons
        clock.setText(live ? "" : "−" + time(Math.max(0, lag)));
    }

    /** The player's name {@code headers} ask for, however it's written ("user-agent" too), or null. */
    static String agentOf(Map<String, String> headers) {
        for (Map.Entry<String, String> h : headers.entrySet()) if ("user-agent".equalsIgnoreCase(h.getKey())) return h.getValue();
        return null;
    }

    /** Addresses found to be HLS playlists though nothing in them says so; this run only. */
    private static final java.util.Set<String> HLS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** {@code it} couldn't be read as a file: as a playlist from now on. False when it already was, or its address says what it is. */
    static boolean hlsNext(Item it) {
        String low = it.url.toLowerCase(Locale.ROOT);
        if (!low.startsWith("http") || low.contains("m3u8") || low.contains("/hls/") || low.contains(".mpd")) return false;
        return HLS.add(it.url);
    }

    /** What ExoPlayer reads {@code it} from: its headers, and its kind when the address tells. Also the game page's preview. */
    static androidx.media3.exoplayer.source.MediaSource source(Context c, Item it) {
        return source(c, it, null);
    }

    static androidx.media3.exoplayer.source.MediaSource source(Context c, Item it, List<MediaItem.SubtitleConfiguration> subs) {
        // a live channel goes out as a player, not a browser: many IPTV servers turn a browser's name
        // away (403) while letting a player in, as the owner's did (Vesper plays as libmpv)
        String own = agentOf(it.headers);
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                // a source's own name, when it has one (a YouTube trailer's, which is slowed under any other; an
                // add-on's, whose server refuses, 403, any player but the one it names)
                .setUserAgent(own != null ? own : it.live ? liveAgent(c) : PlayNet.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000);
        if (!it.headers.isEmpty()) http.setDefaultRequestProperties(it.headers);
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(new DefaultDataSource.Factory(c, !it.live && Pieces.needed(it.url) ? Pieces.of(http) : http));
        String url = it.live ? liveUrl(c, it.url) : it.url;
        MediaItem.Builder mi = new MediaItem.Builder().setUri(Uri.parse(url));
        String path = Uri.parse(url).getPath();
        String low = (path != null ? path : url).toLowerCase(Locale.ROOT);
        // addresses without a telling ending: say what they are when the address does
        if (low.endsWith(".m3u8") || low.contains("/hls/") || url.toLowerCase(Locale.ROOT).contains("m3u8") || HLS.contains(it.url)) mi.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (low.endsWith(".mpd")) mi.setMimeType(MimeTypes.APPLICATION_MPD);
        if (subs != null) mi.setSubtitleConfigurations(subs);
        return sources.createMediaSource(mi.build());
    }

    /** Opened again after a wait that grows with each try, as Vesper does; past the tries, given up. */
    private void retry(String why) {
        if (failed) return;
        // a film's sources: one retry each, then the next source
        int max = item().live ? LIVE_TRIES : sources ? 1 : FILM_TRIES;
        // turned away (refused, connections all in use): asking again and again only looks like a
        // flood to the server, which may then shut out every player like this one for a while
        if (item().live && (refusedCode == 403 || refusedCode == 456 || refusedCode == 458 || refusedCode == 429)) max = Math.min(max, 2);
        if (tries >= max) {
            giveUp();
            return;
        }
        tries++;
        status.setText(lastWhy != null ? lastWhy + "\n" + getString(R.string.play_reconnecting, tries, max) : getString(R.string.play_reconnecting, tries, max));
        showBar(false);
        main.removeCallbacks(tune);
        main.postDelayed(() -> {
            if (!isFinishing()) open(false);
        }, Math.min(10, 3 * tries) * 1000L);
    }

    /** Options skipped by themselves for the TV not playing them. */
    private int skipped;

    /** The server's code at the last failure (0: none). */
    private int refusedCode;

    private void giveUp() {
        PlayLog.gaveUp(this);
        if (sources && !started) {
            if (at + 1 < queue.size() && triedSources < sourcesTried(this)) {
                triedSources++;
                at++;
                open(true);
                status.setText(getString(R.string.play_next_source, triedSources, Math.min(queue.size(), sourcesTried(this))));
                return;
            }
            // none of them: the list, to choose from
            setResult(NONE_PLAYED);
            finish();
            return;
        }
        failed = true;
        if (player != null) player.stop();
        status.setText(lastWhy != null ? lastWhy : getString(R.string.play_cant_here));
        showBar(false);
        if (exitOnFail) {
            // picked from another game and it won't play: its channels, to choose another
            exitOnFail = false;
            root.postDelayed(this::finish, 1_500);
        }
    }

    /** Why the stream last failed, in plain words, or null. */
    private String lastWhy;

    /** Once a second: a picture that stopped moving while it should play is a stall; a good run resets the tries. */
    private long sentAt = SystemClock.uptimeMillis();

    private void check() {
        if (player == null || failed) return;
        long now = SystemClock.uptimeMillis();
        if (now - savedAt > 10_000) {
            savedAt = now;
            remember();
        }
        // a film or an episode: where it is goes to the account every 5 minutes, so another TV's Continue
        // watching has it while it's still on here (owner, 2026-12-01); never during a channel or a game
        if (!item().live && started && player.getPlayWhenReady() && now - sentAt > 5 * 60_000L && LumenSync.signedIn(this)) {
            sentAt = now;
            final android.content.Context app = getApplicationContext();
            Thread t = new SafeThread(() -> LumenSync.sync(app), "sync-play");
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
        boolean wants = player.getPlayWhenReady();
        long pos = player.getCurrentPosition();
        // over, or the end card waiting for an answer: nothing is meant to move, so no stall (the owner,
        // 2026-12-23: the episode started again under "Keep watching?")
        if (!wants || player.getPlaybackState() == Player.STATE_IDLE || player.getPlaybackState() == Player.STATE_ENDED || endCard != null) {
            movedAt = now;
            return;
        }
        if (pos != lastPos) {
            lastPos = pos;
            movedAt = now;
        }
        // a source still not showing anything after its time: as if it failed
        if (item().live && !started && extFlips < LIVE_WAYS - 1 && !wayKnown(this) && now - openedAt > LIVE_START_MS) {
            extFlips++;
            nextLiveWay(this, item().url);
            openedAt = now;
            open(false);
            return;
        }
        if (sources && !started && now - openedAt > START_MS) {
            openedAt = now;
            tries = 1;
            retry("no start");
            return;
        }
        if (now - movedAt > STALL_MS) {
            movedAt = now;
            Trouble.note("PLAY", "the picture stalled");
            retry("stall");
        } else if (tries > 0 && now - openedAt > STABLE_MS && now - movedAt < 2000) {
            tries = 0;
        }
    }

    private void showItem(Item it) {
        // a film or episode fills the screen from the start (owner, 2026-11-28); a channel shows whole
        if (aspect < 0) {
            // a film as it was made, all of it on the screen, black bars if its shape asks (owner,
            // 2026-11-29: not zoomed to fill); the Aspect button still changes it
            aspect = it.live ? 0 : Math.max(0, Math.min(2, Prefs.of(this).getInt(PlayerSettings.ASPECT, 0)));
            fitPicture();
        }
        PlayerSettings.clock(this);
        kicker.setText(it.live ? (queue.size() > 1 ? (at + 1) + "  ·  " : "") + it.kicker : "");
        kicker.setVisibility(it.live ? View.VISIBLE : View.GONE);
        title.setText(it.live || watching == null ? it.title : watching.name);
        title.setTextSize(it.live ? 22 : 26);
        title.setTypeface(it.live ? Ui.semibold : Ui.bold);
        line2.setVisibility(it.live ? View.GONE : View.VISIBLE);
        line3.setVisibility(it.live ? View.GONE : View.VISIBLE);
        if (!it.live) {
            line2.setText(episodeLine());
            line2.setVisibility(line2.getText().length() > 0 ? View.VISIBLE : View.GONE);
            String nm = it.name.isEmpty() ? it.kicker : it.name.replace('\n', ' ');
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(nm);
            if (!it.addon.isEmpty()) {
                b.append("   ");
                int from = b.length();
                b.append(it.addon);
                b.setSpan(new android.text.style.StyleSpan(Typeface.ITALIC), from, b.length(), 0);
            }
            line3.setText(b);
        }
        logo.setVisibility(it.logo.isEmpty() ? View.GONE : View.VISIBLE);
        art.into(logo, it.logo, Ui.dp(96));
        controls.setVisibility(View.VISIBLE);
        seek.setVisibility(it.live ? View.GONE : View.VISIBLE);
        if (it.live) buildLiveButtons();
        else buildButtons();
        showBar(true);
    }

    private ImageView playIcon;

    private void paintPlay() {
        if (playIcon == null || player == null) return;
        playIcon.setImageResource(player.getPlayWhenReady() ? R.drawable.mi_pause : R.drawable.mi_play_arrow);
    }

    private void showBar(boolean thenHide) {
        paintPlay();
        main.removeCallbacks(hideBar);
        panel.animate().cancel();
        panel.setAlpha(1f);
        paintSkip();
        if (thenHide && player != null && player.getPlaybackState() == Player.STATE_READY) main.postDelayed(hideBar, barMs());
    }

    private void step(int by) {
        if (queue.size() < 2) return;
        at = (at + by + queue.size()) % queue.size();
        Item it = item();
        kicker.setText((at + 1) + "  ·  " + it.kicker);
        title.setText(it.title);
        logo.setVisibility(it.logo.isEmpty() ? View.GONE : View.VISIBLE);
        art.into(logo, it.logo, Ui.dp(96));
        showBar(false);
        if (player != null) player.stop();
        main.removeCallbacks(tune);
        main.postDelayed(tune, 450);
    }

    private void openElsewhere() {
        try {
            startActivity(external(item()));
            finish();
        } catch (ActivityNotFoundException e) {
            status.setText(getString(R.string.play_no_player));
        }
    }

    // ---- a film's controls -----------------------------------------------------------------------

    /** The controls open: only then can they take focus (else Android hands it to the first, and Back never left). */


    private boolean controlsFocused() {
        return ctlOpen;
    }

    private void openControls() {
        ctlOpen = true;
        // a live channel: only the buttons while they're up (owner, 2026-11-29)
        if (item().live) {
            bar.setVisibility(View.GONE);
            panel.setBackground(null);
        }
        for (int i = 0; i < buttons.getChildCount(); i++) buttons.getChildAt(i).setFocusable(true);
        if (buttons.getChildCount() > 0) buttons.getChildAt(0).requestFocus();
    }

    /** "…"'s choices put away, "…" back, as the bar goes. */
    private void closeMore() {
        for (int i = buttons.getChildCount() - 1; i >= 0; i--) {
            View v = buttons.getChildAt(i);
            if ("more-open".equals(v.getTag())) buttons.removeViewAt(i);
            else if (v.getVisibility() == View.GONE) v.setVisibility(View.VISIBLE);
        }
    }

    private void hideControls() {
        closeMore();
        ctlOpen = false;
        bar.setVisibility(View.VISIBLE);
        if (panelBg != null) panel.setBackground(panelBg);
        for (int i = 0; i < buttons.getChildCount(); i++) buttons.getChildAt(i).setFocusable(false);
        main.removeCallbacks(hideBar);
        main.postDelayed(hideBar, 600);
    }

    static String time(long ms) {
        long s = ms / 1000, h = s / 3600, m = s / 60 % 60, x = s % 60;
        return h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, x) : String.format(Locale.ROOT, "%02d:%02d", m, x);
    }

    private static android.graphics.drawable.Drawable seekDrawable() {
        GradientDrawable track = new GradientDrawable();
        track.setColor(0x40FFFFFF);
        track.setCornerRadius(Ui.dpf(2));
        GradientDrawable buf = new GradientDrawable();
        buf.setColor(0x66FFFFFF);
        buf.setCornerRadius(Ui.dpf(2));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(Tint.main);
        fill.setCornerRadius(Ui.dpf(2));
        android.graphics.drawable.LayerDrawable l = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{track,
                new android.graphics.drawable.ClipDrawable(buf, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL),
                new android.graphics.drawable.ClipDrawable(fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        l.setId(0, android.R.id.background);
        l.setId(1, android.R.id.secondaryProgress);
        l.setId(2, android.R.id.progress);
        return l;
    }

    private void buildButtons() {
        buttons.removeAllViews();
        // as Nuvio's row: play (blue), next episode, picture, speed, subtitles, audio, sources, episodes, info
        button(R.drawable.mi_pause, () -> {
            playOrPause();
            paintPlay();
        });
        playIcon = (ImageView) buttons.getChildAt(0);
        paintPlay();
        // which keys the bar has, chosen in the player's settings → Edit buttons (the owner, 2026-12-23: as the other
        // app lets you add and take away keys); the settings key always, so they can always be changed back
        java.util.Set<String> on = PlayerSettings.barKeys(this);
        // the episode before, for a wrong press (owner, 2026-12-01); the next one asks for 5 s first, Back keeps this one
        if (on.contains("prev") && prevVideo != null && watching != null && watching.type.equals("series")) {
            final Stremio.Video pv = prevVideo;
            button(R.drawable.mi_skip_previous, () -> playEpisode(pv));
        }
        if (on.contains("next") && nextUp != null) button(R.drawable.mi_skip_next, this::nextPop);
        if (on.contains("back10") && !item().live) button(R.drawable.mi_replay_10, () -> skipBy(-Prefs.of(this).getInt(PlayerSettings.SKIP_BACK, 10)));
        if (on.contains("fwd10") && !item().live) button(R.drawable.mi_forward_10, () -> skipBy(Prefs.of(this).getInt(PlayerSettings.SKIP_FWD, 10)));
        // as Lumen on a PC (owner, 2026-12-03): subtitles, audio, sources, the episodes, then "…" with size, speed, download and details
        if (on.contains("subs")) button(R.drawable.mi_closed_caption, panels::subtitles);
        if (on.contains("audio")) button(R.drawable.mi_audiotrack, panels::audio);
        if (on.contains("sources") && queue.size() > 1) button(R.drawable.mi_cloud_queue, panels::sources);
        if (on.contains("episodes") && series != null && !series.isEmpty()) button(R.drawable.mi_filter_none, panels::episodes);
        // a game from an add-on: Multi right on the bar, with this one in (the owner, 2026-12-07)
        if (on.contains("multi") && gameLike()) button(R.drawable.mi_dashboard, () -> toMulti(at));
        // a game: Restart, the same source opened again when it sticks on Loading (the owner, 2026-12-21; not films)
        if (on.contains("restart") && gameLike()) button(R.drawable.mi_refresh, () -> open(true));
        if (on.contains("speed")) button(R.drawable.mi_speed, panels::speed);
        if (on.contains("size")) button(R.drawable.mi_aspect_ratio, this::nextAspect);
        if (on.contains("info")) button(R.drawable.mi_info_outline, panels::info);
        if (on.contains("light") && Lights.any(this)) button(R.drawable.mi_lightbulb, this::lightKey);
        if (on.contains("report")) button(R.drawable.mi_flag, this::didntWork);
        // the player's own settings, as the other app keeps them in its player (the owner, 2026-12-23)
        button(R.drawable.mi_settings, () -> PlayerSettings.open(this));
        if (on.contains("more") && (Downloads.ON_THIS_DEVICE || !on.containsAll(java.util.Arrays.asList("size", "speed", "report", "info")))) button(R.drawable.mi_more_horiz, this::moreMenu);
    }

    private boolean lighting;

    /** The room's light, up or down from the bar (the owner, 2027-01-01). */
    private void lightKey() {
        if (lighting) return;
        if (!Lights.key(this)) {
            Toast.makeText(this, R.string.lt_pick, Toast.LENGTH_LONG).show();
            return;
        }
        lighting = true;
        // said at once when it isn't instant: a press that did nothing for long looked broken (the owner, 2027-01-01)
        final Runnable trying = () -> Toast.makeText(this, R.string.lt_key_trying, Toast.LENGTH_SHORT).show();
        main.postDelayed(trying, 700);
        final android.content.Context app = getApplicationContext();
        new SafeThread(() -> {
            int r = -1;
            try {
                r = Lights.byHand(app);
            } catch (RuntimeException e) {
                Trouble.caught("light key", e);
            }
            final int now = r;
            main.post(() -> {
                lighting = false;
                main.removeCallbacks(trying);
                if (!isFinishing()) Toast.makeText(this, now == -2 ? R.string.lt_key_gone : now == -3 ? R.string.lt_key_refused : now < 0 ? R.string.lt_lost : now == 1 ? R.string.lt_key_up : R.string.lt_key_down, now < 0 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
            });
        }, "light key").start();
    }

    /** The bar made again, after its keys were chosen. */
    void barChanged() {
        if (buttons != null) buildButtons();
    }

    /** [s] seconds on (or back, below 0), from a key on the bar. */
    private void skipBy(int s) {
        if (player == null || !player.isCurrentMediaItemSeekable()) return;
        moveBy(s * 1000L);
    }

    /** Where the keys have taken it, gone to once they rest; -1 when none. */
    private long seekPending = -1;
    /** Paused by the keys moving it ("Pause while moving"): it plays on once there. */
    private boolean seekPaused;
    private long seekWentAt = -60_000;

    /**
     * Play or pause, asked by OK. Just moved forward or back, OK says "here": it goes there at once and plays on; it was
     * taken for a pause, the picture stopped and the lights came up (the owner, 2026-12-28).
     */
    private void playOrPause() {
        boolean moving = seekPending >= 0 || seekPaused;
        if (moving) {
            main.removeCallbacks(seekGo);
            seekPaused = true;
            seekGo.run();
        } else if (player.getPlayWhenReady() && player.getPlaybackState() == Player.STATE_BUFFERING && SystemClock.uptimeMillis() - seekWentAt < 8000) {
            // there already, still loading: it plays by itself
        } else player.setPlayWhenReady(!player.getPlayWhenReady());
    }

    private final Runnable seekGo = () -> {
        long to = seekPending;
        seekPending = -1;
        if (to >= 0 && player != null) {
            player.seekTo(to);
            seekWentAt = SystemClock.uptimeMillis();
        }
        if (seekPaused && player != null) player.setPlayWhenReady(true);
        seekPaused = false;
    };

    /**
     * Forward or back by {@code ms} from where the keys have taken it, the film going there once they rest
     * (the owner, 2026-12-24: each press loaded again, the picture stuck on Loading while the subtitles jumped
     * along). The place gone to.
     */
    private long moveBy(long ms) {
        long d = player.getDuration();
        long from = seekPending >= 0 ? seekPending : player.getCurrentPosition();
        long to = Math.max(0, d > 0 ? Math.min(d, from + ms) : from + ms);
        seekPending = to;
        // as set: the picture stops while the keys move it (the owner, 2026-12-24), else it plays on
        if (!seekPaused && player.getPlayWhenReady() && Prefs.of(this).getBoolean(PlayerSettings.SEEK_PAUSE, false)) {
            player.setPlayWhenReady(false);
            seekPaused = true;
        }
        main.removeCallbacks(seekGo);
        main.postDelayed(seekGo, 600);
        return to;
    }

    /** The picture's next size, from a key on the bar. */
    private void nextAspect() {
        aspect = (aspect + 1) % 3;
        fitPicture();
        if (Prefs.of(this).getBoolean(PlayerSettings.KEEP_ASPECT, true)) Prefs.of(this).edit().putInt(PlayerSettings.ASPECT, aspect).apply();
        Toast.makeText(this, getString(aspect == 0 ? R.string.pc_fit : aspect == 1 ? R.string.pc_fill : R.string.pc_stretch), Toast.LENGTH_SHORT).show();
    }

    /** "…": the picture's size, the speed, this source kept on the TV, and the title's details. */
    /** A film or an episode, for the room's lights. */
    private boolean filmLike() {
        return !item().live && (sentFilm || !gameLike());
    }

    /**
     * A game's mark left from an event opened before and never played: this title isn't that event. Its lights stayed up,
     * the next episode's went down (the owner, 2026-12-29).
     */
    private static void dropOldGame() {
        Progress.Entry w = watching;
        if (addonGame == null || w == null || addonGameId.isEmpty()) return;
        if (w.metaId.equals(addonGameId) || w.videoId.startsWith(addonGameId)) return;
        Trouble.note("PLAY", "a game's mark was left from before: dropped");
        addonGame = null;
        straightBack = false;
    }

    /** A game or something live from an add-on (not a film or a series): Multi is offered. */
    boolean gameLike() {
        if (options) return true;
        Item it = item();
        if (it.addon.isEmpty() || it.url.startsWith("file:")) return false;
        // opened from a game's page, whatever kind its add-on calls it
        if (addonGame != null) return true;
        return watching == null || !(watching.type.equals("movie") || watching.type.equals("series") || watching.type.equals("anime"));
    }

    /** Source {@code k} into Multi, its other sources with it; this player closes. */
    void toMulti(int k) {
        if (k < 0 || k >= queue.size()) return;
        Progress.Entry w = watching;
        MultiActivity.start(this, queue.get(k), new ArrayList<>(queue), w == null ? "" : w.type, w == null ? "" : w.videoId);
        finish();
    }

    private void moreMenu() {
        // what has its own key on the bar isn't here too (the owner, 2027-01-01: two flags)
        final java.util.Set<String> bar = PlayerSettings.barKeys(this);
        final boolean canKeep = Downloads.ON_THIS_DEVICE && watching != null && !item().url.startsWith("file:");
        List<String> names = new ArrayList<>();
        final List<Runnable> does = new ArrayList<>();
        // icons, not words (the owner, 2026-12-05), each with its name for the screen reader
        final List<Integer> icons = new ArrayList<>();
        if (!bar.contains("size")) {
            names.add(getString(R.string.ps_size));
            icons.add(R.drawable.mi_aspect_ratio);
            does.add(() -> {
                aspect = (aspect + 1) % 3;
                fitPicture();
                // kept for the next film when the player's settings say so
                if (Prefs.of(this).getBoolean(PlayerSettings.KEEP_ASPECT, true)) Prefs.of(this).edit().putInt(PlayerSettings.ASPECT, aspect).apply();
                Toast.makeText(this, getString(aspect == 0 ? R.string.pc_fit : aspect == 1 ? R.string.pc_fill : R.string.pc_stretch), Toast.LENGTH_SHORT).show();
            });
        }
        if (!bar.contains("speed")) {
            names.add(getString(R.string.pc_speed));
            icons.add(R.drawable.mi_speed);
            does.add(panels::speed);
        }
        if (canKeep) {
            names.add(getString(R.string.dl_button));
            icons.add(R.drawable.mi_download);
            does.add(() -> {
                try {
                    Downloads.start(this, watching, item());
                    Toast.makeText(this, getString(R.string.dl_started, Downloads.size(Downloads.free(this))), Toast.LENGTH_LONG).show();
                } catch (RuntimeException e) {
                    Trouble.caught("download", e);
                    Toast.makeText(this, R.string.dl_refused, Toast.LENGTH_SHORT).show();
                }
            });
        }
        if (!bar.contains("report")) {
            names.add(getString(R.string.didnt_work));
            icons.add(R.drawable.mi_flag);
            does.add(this::didntWork);
        }
        if (!bar.contains("info")) {
            names.add(getString(R.string.ps_info));
            icons.add(R.drawable.mi_info_outline);
            does.add(panels::info);
        }
        if (names.isEmpty()) return;
        // in the bar, where "…" was, as on the phone (the owner, 2026-12-03): its choices side by side, then an X
        // that puts "…" back; no window over the picture
        final View more = buttons.getChildAt(buttons.getChildCount() - 1);
        if (more == null || "more-open".equals(more.getTag())) return;
        more.setVisibility(View.GONE);
        final LinearLayout row = new LinearLayout(this);
        row.setTag("more-open");
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        final Runnable close = () -> {
            buttons.removeView(row);
            more.setVisibility(View.VISIBLE);
            more.requestFocus();
        };
        for (int i = 0; i < names.size(); i++) {
            final Runnable go = does.get(i);
            final ImageView c = new ImageView(this);
            c.setImageResource(icons.get(i));
            c.setContentDescription(names.get(i));
            c.setPadding(Ui.dp(5), Ui.dp(5), Ui.dp(5), Ui.dp(5));
            c.setColorFilter(0xD9FFFFFF);
            c.setFocusable(true);
            c.setClickable(true);
            c.setOnFocusChangeListener((v, has) -> {
                c.setBackground(has ? circle(Tint.fill(), 0) : null);
                c.setColorFilter(has ? 0xFFFFFFFF : 0xD9FFFFFF);
            });
            c.setOnClickListener(v -> {
                showBar(true);
                close.run();
                go.run();
            });
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(Ui.dp(30), Ui.dp(30));
            l.rightMargin = Ui.dp(6);
            row.addView(c, l);
        }
        ImageView x = new ImageView(this);
        x.setImageResource(R.drawable.mi_close);
        x.setPadding(Ui.dp(5), Ui.dp(5), Ui.dp(5), Ui.dp(5));
        x.setColorFilter(0xD9FFFFFF);
        x.setFocusable(true);
        x.setClickable(true);
        x.setOnFocusChangeListener((v, has) -> {
            x.setBackground(has ? circle(Tint.fill(), 0) : null);
            x.setColorFilter(has ? 0xFFFFFFFF : 0xD9FFFFFF);
        });
        x.setOnClickListener(v -> {
            showBar(true);
            close.run();
        });
        row.addView(x, new LinearLayout.LayoutParams(Ui.dp(26), Ui.dp(26)));
        buttons.addView(row);
        if (row.getChildCount() > 0) row.getChildAt(0).requestFocus();
    }

    private static GradientDrawable chip(boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(on ? Tint.fill() : 0x33FFFFFF);
        g.setCornerRadius(Ui.dpf(13));
        return g;
    }

    /** A plain white icon, as Nuvio's; Play sits in a blue circle. In focus: a blue circle (play: a white edge too). */
    private void button(int icon, Runnable click) {
        final boolean play = buttons.getChildCount() == 0;
        final ImageView t = new ImageView(this);
        t.setImageResource(icon);
        t.setScaleType(ImageView.ScaleType.FIT_CENTER);
        // smaller, as the owner asked (2026-11-29): 36 / 30 dp, not 46 / 40
        int pad = play ? Ui.dp(6) : Ui.dp(5);
        t.setPadding(pad, pad, pad, pad);
        t.setColorFilter(play ? 0xFFFFFFFF : 0xD9FFFFFF);
        // Play / Pause blue only in focus, as the others (owner, 2026-12-01: blue at rest looked chosen)
        t.setBackground(null);
        t.setFocusable(ctlOpen);
        t.setClickable(true);
        t.setOnClickListener(v -> {
            showBar(true);
            click.run();
        });
        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? circle(Tint.fill(), 0) : null);
            t.setColorFilter(has || play ? 0xFFFFFFFF : 0xD9FFFFFF);
        });
        int size = play ? Ui.dp(30) : Ui.dp(26);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(size, size);
        l.rightMargin = Ui.dp(play ? 8 : 4);
        buttons.addView(t, l);
    }

    private static GradientDrawable circle(int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        if (stroke != 0) g.setStroke(Ui.dp(2), stroke);
        return g;
    }

    // ---- what the panels ask of the player -------------------------------------------------------

    Item current() {
        return item();
    }

    /** The sound languages wanted, in order (the phone sets up to three). */
    private final java.util.List<String> audioWant = new java.util.ArrayList<>();
    private String audioAsked = "";

    /** The tracks known: the first wanted language the film has is the one asked for (one at a time is all
     * this player takes), so the second choice plays when the first isn't there. */
    private void audioFirstWanted(androidx.media3.common.Tracks t) {
        if (audioWant.size() < 2 || player == null) return;
        java.util.Set<String> has = new java.util.HashSet<>();
        boolean unknown = false;
        for (androidx.media3.common.Tracks.Group g : t.getGroups()) {
            if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < g.length; i++) {
                String l = g.getTrackFormat(i).language;
                if (l != null && !l.equalsIgnoreCase("und")) has.add(l.toLowerCase(Locale.ROOT).split("-")[0]);
                else unknown = true;
            }
        }
        boolean first = true;
        for (String w : audioWant) {
            String base = w.toLowerCase(Locale.ROOT).split("-")[0];
            if (!has.contains(base)) {
                // the first choice not named, but a track that doesn't say its language: likely it; the second
                // choice isn't taken over it (owner, 2026-12-01: English then Spanish wanted, Spanish played)
                if (first && unknown) return;
                first = false;
                continue;
            }
            if (!w.equals(audioAsked)) {
                audioAsked = w;
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setPreferredAudioLanguage(w).build());
            }
            return;
        }
    }

    /** "S2 E1 • Seven Thirty-Seven" for an episode; "" for a film. */
    String episodeLine() {
        if (watching == null || watching.what == null || watching.what.isEmpty()) return "";
        return episodeTitle.isEmpty() ? watching.what : watching.what + "  •  " + episodeTitle;
    }

    /** A panel opened: the row of buttons out of reach (the panel keeps the focus), the bar kept. */
    void sheetOpened() {
        ctlOpen = false;
        for (int i = 0; i < buttons.getChildCount(); i++) buttons.getChildAt(i).setFocusable(false);
        showBar(false);
    }

    /** A panel closed: back on the button that opened it. */
    void sheetClosed(View from) {
        ctlOpen = true;
        for (int i = 0; i < buttons.getChildCount(); i++) buttons.getChildAt(i).setFocusable(true);
        if (from != null && from.getParent() == buttons) from.requestFocus();
        else if (buttons.getChildCount() > 0) buttons.getChildAt(0).requestFocus();
        showBar(true);
    }

    void setSpeed(float s) {
        speed = s;
        player.setPlaybackSpeed(s);
    }

    /** Sources → Reload: the source opened again where it was. */
    void reload() {
        long pos = player.getCurrentPosition();
        open(true);
        if (pos > 0) player.seekTo(pos);
    }

    void switchSource(int w) {
        if (w == at) return;
        long pos = player.getCurrentPosition();
        at = w;
        open(true);
        if (pos > 0) player.seekTo(pos);
    }

    /** Episodes: another episode, its sources found as Watch finds them (as the next episode is). */
    void playEpisode(Stremio.Video v) {
        if (watching == null) return;
        Progress.Entry e = new Progress.Entry();
        e.type = watching.type;
        e.metaId = watching.metaId;
        e.videoId = v.id;
        e.name = watching.name;
        e.what = "S" + v.season + " E" + v.episode;
        e.poster = watching.poster;
        nextUp = e;
        remember();
        hand(e);
        setResult(NEXT_EPISODE);
        leaveLoading(e);
    }

    /**
     * Another episode: the loading screen at once, with its number, and no page between (the owner, 2026-12-23:
     * ⏮ showed the series' page with Play and Resume a moment before it loaded).
     */
    /** Closing for another episode, not for good. */
    private boolean toAnother;

    private void leaveLoading(Progress.Entry e) {
        toAnother = e != null;
        if (e != null) {
            coverWhat = e.what == null ? "" : e.what;
            try {
                root.addView(loadingCover(this, art, coverFor(e)), new FrameLayout.LayoutParams(-1, -1));
            } catch (RuntimeException x) {
                Trouble.caught("next cover", x);
            }
        }
        finish();
        overridePendingTransition(0, 0);
    }

    // ---- the subtitle a film was left with, kept for it (Continue watching, owner 2026-11-29) ----

    private static final String FILM_SUB = "film_sub:";
    /** The saved choice is put back once a film opens: the stream's own (once its tracks are known), an add-on's (once they've come). */
    private boolean subTrackBack, subExtBack;

    private String savedSub() {
        if (watching == null || watching.metaId == null || item().live) return null;
        return Prefs.of(this).getString(FILM_SUB + watching.metaId, null);
    }

    private void saveSub(String v) {
        if (watching == null || watching.metaId == null || item().live) return;
        Prefs.of(this).edit().putString(FILM_SUB + watching.metaId, v).apply();
    }

    /** The stream's tracks known: its own subtitle chosen before put back ("off", or by its language and name). */
    private void subTrackBack() {
        if (subTrackBack || player == null) return;
        String v = savedSub();
        if (v == null) {
            subTrackBack = true;
            return;
        }
        if (v.equals("off")) {
            subTrackBack = true;
            subsOff();
            return;
        }
        if (!v.startsWith("track\t")) {
            subTrackBack = true;
            return;
        }
        String[] p = v.split("\t", -1);
        String lang = p.length > 1 ? p[1] : "", label = p.length > 2 ? p[2] : "", fid = p.length > 3 ? p[3] : "";
        androidx.media3.common.Tracks.Group alike = null;
        int alikeAt = -1;
        boolean anyText = false;
        for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_TEXT) continue;
            anyText = true;
            for (int i = 0; i < g.length; i++) {
                androidx.media3.common.Format f = g.getTrackFormat(i);
                String fl = f.language == null ? "" : f.language, fn = f.label == null ? "" : f.label, fi = f.id == null ? "" : f.id;
                if (fl.equals(lang) && fn.equals(label) && fi.equals(fid)) {
                    subTrackBack = true;
                    useTrack(g, i);
                    return;
                }
                if (alike == null && fl.equals(lang) && fn.equals(label)) {
                    alike = g;
                    alikeAt = i;
                }
            }
        }
        if (!anyText) return;
        subTrackBack = true;
        if (alike != null) useTrack(alike, alikeAt);
    }

    /** The add-ons' subtitles come: the one chosen before put back (the same file, else the same language). True when it was. */
    private boolean subExtBack() {
        if (subExtBack || extSubs == null) return false;
        subExtBack = true;
        String v = savedSub();
        if (v == null || !v.startsWith("ext\t")) return false;
        String[] p = v.split("\t", -1);
        String url = p.length > 1 ? p[1] : "", lang = p.length > 2 ? p[2] : "";
        for (String[] x : extSubs) if (x[0].equals(url)) {
            useExt(x);
            return true;
        }
        // the same file isn't there (a new link each time): the same one of its language, else its first
        int nth = 0;
        try {
            nth = p.length > 3 ? Integer.parseInt(p[3]) : 0;
        } catch (NumberFormatException ignored) {
        }
        String[] first = null;
        int seen = 0;
        for (String[] x : extSubs) {
            if (lang.isEmpty() || !PlayerSubs.key(x[1]).equals(PlayerSubs.key(lang))) continue;
            if (first == null) first = x;
            if (seen++ == nth) {
                useExt(x);
                return true;
            }
        }
        if (first != null) {
            useExt(first);
            return true;
        }
        return false;
    }

    /** Subtitles off. */
    void subsOff() {
        saveSub("off");
        subsOff = true;
        extChosen = null;
        extLines = null;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
        showCues(null);
    }

    /** One of the stream's own subtitles. */
    void useTrack(androidx.media3.common.Tracks.Group g, int k) {
        try {
            androidx.media3.common.Format f = g.getTrackFormat(k);
            saveSub("track\t" + (f.language == null ? "" : f.language) + "\t" + (f.label == null ? "" : f.label) + "\t" + (f.id == null ? "" : f.id));
        } catch (RuntimeException ignored) {
        }
        subsOff = false;
        extChosen = null;
        extLines = null;
        showCues(null);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(g.getMediaTrackGroup(), k)).build());
    }

    /** An add-on's subtitle: read here (SRT, VTT) and drawn by the clock; any other kind, given to the player. */
    void useExt(final String[] x) {
        // which of its language it was (the 2nd Spanish, say): an episode's or a new link's are found by it
        int nth = 0;
        String lk = PlayerSubs.key(x.length > 1 ? x[1] : "");
        if (extSubs != null) for (String[] y : extSubs) {
            if (y[0].equals(x[0])) break;
            if (PlayerSubs.key(y[1]).equals(lk)) nth++;
        }
        saveSub("ext\t" + x[0] + "\t" + (x.length > 1 && x[1] != null ? x[1] : "") + "\t" + nth);
        subsOff = false;
        extChosen = x[0];
        extLines = null;
        showCues(null);
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build());
        new SafeThread(() -> {
            List<PlayerSubs.Line> got = null;
            try {
                got = PlayerSubs.load(x[0]);
            } catch (IOException | RuntimeException e) {
                Trouble.note("PLAY", "subtitle not read: " + e.getClass().getSimpleName());
            }
            final List<PlayerSubs.Line> lines = got;
            main.post(() -> {
                if (isFinishing() || !x[0].equals(extChosen)) return;
                if (lines != null) {
                    extLines = lines;
                    main.removeCallbacks(subClock);
                    main.post(subClock);
                } else useSubtitle(x);
            });
        }, "sub").start();
    }

    /** An add-on's subtitle, read here: the line for now (less the delay), ten times a second. */
    private final Runnable subClock = new Runnable() {
        @Override
        public void run() {
            if (extLines == null || player == null) return;
            long t = player.getCurrentPosition() - (subStyle != null ? subStyle.delay : 0);
            String text = plainSub(PlayerSubs.at(extLines, t)).toString();
            if (!text.contentEquals(subs.getText())) subs.setText(text);
            main.postDelayed(this, 100);
        }
    };

    /** The Style column changed something: drawn so at once. */
    void styleChanged() {
        subStyle = PlayerSubs.style(this);
        PlayerSubs.apply(subStyle, subs);
        placeSubs();
        if (sample != null) {
            PlayerSubs.apply(subStyle, sample);
            placeSample();
        }
    }

    /**
     * A line to see the subtitles' look by, while it's being changed and the film has none on screen; it sits in a
     * strip of the picture clear of the panel.
     */
    private PlayerSubs.Outlined sample;
    private FrameLayout sampleBox;
    private final Runnable sampleTurn = new Runnable() {
        @Override
        public void run() {
            if (sample == null) return;
            // the film's own words are the better sample: this one gives way to them
            sample.setVisibility(subs.getText().length() > 0 ? View.INVISIBLE : View.VISIBLE);
            main.postDelayed(this, 200);
        }
    };

    /** The sample shown: {@code left} and {@code right} are what the panel takes at each side. */
    void sampleSubs(int left, int right) {
        endSample();
        sampleBox = new FrameLayout(this);
        sample = new PlayerSubs.Outlined(this);
        sample.setGravity(Gravity.CENTER);
        sample.setText(R.string.sub_sample);
        sampleBox.addView(sample, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        l.leftMargin = left;
        l.rightMargin = right;
        root.addView(sampleBox, l);
        PlayerSubs.apply(subStyle, sample);
        placeSample();
        sampleTurn.run();
    }

    private void placeSample() {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) sampleBox.getLayoutParams();
        l.bottomMargin = ((FrameLayout.LayoutParams) subs.getLayoutParams()).bottomMargin;
        sampleBox.setLayoutParams(l);
    }

    void endSample() {
        main.removeCallbacks(sampleTurn);
        if (sampleBox != null) root.removeView(sampleBox);
        sampleBox = null;
        sample = null;
    }

    /** The subtitles' height on the picture: at the bottom, or so many percent up it. */
    private void placeSubs() {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) subs.getLayoutParams();
        int h = getResources().getDisplayMetrics().heightPixels;
        // below 0: lower than the default, down to near the screen's edge
        int want = Math.max(Ui.dp(10), Ui.dp(56) + (subStyle != null ? subStyle.pos : 0) * h / 100);
        if (l.bottomMargin != want) {
            l.bottomMargin = want;
            subs.setLayoutParams(l);
        }
    }

    /** The stream's own subtitles for now: text in {@link #subs}, pictures placed over the picture. */
    private void showCues(List<androidx.media3.common.text.Cue> cues) {
        StringBuilder b = new StringBuilder();
        cueBox.removeAllViews();
        if (cues != null) {
            for (androidx.media3.common.text.Cue cue : cues) {
                if (cue.bitmap != null) picture(cue);
                else if (cue.text != null) b.append(b.length() > 0 ? "\n" : "").append(cue.text.toString());
            }
        }
        subs.setText(plainSub(b));
    }

    /** A picture subtitle where its stream puts it, over the picture as it's shown (whole or filled). */
    private void picture(androidx.media3.common.text.Cue cue) {
        FrameLayout.LayoutParams sp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        float rw = sp.width > 0 ? sp.width : root.getWidth(), rh = sp.height > 0 ? sp.height : root.getHeight();
        float left = (root.getWidth() - rw) / 2f, top = (root.getHeight() - rh) / 2f;
        float u = androidx.media3.common.text.Cue.DIMEN_UNSET;
        float w = cue.size != u ? cue.size * rw : cue.bitmap.getWidth() * rw / Math.max(1, videoW);
        float h = cue.bitmapHeight != u ? cue.bitmapHeight * rh : w * cue.bitmap.getHeight() / Math.max(1, cue.bitmap.getWidth());
        float x = left + (cue.position != u ? cue.position : 0.5f) * rw, y = top + (cue.line != u && cue.lineType == androidx.media3.common.text.Cue.LINE_TYPE_FRACTION ? cue.line : 0.92f) * rh;
        int pa = cue.position != u ? cue.positionAnchor : androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE;
        int la = cue.line != u ? cue.lineAnchor : androidx.media3.common.text.Cue.ANCHOR_TYPE_END;
        if (pa == androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE) x -= w / 2;
        else if (pa == androidx.media3.common.text.Cue.ANCHOR_TYPE_END) x -= w;
        if (la == androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE) y -= h / 2;
        else if (la == androidx.media3.common.text.Cue.ANCHOR_TYPE_END) y -= h;
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setImageBitmap(cue.bitmap);
        iv.setAlpha(subStyle != null ? Math.max(0.1f, subStyle.alpha / 100f) : 1f);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(w), Math.round(h));
        lp.leftMargin = Math.round(x);
        lp.topMargin = Math.round(y);
        cueBox.addView(iv, lp);
    }

    /** The add-ons' subtitles for this title, asked once as it starts (none for a channel). */
    private void findSubs() {
        if (extSubs != null || extLoading || watching == null) return;
        extLoading = true;
        final String type = watching.type, id = watching.videoId;
        new SafeThread(() -> {
            List<String[]> got = new ArrayList<>();
            // what the source carries itself first, as Nuvio shows them (the owner, 2026-12-14: none in Lumen)
            for (Item it : queue) got.addAll(it.subs);
            // a title known by another name (tmdb:…): its IMDb one too, the one subtitle add-ons answer to
            String imdbId = id;
            if (!id.startsWith("tt") && id.startsWith("tmdb:")) {
                try {
                    String[] parts = id.split(":");
                    // "tmdb:123[:s:e]" or Lumen's own "tmdb:movie:123[:s:e]"
                    int at = parts.length > 2 && (parts[1].equals("movie") || parts[1].equals("tv")) ? 2 : 1;
                    String tt = Tmdb.imdb(this, "tmdb:" + (type.equals("series") ? "tv" : "movie") + ":" + parts[at]);
                    if (tt != null && tt.startsWith("tt")) imdbId = parts.length >= at + 3 ? tt + ":" + parts[at + 1] + ":" + parts[at + 2] : tt;
                } catch (IOException | RuntimeException ignored) {
                }
            }
            java.util.Set<String> seenUrl = new java.util.HashSet<>();
            for (String[] x : got) seenUrl.add(x[0]);
            List<Stremio.Addon> givers = new ArrayList<>();
            for (Stremio.Addon a : Stremio.installed(this)) if (a.serves("subtitles", type, imdbId) || a.serves("subtitles", type, id)) givers.add(a);
            // none of the person's add-ons gives subtitles: OpenSubtitles' own free one, built in, so the IPTV's films
            // have them too (the owner, 2026-12-23: the phone had them, the TV none); Settings → Movies can turn it off
            if (givers.isEmpty() && Prefs.of(this).getBoolean(BUILTIN_SUBS, true)) {
                try {
                    givers.add(Stremio.openSubs());
                } catch (IOException | RuntimeException ignored) {
                }
            }
            for (Stremio.Addon a : givers) {
                for (String ask : imdbId.equals(id) ? new String[]{id} : new String[]{id, imdbId}) {
                    if (!a.serves("subtitles", type, ask)) continue;
                    try {
                        for (String[] x : Stremio.subtitles(a, type, ask)) if (seenUrl.add(x[0])) got.add(x);
                    } catch (IOException | RuntimeException ignored) {
                    }
                    break;
                }
            }
            final List<String[]> all = got;
            main.post(() -> {
                extLoading = false;
                if (isFinishing()) return;
                extSubs = all;
                if (!subExtBack()) autoSub();
                panels.subsArrived();
            });
        }, "subs").start();
    }

    /** Subtitles on by themselves (Settings → Player): the stream has none in the language, an add-on's is taken. */
    private void autoSub() {
        if (!Prefs.of(this).getBoolean(SUB_AUTO, false) || subsOff || extChosen != null || extSubs == null || player == null) return;
        // this title has its own choice (the 2nd Spanish, say): that one, not the language's first
        if (savedSub() != null) return;
        String want = PlayerSubs.key(Prefs.of(this).getString(SUB_LANG, ""));
        if (want.isEmpty()) want = PlayerSubs.key(Locale.getDefault().getLanguage());
        // forced only, and the sound is in this language: an add-on's full subtitles aren't wanted
        if (Prefs.of(this).getBoolean(SUB_FORCED, false) && want.equals(PlayerSubs.key(audioAsked == null ? "" : audioAsked))) return;
        // the film's own tracks not known yet: wait for them (the add-ons' often answer first, and theirs won over
        // the film's own, built-in ones, always the good ones: the owner, 2026-12-07)
        if (player.getCurrentTracks().getGroups().isEmpty()) return;
        for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int i = 0; i < g.length; i++) if (g.isTrackSelected(i)) return;
        }
        String want2 = PlayerSubs.key(Prefs.of(this).getString(SUB_LANG + "2", ""));
        // the film's own in the language, not picked by itself (its tag says another way): that one, before any add-on's
        for (String w : new String[]{want, want2}) {
            if (w.isEmpty()) continue;
            for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
                if (g.getType() != C.TRACK_TYPE_TEXT) continue;
                for (int i = 0; i < g.length; i++) {
                    androidx.media3.common.Format f = g.getTrackFormat(i);
                    String k = PlayerSubs.key(f.language == null ? "" : f.language);
                    String label = f.label == null ? "" : f.label.toLowerCase(Locale.ROOT);
                    boolean named = k.isEmpty() && !label.isEmpty() && PlayerSubs.key(label).equals(w);
                    if (!k.isEmpty() && (k.equals(w) || k.startsWith(w) || w.startsWith(k)) || named) {
                        if (label.contains("forced")) continue;
                        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(new androidx.media3.common.TrackSelectionOverride(g.getMediaTrackGroup(), i)).build());
                        return;
                    }
                }
            }
        }
        for (String w : new String[]{want, want2}) {
            if (w.isEmpty()) continue;
            for (String[] x : extSubs) {
                String k = PlayerSubs.key(x[1]);
                if (k.equals(w) || k.startsWith(w) || w.startsWith(k) && !k.isEmpty()) {
                    useExt(x);
                    return;
                }
            }
        }
    }

    /** An add-on's subtitle file of a kind not read here (ASS): the title opened again with it, where it was. */
    private void useSubtitle(String[] x) {
        extChosen = x[0];
        long pos = player.getCurrentPosition();
        String low = x[0].toLowerCase(Locale.ROOT);
        String mime = low.contains(".vtt") ? MimeTypes.TEXT_VTT : low.contains(".ass") || low.contains(".ssa") ? MimeTypes.TEXT_SSA : MimeTypes.APPLICATION_SUBRIP;
        MediaItem.SubtitleConfiguration sub = new MediaItem.SubtitleConfiguration.Builder(Uri.parse(x[0])).setMimeType(mime)
                .setLanguage(x[1]).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build();
        try {
            player.setMediaSource(source(this, item(), java.util.Collections.singletonList(sub)));
            player.prepare();
            player.seekTo(pos);
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).build());
            player.setPlayWhenReady(true);
        } catch (RuntimeException e) {
            Trouble.caught("subtitle", e);
        }
    }

    /** Settings → Movies: when an episode ends, 0 the next by itself (10 s), 1 asked first, 2 nothing. */
    static final String NEXT_MODE = "next_mode";
    /** Episodes started by themselves in a row, no key pressed: after three, asked whether still watching. */
    private static int autoInRow;

    /**
     * Settings → Movies: after how many episodes started by themselves, no key pressed, it stops and asks "Are you
     * still watching?" (someone asleep: the owner, 2026-12-07); 0 never. On by default, after two (the owner, 2026-12-23).
     */
    static final String STILL_AFTER = "still_after";

    private static boolean stillAsk(Context c) {
        // asked after two by themselves unless set otherwise (the owner, 2026-12-23)
        // counting the episode ending now (the owner, 2026-12-24: set to one, it never asked): "after one" asks at
        // the end of an episode watched with no key pressed, "after two" at the second's in a row
        int n = Prefs.of(c).getInt(STILL_AFTER, 2);
        return n > 0 && autoInRow + 1 >= n;
    }
    private FrameLayout endCard;
    private int endLeft;

    private final Runnable endTick = new Runnable() {
        @Override
        public void run() {
            if (endCard == null || isFinishing()) return;
            if (--endLeft <= 0) {
                autoInRow++;
                playNext();
                return;
            }
            if (endCount != null) endCount.setText(getString(R.string.next_in, endLeft));
            main.postDelayed(this, 1000);
        }
    };
    private TextView endCount;

    /** At an episode's end: the next one named, Play next and Back; counting down unless {@code ask}. */
    /** The end's card put away: the player as it is, paused, the bar up; played to the end again, it comes back. */
    private void endAway() {
        main.removeCallbacks(endTick);
        if (endCard != null) root.removeView(endCard);
        endCard = null;
        endedSeen = false;
        stuckAtEnd = -20;
        try {
            player.setPlayWhenReady(false);
            long d = player.getDuration();
            // stopped at its end (ended()): made ready again, a little before the end
            if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
            if (d > 0) player.seekTo(Math.max(0, d - 3000));
        } catch (RuntimeException e) {
            Trouble.caught("end away", e);
        }
        showBar(true);
    }

    private void endCard(boolean ask) {
        if (endCard != null) return;
        showBar(false);
        // the one the card names, whatever happens to nextUp while it waits for an answer
        final Progress.Entry named = nextUp;
        endCard = new FrameLayout(this);
        // asked and waiting: the episode stopped, the screen black behind the question (the owner, 2026-12-23)
        if (ask) {
            try {
                player.setPlayWhenReady(false);
            } catch (RuntimeException e) {
                Trouble.caught("end card", e);
            }
            endCard.setBackgroundColor(0xFF000000);
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        // small, as the ⏭ card: the episode's picture, its name, two small buttons (the owner, 2026-12-28: too big)
        box.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0141820);
        bg.setCornerRadius(Ui.dpf(16));
        bg.setStroke(Ui.dp(1), 0x33FFFFFF);
        box.setBackground(bg);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        boolean pictured = nextVideo != null && !nextVideo.thumbnail.isEmpty();
        if (pictured) {
            ImageView pic = new ImageView(this);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable pb = new GradientDrawable();
            pb.setColor(0xFF1C1F26);
            pb.setCornerRadius(Ui.dpf(10));
            pic.setBackground(pb);
            pic.setClipToOutline(true);
            art.into(pic, nextVideo.thumbnail, Ui.dp(96));
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(Ui.dp(96), Ui.dp(54));
            pl.rightMargin = Ui.dp(12);
            top.addView(pic, pl);
        }
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        endCount = Ui.text(this, 11, Ui.semibold, 0xB3FFFFFF);
        endCount.setSingleLine(true);
        final boolean still = stillAsk(this);
        endCount.setText(still ? getString(R.string.still_ask) : ask ? getString(R.string.next_ask) : getString(R.string.next_in, 10));
        words.addView(endCount);
        TextView what = Ui.text(this, 13.5f, Ui.heavy, 0xFFFFFFFF);
        what.setSingleLine(true);
        what.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String t = nextVideo != null && !nextVideo.title.isEmpty() ? nextVideo.title : nextUp.name;
        what.setText(nextUp.what + (t.isEmpty() ? "" : "  •  " + t));
        words.addView(what, new LinearLayout.LayoutParams(-1, -2));
        box.addView(top, new LinearLayout.LayoutParams(Ui.dp(290), -2));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, Ui.dp(10), 0, 0);
        // asked: OK or No, and it waits for the answer (owner, 2026-12-02); counting down: Play next or Back
        TextView play = endButton(getString(still ? R.string.still_yes : ask ? R.string.next_ok : R.string.next_play), () -> {
            autoInRow = 0;
            Trouble.note("NEXT", still ? "still watching: yes" : "the card: play");
            if (nextUp == null) nextUp = named;
            playNext();
        });
        TextView stop = endButton(getString(R.string.next_no), () -> {
            autoInRow = 0;
            finish();
        });
        // both always readable: the second as wide as its word, the first takes the rest (one was squeezed to nothing:
        // owner, 2026-12-02)
        row.addView(play, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.leftMargin = Ui.dp(8);
        row.addView(stop, sl);
        box.addView(row, new LinearLayout.LayoutParams(Ui.dp(290), -2));
        box.setAlpha(0f);
        box.setTranslationY(Ui.dpf(16));
        box.animate().alpha(1f).translationY(0f).setDuration(220).start();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(0, 0, Ui.dp(36), Ui.dp(36));
        endCard.addView(box, lp);
        root.addView(endCard, new FrameLayout.LayoutParams(-1, -1));
        play.requestFocus();
        if (!ask) {
            endLeft = 10;
            main.postDelayed(endTick, 1000);
        }
    }

    private TextView endButton(String text, Runnable go) {
        final TextView b = Ui.text(this, 12, Ui.bold, 0xFFFFFFFF);
        b.setText(text);
        b.setSingleLine(true);
        b.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        // never too narrow to read, whichever has focus
        b.setMinWidth(Ui.dp(76));
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setClickable(true);
        final GradientDrawable rest = new GradientDrawable(), on = new GradientDrawable();
        rest.setColor(0x33FFFFFF);
        rest.setCornerRadius(Ui.dpf(20));
        on.setColor(0xFFFFFFFF);
        on.setCornerRadius(Ui.dpf(20));
        b.setBackground(rest);
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(has ? on : rest);
            b.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
        });
        b.setOnClickListener(v -> go.run());
        return b;
    }

    private Stremio.Video prevVideo, nextVideo;
    private FrameLayout pop;
    private int popLeft;
    private TextView popCount;

    private final Runnable popTick = new Runnable() {
        @Override
        public void run() {
            if (pop == null || isFinishing()) return;
            if (--popLeft <= 0) {
                autoInRow = 0;
                playNext();
                return;
            }
            popCount.setText(getString(R.string.next_in_s, popLeft));
            main.postDelayed(this, 1000);
        }
    };

    /**
     * ⏭ pressed: the next episode in a card, as Nuvio's (its picture, name, Play), starting in 5 s; Back in
     * that time stays on this one, for a press by mistake (owner, 2026-12-01).
     */
    private void nextPop() {
        if (nextUp == null || pop != null) return;
        readyNext();
        pop = new FrameLayout(this);
        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER_VERTICAL);
        // small, as Nuvio's (a little bigger: owner, 2026-12-01)
        box.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE6141820);
        bg.setCornerRadius(Ui.dpf(14));
        bg.setStroke(Ui.dp(1), 0x40FFFFFF);
        box.setBackground(bg);
        ImageView pic = new ImageView(this);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable pb = new GradientDrawable();
        pb.setColor(0xFF1C1F26);
        pb.setCornerRadius(Ui.dpf(10));
        pic.setBackground(pb);
        pic.setClipToOutline(true);
        if (nextVideo != null && !nextVideo.thumbnail.isEmpty()) art.into(pic, nextVideo.thumbnail, Ui.dp(112));
        box.addView(pic, new LinearLayout.LayoutParams(Ui.dp(112), Ui.dp(63)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        TextView head = Ui.text(this, 11, Ui.bold, 0xD9FFFFFF);
        head.setText(R.string.next_episode);
        words.addView(head);
        TextView what = Ui.text(this, 13, Ui.heavy, 0xFFFFFFFF);
        what.setSingleLine(true);
        what.setEllipsize(android.text.TextUtils.TruncateAt.END);
        String t = nextVideo != null ? nextVideo.title : "";
        what.setText(nextUp.what + (t.isEmpty() ? "" : "  •  " + t));
        words.addView(what, new LinearLayout.LayoutParams(Ui.dp(220), -2));
        popCount = Ui.text(this, 10.5f, Ui.semibold, 0xB3FFFFFF);
        popLeft = 5;
        popCount.setText(getString(R.string.next_in_s, popLeft));
        words.addView(popCount);
        box.addView(words);
        final TextView play = Ui.text(this, 12, Ui.bold, 0xFFFFFFFF);
        play.setText("▶  Play");
        play.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        play.setFocusable(true);
        play.setClickable(true);
        final GradientDrawable pr = new GradientDrawable(), pf = new GradientDrawable();
        pr.setCornerRadius(Ui.dpf(16));
        pr.setStroke(Ui.dp(1), 0xB3FFFFFF);
        pf.setCornerRadius(Ui.dpf(16));
        pf.setColor(0xFFFFFFFF);
        play.setBackground(pr);
        play.setOnFocusChangeListener((v, has) -> {
            play.setBackground(has ? pf : pr);
            play.setTextColor(has ? 0xFF111111 : 0xFFFFFFFF);
        });
        play.setOnClickListener(v -> {
            autoInRow = 0;
            playNext();
        });
        box.addView(play);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, Ui.dp(36), Ui.dp(120));
        pop.addView(box, lp);
        root.addView(pop, new FrameLayout.LayoutParams(-1, -1));
        box.setAlpha(0f);
        box.setTranslationY(Ui.dpf(16));
        box.animate().alpha(1f).translationY(0f).setDuration(220).start();
        play.requestFocus();
        main.postDelayed(popTick, 1000);
    }

    /** Back on the card: this episode goes on. */
    private void popAway() {
        main.removeCallbacks(popTick);
        if (pop != null) root.removeView(pop);
        pop = null;
        showBar(true);
    }

    /** Next episode: the screen closes and Play finds its sources, as Watch does. */
    /** The link of the episode just over: never the next one's (the same episode again: the owner, 2026-12-23). */
    static String nextNot = "";

    /** So long before an episode's end the next one's sources are asked for; asked for already. */
    private static final long NEXT_READY_MS = 3 * 60_000L;
    private String readied = "";

    private void readyNext() {
        final Progress.Entry n = nextUp;
        if (n == null || n.videoId.equals(readied)) return;
        readied = n.videoId;
        // from the IPTV alone: found on the TV itself, nothing to ask
        if (IptvVod.addonsOff(this) || IptvVod.is(n.metaId)) return;
        Stremio.ready(getApplicationContext(), n.type, n.videoId);
    }

    /**
     * "Didn't work": what was going on just now sent to Lumen's developer (the owner, 2026-12-25), asked first, as
     * anyone can read it. Never what was on nor where from: its add-on, how it opened, the picture's kind.
     */
    void didntWork() {
        if (!LumenSync.signedIn(this)) {
            Toast.makeText(this, R.string.send_report_sign, Toast.LENGTH_LONG).show();
            return;
        }
        final String what = nowText();
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.didnt_work).setMessage(R.string.didnt_work_body)
                .setPositiveButton(R.string.send_report, (d, x) -> {
                    Toast.makeText(this, R.string.send_report_going, Toast.LENGTH_SHORT).show();
                    final Context app = getApplicationContext();
                    new SafeThread(() -> {
                        boolean sent;
                        try {
                            sent = Trouble.send(app, what);
                        } catch (RuntimeException e) {
                            sent = false;
                        }
                        final int say = sent ? R.string.send_report_sent : R.string.didnt_work_failed;
                        new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app, say, Toast.LENGTH_LONG).show());
                    }, "didn't work").start();
                })
                .setNegativeButton(R.string.play_cancel, null).show();
    }

    private String nowText() {
        StringBuilder b = new StringBuilder(PlayLog.nowText());
        b.append("\nway: ").append(queue.size()).append(" sources, at ").append(at + 1).append(", tries ").append(tries)
                .append(failed ? ", given up" : started ? ", started" : ", not started").append(refusedCode > 0 ? ", http " + refusedCode : "");
        try {
            if (player != null) {
                androidx.media3.common.Format v = player.getVideoFormat(), a = player.getAudioFormat();
                b.append("\nplayer: state ").append(player.getPlaybackState()).append(player.getPlayWhenReady() ? "" : ", paused")
                        .append(", ").append(Math.max(0, player.getTotalBufferedDuration()) / 1000).append(" s ahead");
                if (v != null) b.append("\npicture: ").append(v.sampleMimeType).append(' ').append(v.width).append('x').append(v.height);
                if (a != null) b.append("\nsound: ").append(a.sampleMimeType).append(' ').append(a.channelCount).append(" channels");
                PlaybackException e = player.getPlayerError();
                if (e != null) b.append("\nerror: ").append(e.getErrorCodeName());
            }
        } catch (RuntimeException ignored) {
        }
        return b.toString();
    }

    /**
     * The episode to go on to, left for the page behind: taken with the player's answer, or by the page itself when
     * that answer never comes (the owner, 2026-12-28: "Keep watching" ended on the series' page, nothing playing).
     */
    private static volatile Progress.Entry handed;
    private static volatile long handedAt;

    private static void hand(Progress.Entry e) {
        handed = e;
        handedAt = SystemClock.uptimeMillis();
    }

    /** What was left to play next, once; null when there's nothing, or it was a while ago. */
    static Progress.Entry takeHanded() {
        Progress.Entry e = handed;
        handed = null;
        return e != null && SystemClock.uptimeMillis() - handedAt < 20_000 ? e : null;
    }

    private void playNext() {
        nextNot = item().url;
        remember();
        hand(nextUp);
        setResult(NEXT_EPISODE);
        leaveLoading(nextUp);
    }

    /** The episode after this one, looked up in the series (off the main thread), for ⏭. */
    private void findNext() {
        nextUp = null;
        prevVideo = null;
        nextVideo = null;
        final Progress.Entry w = watching;
        if (w == null || !w.type.equals("series") || !w.videoId.contains(":")) return;
        new SafeThread(() -> {
            Stremio.Meta m = Stremio.meta(Stremio.installed(this), w.type, w.metaId);
            if (m == null) return;
            final List<Stremio.Video> vs = new ArrayList<>(m.videos);
            java.util.Collections.sort(vs, (a, b) -> a.season != b.season ? a.season - b.season : a.episode - b.episode);
            // the whole series, for Episodes; this one's name, for the line under the title
            String mine = "";
            for (Stremio.Video v : vs) if (v.id.equals(w.videoId)) mine = v.title;
            final String name = mine;
            main.post(() -> {
                if (isFinishing()) return;
                series = vs;
                episodeTitle = name;
                if (!item().live) {
                    line2.setText(episodeLine());
                    line2.setVisibility(line2.getText().length() > 0 ? View.VISIBLE : View.GONE);
                    if (nextUp == null) buildButtons();
                }
            });
            for (int i = 1; i < vs.size(); i++) {
                if (!vs.get(i).id.equals(w.videoId) || vs.get(i - 1).season <= 0) continue;
                final Stremio.Video before = vs.get(i - 1);
                main.post(() -> {
                    prevVideo = before;
                    if (!item().live) buildButtons();
                });
            }
            for (int i = 0; i < vs.size() - 1; i++) {
                if (!vs.get(i).id.equals(w.videoId)) continue;
                final Stremio.Video n = vs.get(i + 1);
                Progress.Entry e = new Progress.Entry();
                e.type = w.type;
                e.metaId = w.metaId;
                e.videoId = n.id;
                e.name = w.name;
                e.what = "S" + n.season + " E" + n.episode;
                e.poster = w.poster;
                main.post(() -> {
                    nextUp = e;
                    nextVideo = n;
                    if (!item().live) buildButtons();
                });
                return;
            }
        }, "next").start();
    }

    /** The subtitle delay at the top of the picture, the panel closed so the lines are seen moving (owner, 2026-11-29). */
    private LinearLayout delayBox;
    private TextView delayValue, delayWords;

    /** The subtitle language chosen by hand: the next titles start with it too (owner, 2026-12-01). */
    void keepSubLang(String key) {
        if (key == null || key.isEmpty()) return;
        Prefs.of(this).edit().putString(SUB_LANG, key).putBoolean(SUB_AUTO, true).apply();
    }

    /** Another subtitle, another title: its delay starts at 0 (owner, 2026-12-01: one film's isn't another's). */
    void delayToZero() {
        PlayerSubs.Style st = PlayerSubs.style(this);
        if (st.delay == 0) return;
        st.delay = 0;
        PlayerSubs.save(this, st);
        styleChanged();
    }

    private boolean delayMoved;
    private TextView delayMinus, delayPlus;

    /** The delay bar goes by itself after 5 s untouched; once moved, only OK or Back put it away (owner, 2026-12-01). */
    private final Runnable delayAway = () -> {
        if (delayBox != null && !delayMoved) {
            root.removeView(delayBox);
            delayBox = null;
        }
    };

    /** As the phone's: one bar across the top, "Subtitle delay  −  +0.25 s  +  Reset  ✓". */
    void delayBar() {
        main.removeCallbacks(delayAway);
        main.postDelayed(delayAway, 5_000);
        if (delayBox != null) return;
        delayMoved = false;
        hideControls();
        delayBox = new LinearLayout(this);
        delayBox.setOrientation(LinearLayout.VERTICAL);
        delayBox.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(6), Ui.dp(5), Ui.dp(6), Ui.dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD9101218);
        bg.setCornerRadius(Ui.dpf(22));
        bg.setStroke(Ui.dp(1), 0x3DFFFFFF);
        row.setBackground(bg);
        // small and plain (owner, 2026-12-01): only ◀ the time ▶ and OK, no words, no reset
        delayMinus = keyCap("◀");
        row.addView(delayMinus, new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(28)));
        delayValue = Ui.text(this, 14, Ui.heavy, 0xFFFFFFFF);
        delayValue.setGravity(Gravity.CENTER);
        row.addView(delayValue, new LinearLayout.LayoutParams(Ui.dp(84), -2));
        delayPlus = keyCap("▶");
        LinearLayout.LayoutParams kr = new LinearLayout.LayoutParams(Ui.dp(28), Ui.dp(28));
        kr.rightMargin = Ui.dp(10);
        row.addView(delayPlus, kr);
        TextView ok = Ui.text(this, 12, Ui.bold, 0xFF111111);
        ok.setText("OK");
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(Ui.dp(12), Ui.dp(4), Ui.dp(12), Ui.dp(4));
        GradientDrawable okBg = new GradientDrawable();
        okBg.setColor(0xFFFFFFFF);
        okBg.setCornerRadius(Ui.dpf(14));
        ok.setBackground(okBg);
        row.addView(ok);
        delayBox.addView(row);
        // kept for paintDelay, not shown
        delayWords = Ui.text(this, 11.5f, Ui.medium, 0xCCFFFFFF);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        l.topMargin = Ui.dp(24);
        root.addView(delayBox, l);
        paintDelay();
    }

    /** A remote key drawn: its arrow in a round cap. */
    private TextView keyCap(String glyph) {
        TextView k = Ui.text(this, 11, Ui.bold, 0xFFFFFFFF);
        k.setText(glyph);
        k.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x33FFFFFF);
        g.setStroke(Ui.dp(1), 0x66FFFFFF);
        k.setBackground(g);
        return k;
    }

    /** ◀ or ▶ lit a moment as it's pressed. */
    private void flash(final TextView t) {
        if (t == null) return;
        t.setTextColor(0xFFF2B33D);
        main.postDelayed(() -> t.setTextColor(0xFFFFFFFF), 180);
    }

    private void paintDelay() {
        int ms = subStyle != null ? subStyle.delay : 0;
        delayValue.setText(ms == 0 ? "0.00 s" : String.format(java.util.Locale.ROOT, "%+.2f s", ms / 1000f));
        String n = String.format(java.util.Locale.getDefault(), "%.2f", Math.abs(ms) / 1000f);
        delayWords.setText(ms == 0 ? getString(R.string.ps_delay_in_sync) : getString(ms > 0 ? R.string.ps_delay_later : R.string.ps_delay_earlier, n));
        // the video's own subtitles come as they play: they can be held back, not shown before their time
        if (ms < 0 && extLines == null) delayWords.setText(R.string.ps_delay_only_later);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (delayBox == null) return super.dispatchKeyEvent(e);
        int code = e.getKeyCode();
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        PlayerSubs.Style st = PlayerSubs.style(this);
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            // moved: it stays till OK (owner, 2026-12-01); a quarter second a press (no reset key any more)
            delayMoved = true;
            main.removeCallbacks(delayAway);
            st.delay += code == KeyEvent.KEYCODE_DPAD_RIGHT ? 250 : -250;
            flash(code == KeyEvent.KEYCODE_DPAD_RIGHT ? delayPlus : delayMinus);
            PlayerSubs.save(this, st);
            styleChanged();
            paintDelay();
            return true;
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK) {
            main.removeCallbacks(delayAway);
            root.removeView(delayBox);
            delayBox = null;
            return true;
        }
        // the rest (Up, Down, media keys) held while it's open
        return true;
    }

    // ---- Down in a game: the other games on now, along the bottom ----------------------------------------

    private android.widget.HorizontalScrollView gamesStrip;

    private void showGames() {
        final Sports.Game g = game;
        if (g == null || gamesStrip != null) return;
        List<Sports.Game> on = new ArrayList<>();
        for (Sports.Game x : Sports.today()) if (x.live() && !x.id.equals(g.id) && x.league.equals(g.league)) on.add(x);
        for (Sports.Game x : Sports.today()) if (x.live() && !x.id.equals(g.id) && !x.league.equals(g.league)) on.add(x);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(40), Ui.dp(10), Ui.dp(40), Ui.dp(26));
        if (on.isEmpty()) {
            TextView t = Ui.text(this, 15, Ui.semibold, 0xFFFFFFFF);
            t.setText(R.string.play_no_other_games);
            row.addView(t);
        }
        View firstCard = null;
        for (final Sports.Game x : on) {
            // as the games on the game page: its scoreboard card (owner, 2026-11-30)
            final FrameLayout c = GamePage.scoreCard(this, art, x);
            c.setFocusable(true);
            c.setClickable(true);
            final GradientDrawable ring = new GradientDrawable();
            ring.setCornerRadius(Ui.dp(12));
            c.setForeground(ring);
            c.setOnFocusChangeListener((v, f) -> {
                v.setScaleX(f ? 1.06f : 1f);
                v.setScaleY(f ? 1.06f : 1f);
                ring.setStroke(f ? Ui.dp(2) : 0, 0xFFE6B450);
            });
            c.setOnClickListener(v -> {
                // that game, full screen: this one let go, its page opens it
                goGame = x;
                backToPreview = null;
                finish();
            });
            row.addView(c, new LinearLayout.LayoutParams(Ui.dp(200), ViewGroup.LayoutParams.WRAP_CONTENT));
            ((LinearLayout.LayoutParams) c.getLayoutParams()).rightMargin = Ui.dp(14);
            if (firstCard == null) firstCard = c;
        }
        gamesStrip = new android.widget.HorizontalScrollView(this);
        gamesStrip.setHorizontalScrollBarEnabled(false);
        gamesStrip.addView(row);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000});
        gamesStrip.setBackground(shade);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM);
        root.addView(gamesStrip, lp);
        showBar(false);
        if (firstCard != null) firstCard.requestFocus();
    }

    private void hideGames() {
        if (gamesStrip == null) return;
        root.removeView(gamesStrip);
        gamesStrip = null;
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        // the next episode's card up: Back stays on this one, OK plays it now
        if (pop != null) {
            if (code == KeyEvent.KEYCODE_BACK) {
                popAway();
                return true;
            }
            return super.onKeyDown(code, e);
        }
        // the end card up: the arrows move between Play next and Back, OK picks, Back leaves
        if (endCard != null) {
            main.removeCallbacks(endTick);
            if (endCount != null && endLeft > 0) endCount.setText(R.string.next_ask);
            endLeft = 0;
            // Back: only the card goes; the episode stays, paused at its end with the bar, to go back into it if its
            // end was missed (the owner, 2026-12-24)
            if (code == KeyEvent.KEYCODE_BACK) {
                autoInRow = 0;
                endAway();
                return true;
            }
            return super.onKeyDown(code, e);
        }
        // someone's there: the "still watching?" count starts again
        autoInRow = 0;
        // the other games open: Back or Up puts them away, the arrows move along them, OK opens one
        if (gamesStrip != null) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_UP) {
                hideGames();
                return true;
            }
            return super.onKeyDown(code, e);
        }
        boolean live = item().live;
        // a panel open (Subtitles, Audio, Sources…): Back closes it, the arrows move in it
        if (panels.isOpen()) {
            if (code == KeyEvent.KEYCODE_BACK) {
                panels.close();
                return true;
            }
            showBar(false);
            return super.onKeyDown(code, e);
        }
        // the controls in focus: the arrows move between them, Back puts them away
        if (controlsFocused()) {
            if (code == KeyEvent.KEYCODE_BACK) {
                hideControls();
                return true;
            }
            // in a game: Down once more brings the other games on now (owner, 2026-12-01: the first Down is the controls)
            if (code == KeyEvent.KEYCODE_DPAD_DOWN && options && game != null) {
                hideControls();
                showGames();
                return true;
            }
            showBar(true);
            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                hideControls();
                return true;
            }
            return super.onKeyDown(code, e);
        }
        // three steps up (the owner, 2026-12-24: OK on the time line pressed Skip): the buttons, then the time line,
        // where OK plays or pauses, then Skip intro / outro, where OK skips. With nothing on screen, OK skips.
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        boolean lineUp = !live && player != null && !failed && panel.getAlpha() > 0.5f;
        boolean skipOn = skipShown != null && skipPill != null && skipPill.getVisibility() == View.VISIBLE;
        if (skipOn && lineUp && code == KeyEvent.KEYCODE_DPAD_UP && !skipUp) {
            skipUp = true;
            paintSkip();
            showBar(true);
            return true;
        }
        if (skipUp && code == KeyEvent.KEYCODE_DPAD_DOWN) {
            skipUp = false;
            paintSkip();
            showBar(true);
            return true;
        }
        if (ok && (skipUp || !lineUp) && skipNow()) return true;
        // OK with nothing on screen, in a film or an episode: it pauses (or plays) at the first press, the bar up to
        // show it (the owner's wife, 2026-12-24: it took two presses, the first one only bringing the controls)
        boolean film = !live && player != null && !failed && !item().live;
        if (ok && (lineUp || film)) {
            playOrPause();
            showBar(player.getPlayWhenReady());
            return true;
        }
        if (player != null && !failed && (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
            // OK (a film: Down too) brings the controls, Play in focus
            showBar(true);
            openControls();
            return true;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (failed || player == null) {
                    openElsewhere();
                } else if (!live) {
                    playOrPause();
                    showBar(player.getPlayWhenReady());
                } else {
                    togglePause();
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                openElsewhere();
                return true;
            // Up and Down only show what's on (no more changing channel with them: owner, 2026-11-29);
            // the remote's own channel keys change channel
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                showBar(true);
                return true;
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_PAGE_UP:
                if (live) step(-1);
                else showBar(true);
                return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                if (live) step(1);
                else showBar(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (!live && player != null && player.isCurrentMediaItemSeekable()) {
                    boolean back = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND;
                    long to = moveBy(back ? -Prefs.of(this).getInt(PlayerSettings.SKIP_BACK, 10) * 1000L : Prefs.of(this).getInt(PlayerSettings.SKIP_FWD, 10) * 1000L);
                    long d = player.getDuration();
                    if (d > 0) {
                        seek.setProgress((int) (Math.max(0, Math.min(d, to)) * 1000 / d));
                        placeDot(Math.max(0, Math.min(d, to)), d);
                    }
                } else if (live && player != null && !failed && (code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) {
                    // a live channel: the remote's own ⏪ / ⏩ keys go 5 s; the arrows don't (only the buttons do)
                    shiftBy(code == KeyEvent.KEYCODE_MEDIA_REWIND ? -5_000 : 5_000);
                    return true;
                } else if (!live && player != null && !failed) {
                    // said, not left silent: this copy can't be moved in; another in Sources usually can (the owner,
                    // 2026-12-14: left and right did nothing)
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (now - unseekableSaid > 4000) {
                        unseekableSaid = now;
                        Toast.makeText(this, R.string.cant_seek, Toast.LENGTH_LONG).show();
                    }
                }
                showBar(true);
                return true;
            default:
                return super.onKeyDown(code, e);
        }
    }

    /** Where a film or an episode is, kept for Continue watching (past its first half minute). */
    private void remember() {
        // (a newer player opened: what's being watched is that one's; this one's was kept as it left)
        if (replaced() || watching == null || player == null || !started || item().live) return;
        // not a film or a series (a live event from an add-on), or from an add-on kept out of it (the owner, 2026-12-04)
        String ty = watching.type;
        if (!ty.isEmpty() && !ty.equals("movie") && !ty.equals("series") && !ty.equals("anime")) return;
        if (Progress.keptOut(this, item().addon)) return;
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        if (pos <= 0 || dur <= 0) return;
        watching.pos = pos;
        watching.dur = dur;
        // the source by name, for the next episode here and on the other devices (never its link)
        Item it = item();
        if (!it.addon.isEmpty()) watching.src = it.addon + "\n" + it.pack + "\n" + it.rel;
        Progress.save(this, watching);
        Seen.note(this, watching.metaId, watching.videoId, pos, dur);
        // done with it: the next episode waits in Continue watching
        if (pos > dur * 0.92f && nextUp != null && nextUp.metaId.equals(watching.metaId)) Progress.upNext(this, nextUp);
        // the next one not known (an episode from the IPTV): the one after by its number, from its start, so Continue
        // watching shows it and not the finished one (the owner, 2026-12-23: "S7 E8 · Up next" with a full line)
        else if (pos > dur * 0.92f && nextUp == null && "series".equals(watching.type)) {
            String[] v = watching.videoId.split(":");
            try {
                int season = Integer.parseInt(v[v.length - 2]), number = Integer.parseInt(v[v.length - 1]);
                Progress.Entry e = new Progress.Entry();
                e.type = watching.type;
                e.metaId = watching.metaId;
                StringBuilder id = new StringBuilder();
                for (int i = 0; i < v.length - 1; i++) id.append(v[i]).append(':');
                e.videoId = id.append(number + 1).toString();
                e.name = watching.name;
                e.what = "S" + season + " E" + (number + 1);
                e.poster = watching.poster;
                Progress.upNext(this, e);
            } catch (RuntimeException ignored) {
                // not "…:season:episode": left as it is
            }
        }
    }

    /**
     * Leaving: the sound off at once, not when Android gets round to closing the screen (it went on
     * some five seconds after a game or a film was left: owner, 2026-11-29). A game's channel going
     * back to its preview keeps playing, silent until the preview takes it.
     */
    @Override
    protected void onPause() {
        super.onPause();
        if (!isFinishing() || player == null) return;
        try {
            player.setVolume(0f);
            boolean back = options && !queue.isEmpty() && item().live && !failed && shift == null;
            if (!back) player.setPlayWhenReady(false);
            // a film or episode closing: its decoder and its link let go now, while the picture's surface is still
            // there; let go later, after an episode's end, the screen froze till Home was held (the owner,
            // 2026-12-24, on two TVs)
            if (!item().live && addonGame == null) {
                long t0 = SystemClock.uptimeMillis();
                player.stop();
                // and the picture's surface taken from it and hidden: a TV's video layer left on top showed the
                // film's last picture over a working Lumen, as if frozen (no hang was ever noted)
                player.setVideoSurfaceView(null);
                if (surface != null) surface.setVisibility(View.GONE);
                long took = SystemClock.uptimeMillis() - t0;
                if (took > 300) Trouble.note("PLAYER", "stopping took " + took + " ms");
            }
        } catch (RuntimeException ignored) {
        }
    }

    private final Runnable litPause = () -> {
        // stopped by the keys moving it, not by anyone: no pause (the owner, 2026-12-28)
        if (seekPaused || seekPending >= 0) return;
        if (player != null && !player.getPlayWhenReady() && !isFinishing()) Lights.paused(this, this);
    };

    @Override
    protected void onStop() {
        remember();
        Lights.over(this, this, toAnother);
        Lights.far(this);
        super.onStop();
        // a stream left behind keeps the network and the decoder busy for nothing
        finish();
    }

    /** When the last film's player closed (home's moments of film wait a little after it). */
    static volatile long closedAt;

    @Override
    protected void onDestroy() {
        closedAt = SystemClock.uptimeMillis();
        PlayLog.left(this);
        // a game's channel: its page shows it again in the preview
        if (!replaced() && options && !queue.isEmpty() && item().live && !failed) backToPreview = item().url;
        // a game's add-on event, opened from its page: it goes on in that page's preview too (the owner, 2026-12-21)
        if (!replaced() && addonGame != null && !queue.isEmpty() && !failed && !straightBack) backToPreview = item().url;
        if (!replaced()) {
            addonGame = null;
            straightBack = false;
        }
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        boolean shifted = shift != null;
        if (shift != null) {
            shift.stop();
            shift = null;
        }
        if (player != null) {
            // a game's channel, playing well, not recorded aside (time shift): the player itself goes
            // back to the game's preview, still playing, not opened again there
            boolean give = backToPreview != null && !shifted && !failed && player.getPlayerError() == null
                    && player.getPlaybackState() != Player.STATE_IDLE && player.getPlaybackState() != Player.STATE_ENDED;
            if (give) {
                ExoPlayer old = handBack;
                if (old != null) try {
                    old.release();
                } catch (RuntimeException ignored) {
                }
                try {
                    if (listener != null) player.removeListener(listener);
                    player.setVideoSurfaceView(null);
                } catch (RuntimeException ignored) {
                }
                handBack = player;
                handBackUrl = backToPreview;
                // not taken by the game's page in a moment (it was left meanwhile): let go, not left sounding unseen
                final ExoPlayer given = player;
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    if (handBack != given) return;
                    handBack = null;
                    handBackUrl = null;
                    try {
                        given.release();
                    } catch (RuntimeException ignored) {
                    }
                }, 3_000);
            } else {
                long t0 = SystemClock.uptimeMillis();
                player.release();
                long took = SystemClock.uptimeMillis() - t0;
                // a release that waits on a stuck decoder (it gives up after half a second, the decoder left behind)
                if (took > 300) Trouble.note("PLAYER", "letting go took " + took + " ms");
            }
            player = null;
        }
        if (art != null) art.release();
        // the queue can be a whole list: let it go with the player
        if (!replaced()) queue = new ArrayList<>();
    }
}
