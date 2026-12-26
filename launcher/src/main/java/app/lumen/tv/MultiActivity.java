package app.lumen.tv;

import android.app.Activity;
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
    private static final int MOST = 4;
    private static final String STACKED = "multi_stacked";

    private static final class Tile {
        String label, url;
        java.util.Map<String, String> headers;
        /** Its game's other sources, to change to (hold OK → Other sources). */
        final List<PlayVideo.Item> alts = new ArrayList<>();
        /** The add-on title it came from, so its sources can be asked for when none came with it. */
        String type = "", id = "";
        androidx.media3.exoplayer.ExoPlayer player;
        long lastPos = -1, stillSince;
        /** Made once and only moved after: made again, its picture was lost (black or still, the owner, 2026-12-07). */
        FrameLayout view;
        TextView lab;

        Tile(String label, String url, java.util.Map<String, String> headers) {
            this.label = label;
            this.url = url;
            this.headers = headers;
        }
    }

    private final List<Tile> tiles = new ArrayList<>();
    private final List<View> places = new ArrayList<>();
    private int sound = 0, big = -1;
    private FrameLayout root;
    private TextView note, hint;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Handed over by a player's Multi key: that game goes in first (the owner, 2026-12-07). */
    private static Tile handed;

    /** From the player: Multi opens with this game in, + Add a game beside it. */
    static void start(android.app.Activity a, PlayVideo.Item now, List<PlayVideo.Item> alts, String type, String id) {
        String label = now.title.contains("  ·  ") ? now.title.substring(0, now.title.indexOf("  ·  ")) : now.title;
        Tile t = new Tile(label, now.url, now.headers);
        for (PlayVideo.Item x : alts) if (!x.url.isEmpty()) t.alts.add(x);
        t.type = type == null ? "" : type;
        t.id = id == null ? "" : id;
        handed = t;
        a.startActivity(new android.content.Intent(a, MultiActivity.class));
    }

    /** Sent from a phone's Multi (the owner, 2026-12-08): each game its own place, up to four. */
    private static List<Tile> handedMany;

    static void startMany(android.content.Context c, List<PlayVideo.Item> items) {
        List<Tile> l = new ArrayList<>();
        for (PlayVideo.Item x : items) {
            if (l.size() >= MOST) break;
            l.add(new Tile(x.title, x.url, x.headers));
        }
        handedMany = l;
        android.content.Intent i = new android.content.Intent(c, MultiActivity.class);
        if (!(c instanceof android.app.Activity)) i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    /** Opened from Live TV: a place adds a channel (by name, or one carrying a game on now), not an add-on's game. */
    static final String LIVE_EXTRA = "multi_live";
    private boolean live;

    static void startLive(android.app.Activity a) {
        a.startActivity(new android.content.Intent(a, MultiActivity.class).putExtra(LIVE_EXTRA, true));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = getIntent() != null && getIntent().getBooleanExtra(LIVE_EXTRA, false);
        // games playing: the screen stays on, no screensaver over them (the owner, 2026-12-07), as the player has it
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        setContentView(root);
        // the help, small, at the bottom, for a few seconds (the owner, 2026-12-07: it lay over a game's name)
        hint = Ui.text(this, 9.5f, Ui.semibold, 0xCCFFFFFF);
        hint.setText(R.string.multi_hint);
        hint.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
        hint.setBackground(PlayHub.pill(0x99000000, 12));
        FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hl.bottomMargin = Ui.dp(10);
        root.addView(hint, hl);
        main.postDelayed(() -> hint.animate().alpha(0f).setDuration(600), 6000);
        note = Ui.text(this, 13, Ui.bold, 0xFFFFFFFF);
        note.setPadding(Ui.dp(16), Ui.dp(9), Ui.dp(16), Ui.dp(9));
        note.setBackground(PlayHub.pill(0xF21A1C24, 18));
        note.setVisibility(View.GONE);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nl.bottomMargin = Ui.dp(40);
        root.addView(note, nl);
        if (handed != null) {
            Tile t = handed;
            handed = null;
            tiles.add(t);
            open(t);
        }
        if (handedMany != null) {
            for (Tile t : handedMany) {
                tiles.add(t);
                open(t);
            }
            handedMany = null;
        }
        root.post(this::layout);
        main.postDelayed(watch, 2000);
        main.postDelayed(quiet, 3000);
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

    /**
     * The places as the games are: one big, two side by side or one above the other, or two by two. The games'
     * own views are only moved, never made again (that lost their pictures); the empty places are.
     */
    private void layout() {
        int W = root.getWidth(), H = root.getHeight();
        if (W == 0 || H == 0) {
            root.post(this::layout);
            return;
        }
        View had = getCurrentFocus();
        Object focusTag = had == null ? null : had.getTag();
        for (View v : places) root.removeView(v);
        places.clear();
        int n = tiles.size();
        List<int[]> rects = new ArrayList<>();
        boolean stacked = Prefs.of(this).getBoolean(STACKED, false);
        if (big >= 0 && big < n) {
            rects.add(new int[]{0, 0, W, H});
        } else if (n <= 2) {
            if (stacked) {
                rects.add(new int[]{0, 0, W, H / 2});
                rects.add(new int[]{0, H / 2, W, H - H / 2});
            } else {
                rects.add(new int[]{0, 0, W / 2, H});
                rects.add(new int[]{W / 2, 0, W - W / 2, H});
            }
        } else {
            for (int r = 0; r < 2; r++) for (int c = 0; c < 2; c++) rects.add(new int[]{c * W / 2, r * H / 2, W / 2, H / 2});
        }
        int at = 0;
        for (int k = 0; k < n; k++) {
            Tile t = tiles.get(k);
            if (t.view == null) makeView(t);
            boolean shown = big < 0 || big == k;
            int[] r = shown ? rects.get(at++) : new int[]{0, 0, 2, 2};
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(r[2], r[3]);
            lp.leftMargin = r[0];
            lp.topMargin = r[1];
            if (t.view.getParent() == null) root.addView(t.view, 0, lp);
            else t.view.setLayoutParams(lp);
            t.view.setTag(k);
            t.view.setAlpha(shown ? 1f : 0f);
            t.view.setFocusable(shown);
            paint(t, k);
        }
        // the empty places left: + Add a game
        for (; at < rects.size() && big < 0; at++) {
            int[] r = rects.get(at);
            View v = addView(at);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(r[2], r[3]);
            lp.leftMargin = r[0];
            lp.topMargin = r[1];
            root.addView(v, 0, lp);
            places.add(v);
        }
        View f = focusTag == null ? null : root.findViewWithTag(focusTag);
        if (f == null || !f.isFocusable()) f = root.findViewWithTag(0);
        if (f != null) f.requestFocus();
    }

    private void makeView(final Tile t) {
        final FrameLayout v = new FrameLayout(this);
        v.setFocusable(true);
        v.setClickable(true);
        v.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        TextureView tex = new TextureView(this);
        v.addView(tex, new FrameLayout.LayoutParams(-1, -1));
        if (t.player != null) t.player.setVideoTextureView(tex);
        TextView lab = Ui.text(this, 11, Ui.bold, 0xFFFFFFFF);
        lab.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        lab.setBackground(PlayHub.pill(0xB3000000, 8));
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        ll.setMargins(Ui.dp(10), Ui.dp(10), 0, 0);
        v.addView(lab, ll);
        t.view = v;
        t.lab = lab;
        v.setOnFocusChangeListener((x, has) -> paint(t, tiles.indexOf(t)));
        v.setOnClickListener(x -> {
            sound = tiles.indexOf(t);
            volumes();
            for (int k = 0; k < tiles.size(); k++) paint(tiles.get(k), k);
        });
        v.setOnLongClickListener(x -> {
            menu(tiles.indexOf(t));
            return true;
        });
    }

    /**
     * Its edge and its name (the owner, 2026-12-07): orange round the one stood on, nothing round the others; 3 s
     * after the last key, no edge and no names at all, the games alone.
     */
    private void paint(Tile t, int k) {
        if (t.view == null) return;
        GradientDrawable d = new GradientDrawable();
        d.setColor(0x00000000);
        d.setStroke(Ui.dp(3), chrome && t.view.hasFocus() ? Tint.main : 0x00000000);
        t.view.setForeground(d);
        t.lab.setText((k == sound ? "🔊  " : "🔇  ") + t.label);
        t.lab.animate().alpha(chrome ? 1f : 0f).setDuration(250).start();
    }

    private boolean chrome = true;
    private final Runnable quiet = () -> {
        chrome = false;
        for (int k = 0; k < tiles.size(); k++) paint(tiles.get(k), k);
    };

    /** A key: the edge and names back, for 3 s more. */
    private void wake() {
        main.removeCallbacks(quiet);
        main.postDelayed(quiet, 3000);
        if (chrome) return;
        chrome = true;
        for (int k = 0; k < tiles.size(); k++) paint(tiles.get(k), k);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) wake();
        return super.dispatchKeyEvent(e);
    }

    private View addView(int tag) {
        final FrameLayout v = new FrameLayout(this);
        v.setFocusable(true);
        v.setClickable(true);
        v.setTag(tag);
        if (tiles.size() >= MOST) return v;
        TextView t = Ui.text(this, 15, Ui.bold, 0xFFFFFFFF);
        t.setText("⊕  " + getString(live ? R.string.multi_add_channel : R.string.multi_add));
        t.setGravity(Gravity.CENTER);
        v.addView(t, new FrameLayout.LayoutParams(-1, -1));
        v.setBackgroundColor(0xFF111114);
        final Runnable look = () -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(0x00000000);
            d.setStroke(Ui.dp(v.hasFocus() ? 3 : 1), v.hasFocus() ? Tint.main : 0x1FFFFFFF);
            v.setForeground(d);
            t.setTextColor(v.hasFocus() ? Tint.main : 0xFFFFFFFF);
        };
        look.run();
        v.setOnFocusChangeListener((x, has) -> look.run());
        v.setOnClickListener(x -> {
            if (live) addLive();
            else addGame();
        });
        return v;
    }

    // ---- Live TV's Multi: a channel by name, or one carrying a game on now (the owner, 2026-12-21) ----

    private static List<M3u.Channel> allChannels;

    private void withChannels(final Runnable then) {
        if (allChannels != null) {
            then.run();
            return;
        }
        say(getString(R.string.play_loading));
        final android.content.Context app = getApplicationContext();
        new SafeThread(() -> {
            List<M3u.Channel> got = new ArrayList<>();
            for (M3u.Playlist p : M3u.shown(app)) got.addAll(M3u.channels(app, p));
            allChannels = got;
            main.post(() -> {
                if (isFinishing()) return;
                if (note != null) note.setVisibility(View.GONE);
                then.run();
            });
        }, "multi-channels").start();
    }

    private void addLive() {
        TvPicker.show(this, getString(R.string.multi_add_channel), new String[]{getString(R.string.multi_channels), getString(R.string.home_tab_sports)}, 0,
                w -> withChannels(w == 0 ? this::pickChannel : this::pickGameChannel));
    }

    /** Every channel, a box at the top to type a name or a number into. */
    private void pickChannel() {
        final android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Translucent_NoTitleBar);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(18), Ui.dp(14), Ui.dp(18), Ui.dp(12));
        box.setBackground(PlayHub.pill(0xF2141519, 16));
        final android.widget.EditText find = new android.widget.EditText(this);
        find.setHint(R.string.multi_find_channel);
        find.setSingleLine(true);
        find.setTextSize(13);
        find.setTextColor(0xFFFFFFFF);
        find.setHintTextColor(0x88FFFFFF);
        find.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        find.setBackground(PlayHub.pill(0x1FFFFFFF, 16));
        box.addView(find, new LinearLayout.LayoutParams(-1, -2));
        final android.widget.ListView list = new android.widget.ListView(this);
        list.setDivider(null);
        list.setSelector(PlayHub.pill(0x33FFFFFF, 10));
        box.addView(list, PlayHub.lp(-1, Ui.dp(360), 0, 10, 0, 0));
        final List<M3u.Channel> shown = new ArrayList<>();
        if (crestArt == null) crestArt = new Posters();
        // each channel its plain name (Sky Sports F1, not UK - Sky Sports F1) and its country's flag before it
        // (the owner, 2026-12-21)
        final android.widget.ArrayAdapter<String> ad = new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public View getView(int i, View c, android.view.ViewGroup parent) {
                LinearLayout row = c instanceof LinearLayout ? (LinearLayout) c : null;
                if (row == null) {
                    row = new LinearLayout(MultiActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(10), Ui.dp(7));
                    android.widget.ImageView flag = new android.widget.ImageView(MultiActivity.this);
                    flag.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                    flag.setClipToOutline(true);
                    flag.setBackground(PlayHub.pill(0x00000000, 3));
                    row.addView(flag, PlayHub.lp(Ui.dp(24), Ui.dp(16), 0, 0, 12, 0));
                    TextView n = Ui.text(MultiActivity.this, 13, Ui.semibold, 0xFFFFFFFF);
                    n.setSingleLine(true);
                    n.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    row.addView(n, new LinearLayout.LayoutParams(0, -2, 1f));
                }
                M3u.Channel ch = i < shown.size() ? shown.get(i) : null;
                android.widget.ImageView flag = (android.widget.ImageView) row.getChildAt(0);
                TextView n = (TextView) row.getChildAt(1);
                n.setText(ch == null ? "" : Countries.plain(ch.name));
                Countries.Country co = ch == null ? null : Countries.of(ch.group.isEmpty() ? ch.name : ch.group);
                if (co == null && ch != null) co = Countries.of(ch.name);
                crestArt.into(flag, co != null ? co.flagUrl() : "", Ui.dp(48));
                flag.setVisibility(co != null ? View.VISIBLE : View.INVISIBLE);
                return row;
            }
        };
        list.setAdapter(ad);
        final Runnable filter = () -> {
            String q = find.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            shown.clear();
            ad.clear();
            for (M3u.Channel c : allChannels) {
                if (Countries.divider(c.name)) continue;
                if (!q.isEmpty() && !c.name.toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                shown.add(c);
                ad.add(c.name);
                if (shown.size() >= 400) break;
            }
            ad.notifyDataSetChanged();
        };
        find.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence x, int a, int b2, int c) {
            }

            @Override
            public void onTextChanged(CharSequence x, int a, int b2, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable e) {
                main.removeCallbacks(filter);
                main.postDelayed(filter, 300);
            }
        });
        list.setOnItemClickListener((p, v, i, id) -> {
            d.dismiss();
            if (i < shown.size()) putChannel(shown.get(i), shown.get(i).name);
        });
        filter.run();
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(0x99000000);
        outer.addView(box, new FrameLayout.LayoutParams(Ui.dp(520), -2, Gravity.CENTER));
        d.setContentView(outer);
        d.show();
        list.requestFocus();
    }

    /** The games on now, their teams' whole names; one picked: its four best channels to choose from. */
    private void pickGameChannel() {
        gamesNow(on -> {
            if (on.isEmpty()) say(getString(R.string.multi_none_on));
            else gamesOn(on);
        });
    }

    private interface Games {
        void read(List<Sports.Game> on);
    }

    /** Today's games on now, read here, not only what the home screen had at hand (it said none were on while
     * basketball was: the owner, 2026-12-21). */
    private void gamesNow(final Games then) {
        say(getString(R.string.play_loading));
        final boolean[] shown = {false};
        final Games show = on -> {
            if (shown[0] || isFinishing()) return;
            shown[0] = true;
            if (note != null) note.setVisibility(View.GONE);
            then.read(on);
        };
        new SafeThread(() -> {
            final List<Sports.Game> on = new ArrayList<>();
            for (Sports.Game g : Sports.day(0)) if (g.live() && !g.home.isEmpty() && !g.away.isEmpty()) on.add(g);
            main.post(() -> show.read(on));
        }, "multi-games").start();
        // a slow league doesn't hold the list: what was last read, after four seconds
        main.postDelayed(() -> {
            final List<Sports.Game> had = new ArrayList<>();
            for (Sports.Game g : Sports.today()) if (g.live() && !g.home.isEmpty() && !g.away.isEmpty()) had.add(g);
            if (!had.isEmpty()) show.read(had);
        }, 4000);
    }

    private void gamesOn(final List<Sports.Game> on) {
        String[] names = new String[on.size()];
        String[][] crests = new String[on.size()][];
        for (int i = 0; i < names.length; i++) {
            Sports.Game g = on.get(i);
            names[i] = g.away + " vs " + g.home + "   ·   " + g.league;
            crests[i] = new String[]{g.awayLogo, g.homeLogo};
        }
        if (crestArt == null) crestArt = new Posters();
        TvPicker.show(this, getString(R.string.multi_add_title), names, clocks(on), crests, crestArt, -1, -1, w -> {
            final Sports.Game g = on.get(w);
            say(getString(R.string.play_loading));
            new SafeThread(() -> {
                // as the game's page lists them: this game's own first, then the owner's (2026-12-26; they came in the
                // list's order); the whole search only when the quick look finds nothing
                final android.content.Context app = getApplicationContext();
                Sports.pins = Pins.all(app);
                Sports.blocked = Sports.blocked(app);
                Sports.orders.put(g.league, Sports.order(app, g.league));
                final List<M3u.Channel> best = new ArrayList<>();
                List<Sports.Feed> feeds = Sports.feeds(g, Sports.quick(g, allChannels));
                if (feeds.isEmpty()) feeds = Sports.feeds(g, allChannels);
                for (Sports.Feed f : feeds) if (!f.versions.isEmpty()) best.add(f.versions.values().iterator().next());
                main.post(() -> {
                    if (isFinishing()) return;
                    if (note != null) note.setVisibility(View.GONE);
                    if (best.isEmpty()) {
                        say(getString(R.string.multi_no_channel));
                        return;
                    }
                    // the three channels that carry it best, channels only (the owner, 2026-12-21)
                    final List<M3u.Channel> four = new ArrayList<>(best.subList(0, Math.min(3, best.size())));
                    String[] ch = new String[four.size()];
                    for (int i = 0; i < ch.length; i++) ch[i] = Countries.plain(four.get(i).name);
                    TvPicker.show(this, g.away + " vs " + g.home, ch, 0, k -> putChannel(four.get(k), g.away + " vs " + g.home));
                });
            }, "multi-game").start();
        });
    }

    private void putChannel(M3u.Channel c, String label) {
        if (tiles.size() >= MOST) return;
        List<PlayVideo.Item> items = PlayHub.channelItems(getApplicationContext(), java.util.Collections.singletonList(c));
        if (items.isEmpty()) return;
        PlayVideo.Item it = items.get(0);
        Tile t = new Tile(label, it.url, it.headers);
        tiles.add(t);
        if (tiles.size() == 1) sound = 0;
        if (note != null) note.setVisibility(View.GONE);
        open(t);
        layout();
    }

    private void menu(final int k) {
        if (k < 0 || k >= tiles.size()) return;
        final Tile tile = tiles.get(k);
        final boolean stacked = Prefs.of(this).getBoolean(STACKED, false);
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        items.add(getString(R.string.multi_watch));
        acts.add(() -> {
            // its own player, full screen, with its buttons below; Multi closes (its streams let go)
            PlayVideo.Item it = new PlayVideo.Item(tile.label, tile.url, "", "", true, tile.headers);
            finish();
            PlayVideo.start(this, java.util.Collections.singletonList(it), 0);
        });
        // another of its sources, when this one doesn't play (the owner, 2026-12-07)
        if (tile.alts.size() > 1 || !tile.id.isEmpty()) {
            items.add(getString(R.string.multi_sources));
            acts.add(() -> sources(tile));
        }
        items.add(getString(big >= 0 ? R.string.multi_all : R.string.multi_big));
        acts.add(() -> {
            big = big >= 0 ? -1 : tiles.indexOf(tile);
            layout();
        });
        items.add(getString(R.string.multi_reload));
        acts.add(() -> open(tile));
        if (tiles.size() >= 2 && tiles.size() < MOST) {
            items.add(getString(R.string.multi_add));
            acts.add(this::addGame);
        }
        if (tiles.size() <= 2) {
            items.add(getString(stacked ? R.string.multi_side : R.string.multi_stacked));
            acts.add(() -> {
                Prefs.of(this).edit().putBoolean(STACKED, !stacked).apply();
                layout();
            });
        }
        items.add(getString(R.string.multi_out));
        acts.add(() -> {
            int at = tiles.indexOf(tile);
            if (at < 0) return;
            tiles.remove(at);
            if (tile.view != null) root.removeView(tile.view);
            release(tile);
            if (sound >= tiles.size()) sound = 0;
            big = -1;
            volumes();
            layout();
        });
        TvPicker.show(this, tile.label, items.toArray(new String[0]), -1, w -> acts.get(w).run());
    }

    /** Its game's sources: the one picked plays in its place. */
    private void sources(final Tile t) {
        if (t.alts.size() <= 1 && !t.id.isEmpty()) {
            // only the one came with it: its add-ons asked now
            sayLong(getString(R.string.multi_finding, t.label));
            final android.content.Context app = getApplicationContext();
            new SafeThread(() -> {
                // every add-on at once, none waited for past 15 seconds (the owner, 2026-12-08)
                final List<PlayVideo.Item> got = java.util.Collections.synchronizedList(new ArrayList<>());
                java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
                List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
                for (final Stremio.Addon a : Stremio.installed(app)) {
                    if (!a.serves("stream", t.type, t.id)) continue;
                    jobs.add(pool.submit(() -> {
                        try {
                            for (Stremio.Stream s : Stremio.streams(a, t.type, t.id)) if (playable(s)) got.add(item(t.label, s));
                        } catch (java.io.IOException | RuntimeException ignored) {
                        }
                    }));
                }
                long end = android.os.SystemClock.elapsedRealtime() + 15000;
                for (java.util.concurrent.Future<?> j : jobs) {
                    long left = end - android.os.SystemClock.elapsedRealtime();
                    if (left <= 0) break;
                    try {
                        j.get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (Exception ignored) {
                    }
                }
                pool.shutdownNow();
                main.post(() -> {
                    if (isDestroyed()) return;
                    if (note != null) note.setVisibility(View.GONE);
                    if (got.size() <= 1) {
                        say(getString(R.string.multi_no_other));
                        return;
                    }
                    t.alts.clear();
                    synchronized (got) {
                        t.alts.addAll(got);
                    }
                    sources(t);
                });
            }, "multi-sources").start();
            return;
        }
        String[] names = new String[t.alts.size()];
        int now = -1;
        for (int i = 0; i < names.length; i++) {
            PlayVideo.Item s = t.alts.get(i);
            String line = (s.name + "  ·  " + s.desc).replace('\n', ' ').trim();
            names[i] = line.length() > 70 ? line.substring(0, 69) + "…" : line;
            if (s.url.equals(t.url)) now = i;
        }
        TvPicker.show(this, getString(R.string.multi_sources), names, now, w -> {
            PlayVideo.Item s = t.alts.get(w);
            t.url = s.url;
            t.headers = s.headers;
            t.stillSince = android.os.SystemClock.elapsedRealtime();
            open(t);
        });
    }

    /** The games on now; one picked: its add-on's best source not in yet. */
    /** The crests in the list of games to add. */
    private Posters crestArt;

    private void addGame() {
        // read now, not as home last had them: the minute beside each is the one it's in
        gamesNow(on -> {
            final List<Sports.Game> live = new ArrayList<>();
            // a game in already isn't offered again (the owner, 2026-12-07)
            for (Sports.Game g : on) {
                boolean in = false;
                for (Tile t : tiles) if (t.label.equals(g.home + " v " + g.away)) in = true;
                if (!in) live.add(g);
            }
            if (live.isEmpty()) {
                say(getString(R.string.multi_none_on));
                return;
            }
            String[] names = new String[live.size()];
            String[][] crests = new String[live.size()][];
            for (int i = 0; i < names.length; i++) {
                Sports.Game g = live.get(i);
                names[i] = g.home + " v " + g.away + "   ·   " + g.league;
                crests[i] = new String[] {g.homeLogo, g.awayLogo};
            }
            if (crestArt == null) crestArt = new Posters();
            TvPicker.show(this, getString(R.string.multi_add_title), names, clocks(live), crests, crestArt, -1, -1, w -> find(live.get(w)));
        });
    }

    /** Each game's minute ("67'", "HT", "3:12 - 4th"), as the scores give it. */
    private String[] clocks(List<Sports.Game> on) {
        String[] out = new String[on.size()];
        for (int i = 0; i < out.length; i++) out[i] = on.get(i).clock.isEmpty() ? getString(R.string.multi_live) : on.get(i).clock;
        return out;
    }

    /**
     * The game's sources, every event and add-on asked at once (the owner, 2026-12-08: slow, then nothing): the
     * first good one plays the moment it comes in, "Finding" stays up till then, the rest join its other sources,
     * and nothing is waited for past 20 seconds.
     */
    private void find(final Sports.Game g) {
        findIn(g.home + " v " + g.away, g, null);
    }

    /**
     * [g]'s sources, or with [only] set the sources of that one event, picked by hand. When the names find
     * nothing, the add-ons' events are offered to pick it from (the owner, 2026-12-08), each by its name.
     */
    private void findIn(final String name, final Sports.Game g, final AddonEvents.Found only) {
        sayLong(getString(R.string.multi_finding, name));
        final android.content.Context app = getApplicationContext();
        final java.util.Set<String> had = new java.util.HashSet<>();
        for (Tile t : tiles) had.add(t.url);
        final List<PlayVideo.Item> all = java.util.Collections.synchronizedList(new ArrayList<>());
        final Tile[] made = {null};
        new SafeThread(() -> {
            java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(8);
            long end = android.os.SystemClock.elapsedRealtime() + 20000;
            List<java.util.concurrent.Future<?>> jobs = new ArrayList<>();
            final List<AddonEvents.Found> every = only != null ? new ArrayList<>() : AddonEvents.allLive(app, pool, 9000);
            final List<AddonEvents.Found> evs = new ArrayList<>();
            if (only != null) evs.add(only);
            else for (AddonEvents.Found f : every) {
                if (AddonEvents.isGame(AddonEvents.nameOf(f) + " " + f.event.raw.optString("description", ""), g.home, g.away, g.homeShort, g.awayShort)) evs.add(f);
            }
            for (final AddonEvents.Found f : evs) {
                for (final Stremio.Addon a : Stremio.installed(app)) {
                    if (!a.serves("stream", f.event.type, f.event.id)) continue;
                    jobs.add(pool.submit(() -> {
                        try {
                            for (Stremio.Stream s : Stremio.streams(a, f.event.type, f.event.id)) {
                                if (!playable(s)) continue;
                                synchronized (had) {
                                    if (!had.add(s.url)) continue;
                                }
                                final PlayVideo.Item it = item(name, s);
                                all.add(it);
                                // one the add-on says runs under 1 Mbps was its "Stream Interrupted" picture (the
                                // owner's phone, 2026-12-07): passed over while another plays
                                if (!slow(s)) main.post(() -> place(made, name, it, all));
                            }
                        } catch (java.io.IOException | RuntimeException ignored) {
                        }
                    }));
                }
            }
            for (java.util.concurrent.Future<?> j : jobs) {
                long left = end - android.os.SystemClock.elapsedRealtime();
                if (left <= 0) break;
                try {
                    j.get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (Exception ignored) {
                }
            }
            pool.shutdownNow();
            main.post(() -> {
                if (isDestroyed()) return;
                if (made[0] == null) {
                    PlayVideo.Item first;
                    synchronized (all) {
                        first = all.isEmpty() ? null : all.get(0);
                    }
                    if (first == null) {
                        if (only == null && !every.isEmpty()) byHand(name, g, every);
                        else say(getString(R.string.multi_nothing, name));
                        return;
                    }
                    place(made, name, first, all);
                }
                if (made[0] != null) {
                    synchronized (all) {
                        made[0].alts.clear();
                        made[0].alts.addAll(all);
                    }
                }
            });
        }, "multi-find").start();
    }

    /** The add-ons' events by name, to pick the game from when its names didn't find it. */
    private void byHand(final String name, final Sports.Game g, final List<AddonEvents.Found> every) {
        if (note != null) note.setVisibility(View.GONE);
        String[] names = new String[every.size()];
        for (int i = 0; i < names.length; i++) {
            AddonEvents.Found f = every.get(i);
            String n = AddonEvents.nameOf(f) + "   ·   " + f.addon;
            names[i] = n.length() > 90 ? n.substring(0, 89) + "…" : n;
        }
        TvPicker.show(this, getString(R.string.multi_which, name), names, -1, w -> findIn(name, g, every.get(w)));
    }

    /** The first good source found plays; one already in place has the later ones added to its others. */
    private void place(Tile[] made, String name, PlayVideo.Item it, List<PlayVideo.Item> all) {
        if (isDestroyed()) return;
        if (made[0] != null) {
            synchronized (all) {
                made[0].alts.clear();
                made[0].alts.addAll(all);
            }
            return;
        }
        if (tiles.size() >= MOST) return;
        for (Tile x : tiles) if (x.label.equals(name)) return;
        Tile t = new Tile(name, it.url, it.headers);
        synchronized (all) {
            t.alts.addAll(all);
        }
        made[0] = t;
        tiles.add(t);
        if (tiles.size() == 1) sound = 0;
        if (note != null) note.setVisibility(View.GONE);
        open(t);
        layout();
    }

    /** One that can play here: not locked, not a tip or an upgrade notice. */
    private static boolean playable(Stremio.Stream s) {
        String txt = s.name + " " + s.title;
        return !s.url.isEmpty() && !txt.contains("🔒") && !txt.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(premium|upgrade|external player|\\btip\\b).*");
    }

    private static final java.util.regex.Pattern MBPS = java.util.regex.Pattern.compile("([\\d.]+)\\s*Mbps", java.util.regex.Pattern.CASE_INSENSITIVE);

    private static boolean slow(Stremio.Stream s) {
        java.util.regex.Matcher m = MBPS.matcher(s.name + " " + s.title);
        if (!m.find()) return false;
        try {
            return Double.parseDouble(m.group(1)) < 1;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static PlayVideo.Item item(String label, Stremio.Stream s) {
        PlayVideo.Item it = new PlayVideo.Item(label, s.url, "", s.addon, true, s.headers);
        it.addon = s.addon;
        it.name = s.name;
        it.desc = s.title;
        return it;
    }

    private void say(String s) {
        if (note == null) return;
        note.setText(s);
        note.setVisibility(View.VISIBLE);
        main.removeCallbacks(hide);
        main.postDelayed(hide, 4000);
    }

    /** A note that stays up until what it says is done. */
    private void sayLong(String s) {
        if (note == null) return;
        note.setText(s);
        note.setVisibility(View.VISIBLE);
        main.removeCallbacks(hide);
        main.postDelayed(hide, 25000);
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
