package app.lumen.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi for the add-ons' games, as the phone's (the owner, 2026-12-06): Sports' Multi key opens two places saying
 * + Add a game; OK on one lists the games on now, and the one picked plays its add-on's best source. Up to four;
 * OK on a game gives it the sound, holding OK opens its menu (big, reload, take out). A still picture opens again.
 */
public class MultiActivity extends Activity {
    private static final int ORANGE = 0xFFFF6A3D, MOST = 4;
    private static final String STACKED = "multi_stacked";

    private static final class Tile {
        final String label, url;
        final java.util.Map<String, String> headers;
        androidx.media3.exoplayer.ExoPlayer player;
        long lastPos = -1, stillSince;

        Tile(String label, String url, java.util.Map<String, String> headers) {
            this.label = label;
            this.url = url;
            this.headers = headers;
        }
    }

    private final List<Tile> tiles = new ArrayList<>();
    private int sound = 0, big = -1;
    private FrameLayout root;
    private TextView note;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setBackgroundColor(0xFF000000);
        setContentView(root);
        layout();
        main.postDelayed(watch, 2000);
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        for (Tile t : tiles) release(t);
        super.onDestroy();
    }

    private static void release(Tile t) {
        if (t.player == null) return;
        try {
            t.player.release();
        } catch (RuntimeException ignored) {
        }
        t.player = null;
    }

    /** A still picture (8 s, playing) opens again by itself, as a live channel's. */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            long now = android.os.SystemClock.elapsedRealtime();
            for (Tile t : tiles) {
                if (t.player == null) continue;
                long p = t.player.getCurrentPosition();
                if (p != t.lastPos) {
                    t.lastPos = p;
                    t.stillSince = now;
                } else if (now - t.stillSince > 8_000) {
                    t.stillSince = now;
                    open(t);
                }
            }
            main.postDelayed(this, 2000);
        }
    };

    private void open(Tile t) {
        try {
            PlayVideo.Item it = new PlayVideo.Item(t.label, t.url, "", "", true, t.headers);
            if (t.player == null) {
                t.player = new androidx.media3.exoplayer.ExoPlayer.Builder(this, PlayVideo.renderers(this)).setLoadControl(PlayVideo.loadControl(this)).build();
            }
            t.player.setMediaSource(PlayVideo.source(getApplicationContext(), it));
            t.player.prepare();
            t.player.setPlayWhenReady(true);
        } catch (RuntimeException | LinkageError e) {
            say(getString(R.string.multi_cant_play, t.label));
        }
        volumes();
    }

    private void volumes() {
        for (int k = 0; k < tiles.size(); k++) if (tiles.get(k).player != null) tiles.get(k).player.setVolume(k == sound ? 1f : 0f);
    }

    /** The grid as the games are: one big, or two across (and two more below once two are in). */
    private void layout() {
        View had = getCurrentFocus();
        int focusAt = had == null || had.getTag() == null ? 0 : (int) had.getTag();
        root.removeAllViews();
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        int n = tiles.size();
        List<View> places = new ArrayList<>();
        if (big >= 0 && big < n) {
            places.add(tileView(big));
            col.addView(places.get(0), new LinearLayout.LayoutParams(-1, 0, 1f));
        } else if (n <= 2) {
            // two places: side by side, or one above the other (the owner, 2026-12-07); a third from the menu
            boolean stacked = Prefs.of(this).getBoolean(STACKED, false);
            LinearLayout two = new LinearLayout(this);
            two.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
            two.addView(n > 0 ? tileView(0) : addView(), stacked ? new LinearLayout.LayoutParams(-1, 0, 1f) : new LinearLayout.LayoutParams(0, -1, 1f));
            two.addView(n > 1 ? tileView(1) : addView(), stacked ? new LinearLayout.LayoutParams(-1, 0, 1f) : new LinearLayout.LayoutParams(0, -1, 1f));
            col.addView(two, new LinearLayout.LayoutParams(-1, 0, 1f));
        } else {
            LinearLayout top = new LinearLayout(this);
            top.addView(tileView(0), new LinearLayout.LayoutParams(0, -1, 1f));
            top.addView(tileView(1), new LinearLayout.LayoutParams(0, -1, 1f));
            col.addView(top, new LinearLayout.LayoutParams(-1, 0, 1f));
            {
                LinearLayout low = new LinearLayout(this);
                low.addView(n > 2 ? tileView(2) : addView(), new LinearLayout.LayoutParams(0, -1, 1f));
                low.addView(n > 3 ? tileView(3) : addView(), new LinearLayout.LayoutParams(0, -1, 1f));
                col.addView(low, new LinearLayout.LayoutParams(-1, 0, 1f));
            }
        }
        TextView hint = Ui.text(this, 10.5f, Ui.semibold, 0xCCFFFFFF);
        hint.setText(R.string.multi_hint);
        hint.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5));
        hint.setBackground(PlayHub.pill(0xB3000000, 14));
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        hl.setMargins(0, Ui.dp(10), Ui.dp(12), 0);
        root.addView(hint, hl);
        note = Ui.text(this, 13, Ui.bold, 0xFFFFFFFF);
        note.setPadding(Ui.dp(16), Ui.dp(9), Ui.dp(16), Ui.dp(9));
        note.setBackground(PlayHub.pill(0xF21A1C24, 18));
        note.setVisibility(View.GONE);
        root.addView(note, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        ((FrameLayout.LayoutParams) note.getLayoutParams()).bottomMargin = Ui.dp(24);
        View f = root.findViewWithTag(Math.min(focusAt, 3));
        if (f == null) f = root.findViewWithTag(0);
        if (f != null) f.requestFocus();
    }

    private int placeCount;

    private View frame(int tag) {
        FrameLayout v = new FrameLayout(this);
        v.setFocusable(true);
        v.setClickable(true);
        v.setTag(tag);
        v.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        return v;
    }

    private View tileView(final int k) {
        final Tile t = tiles.get(k);
        final FrameLayout v = (FrameLayout) frame(k);
        TextureView tex = new TextureView(this);
        v.addView(tex, new FrameLayout.LayoutParams(-1, -1));
        if (t.player != null) t.player.setVideoTextureView(tex);
        TextView lab = Ui.text(this, 11, Ui.bold, 0xFFFFFFFF);
        lab.setText((k == sound ? "🔊  " : "🔇  ") + t.label);
        lab.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        lab.setBackground(PlayHub.pill(0xB3000000, 8));
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        ll.setMargins(Ui.dp(10), Ui.dp(10), 0, 0);
        v.addView(lab, ll);
        final Runnable paint = () -> {
            // the edge only: a black fill here lay over the picture (the owner's TV, 2026-12-07: sound, no picture)
            GradientDrawable d = new GradientDrawable();
            d.setColor(0x00000000);
            boolean has = v.hasFocus();
            d.setStroke(Ui.dp(3), has ? 0xFFFFFFFF : k == sound && tiles.size() > 1 ? ORANGE : 0x00000000);
            v.setForeground(d);
        };
        paint.run();
        v.setOnFocusChangeListener((x, has) -> paint.run());
        v.setOnClickListener(x -> {
            sound = k;
            volumes();
            layout();
        });
        v.setOnLongClickListener(x -> {
            menu(k);
            return true;
        });
        return v;
    }

    private View addView() {
        final FrameLayout v = (FrameLayout) frame(tiles.size() + placeCount);
        if (tiles.size() >= MOST) return v;
        TextView t = Ui.text(this, 15, Ui.bold, 0xFFFFFFFF);
        t.setText("⊕  " + getString(R.string.multi_add));
        t.setGravity(Gravity.CENTER);
        v.addView(t, new FrameLayout.LayoutParams(-1, -1));
        v.setBackgroundColor(0xFF111114);
        v.setOnFocusChangeListener((x, has) -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(0x00000000);
            d.setStroke(Ui.dp(3), has ? ORANGE : 0x1FFFFFFF);
            v.setForeground(d);
            t.setTextColor(has ? ORANGE : 0xFFFFFFFF);
        });
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x00000000);
        d.setStroke(Ui.dp(1), 0x1FFFFFFF);
        v.setForeground(d);
        v.setOnClickListener(x -> addGame());
        return v;
    }

    private void menu(final int k) {
        if (k >= tiles.size()) return;
        final boolean stacked = Prefs.of(this).getBoolean(STACKED, false);
        final List<String> items = new ArrayList<>(java.util.Arrays.asList(getString(R.string.multi_watch), getString(big >= 0 ? R.string.multi_all : R.string.multi_big),
                getString(R.string.multi_reload), getString(R.string.multi_out)));
        final boolean canAdd = tiles.size() >= 2 && tiles.size() < MOST, canTurn = tiles.size() <= 2;
        if (canAdd) items.add(getString(R.string.multi_add));
        if (canTurn) items.add(getString(stacked ? R.string.multi_side : R.string.multi_stacked));
        new AlertDialog.Builder(this).setTitle(tiles.get(k).label).setItems(items.toArray(new String[0]), (d, w) -> {
            if (k >= tiles.size()) return;
            if (w >= 4) {
                if (canAdd && w == 4) addGame();
                else {
                    Prefs.of(this).edit().putBoolean(STACKED, !stacked).apply();
                    layout();
                }
                return;
            }
            // its own player, full screen, with its buttons below; Multi closes (its streams let go)
            if (w == 0) {
                Tile t = tiles.get(k);
                PlayVideo.Item it = new PlayVideo.Item(t.label, t.url, "", "", true, t.headers);
                finish();
                PlayVideo.start(this, java.util.Collections.singletonList(it), 0);
                return;
            }
            if (w == 1) big = big >= 0 ? -1 : k;
            if (w == 2) open(tiles.get(k));
            if (w == 3) {
                release(tiles.remove(k));
                if (sound >= tiles.size()) sound = 0;
                big = -1;
                volumes();
            }
            layout();
        }).show();
    }

    /** The games on now; one picked: its add-on's best source not in yet. */
    private void addGame() {
        final List<Sports.Game> live = new ArrayList<>();
        // a game in already isn't offered again (the owner, 2026-12-07)
        for (Sports.Game g : Sports.today()) {
            if (!g.live()) continue;
            boolean in = false;
            for (Tile t : tiles) if (t.label.equals(g.home + " v " + g.away)) in = true;
            if (!in) live.add(g);
        }
        if (live.isEmpty()) {
            say(getString(R.string.multi_none_on));
            return;
        }
        String[] names = new String[live.size()];
        for (int i = 0; i < names.length; i++) names[i] = live.get(i).home + " v " + live.get(i).away + "   ·   " + live.get(i).league;
        new AlertDialog.Builder(this).setTitle(R.string.multi_add_title).setItems(names, (d, w) -> find(live.get(w))).show();
    }

    private void find(final Sports.Game g) {
        final String name = g.home + " v " + g.away;
        say(getString(R.string.multi_finding, name));
        final android.content.Context app = getApplicationContext();
        new SafeThread(() -> {
            Stremio.Stream pick = null;
            for (AddonEvents.Found f : AddonEvents.forGame(app, g)) {
                for (Stremio.Addon a : Stremio.installed(app)) {
                    if (!a.serves("stream", f.event.type, f.event.id)) continue;
                    try {
                        for (Stremio.Stream s : Stremio.streams(a, f.event.type, f.event.id)) {
                            String txt = s.name + " " + s.title;
                            if (s.url.isEmpty() || txt.contains("🔒") || txt.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(premium|upgrade|external player|\\btip\\b).*")) continue;
                            boolean had = false;
                            for (Tile t : tiles) if (t.url.equals(s.url)) had = true;
                            if (!had) {
                                pick = s;
                                break;
                            }
                        }
                    } catch (java.io.IOException | RuntimeException ignored) {
                    }
                    if (pick != null) break;
                }
                if (pick != null) break;
            }
            final Stremio.Stream got = pick;
            main.post(() -> {
                if (isDestroyed()) return;
                if (got == null) {
                    say(getString(R.string.multi_nothing, name));
                    return;
                }
                if (tiles.size() >= MOST) return;
                for (Tile x : tiles) if (x.label.equals(name)) return;
                Tile t = new Tile(name, got.url, got.headers);
                tiles.add(t);
                if (tiles.size() == 1) sound = 0;
                open(t);
                layout();
            });
        }, "multi-find").start();
    }

    private void say(String s) {
        if (note == null) return;
        note.setText(s);
        note.setVisibility(View.VISIBLE);
        main.removeCallbacks(hide);
        main.postDelayed(hide, 4000);
    }

    private final Runnable hide = () -> {
        if (note != null) note.setVisibility(View.GONE);
    };

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && big >= 0) {
            big = -1;
            layout();
            return true;
        }
        return super.onKeyDown(code, e);
    }
}
