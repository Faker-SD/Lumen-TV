package app.lumen.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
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
    private static final long SKIP_MS = 10_000, BAR_MS = 4_000;
    /** Vesper's numbers: a still picture this long is a stall; this long without one, and the tries start over. */
    private static final long STALL_MS = 12_000, STABLE_MS = 20_000;
    private static final int LIVE_TRIES = 6, FILM_TRIES = 2;

    static final class Item {
        final String title, url, logo, kicker;
        final Map<String, String> headers;
        final boolean live;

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

    /** What's playing, for Continue watching (a film or an episode; null for a channel), and where it starts. */
    private static Progress.Entry watching;

    /** A film's sources: the first that plays, trying the next when one won't; NONE_PLAYED back when none did. */
    static void startSources(Activity a, List<Item> items, int request) {
        startSources(a, items, request, null);
    }

    /** The same, remembered in Continue watching as {@code what} and opened at its {@code pos}. */
    static void startSources(Activity a, List<Item> items, int request, Progress.Entry what) {
        options = false;
        watching = what;
        queue = items;
        startAt = 0;
        sources = true;
        a.startActivityForResult(new Intent(a, PlayVideo.class), request);
    }

    static void start(Context c, List<Item> items, int at) {
        start(c, items, at, false);
    }

    /** {@code gameOptions}: the list is the ways to watch one game, and Up / Down move between them. */
    static void start(Context c, List<Item> items, int at, boolean gameOptions) {
        options = gameOptions;
        sources = false;
        watching = null;
        queue = items;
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
    private FrameLayout root;
    private SurfaceView surface;
    private LinearLayout bar;
    private TextView kicker, title, status;
    private ImageView logo;
    private Posters art;
    private ExoPlayer player;
    private int at;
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
    private final Runnable hideBar = () -> bar.animate().alpha(0f).setDuration(400).start();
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
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Ui.init(this);
        if (queue == null || queue.isEmpty()) {
            finish();
            return;
        }
        art = new Posters();
        at = startAt;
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
        bar.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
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
        open(true);
        main.postDelayed(watch, 1000);
    }

    private void makePlayer() {
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
        // a few seconds to start, up to a minute ahead: room for an IPTV server's slow moments
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 60_000, 1_500, 3_000)
                .build();
        player = new ExoPlayer.Builder(this, renderers).setLoadControl(load).build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setVideoSurfaceView(surface);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int s) {
                if (s == Player.STATE_BUFFERING) {
                    status.setText(R.string.play_loading);
                } else if (s == Player.STATE_READY) {
                    // Continue watching: back where it was left, once
                    if (!started && watching != null && watching.pos > Progress.MIN_MS && !resumed) {
                        resumed = true;
                        player.seekTo(watching.pos);
                    }
                    started = true;
                    status.setText("");
                    main.removeCallbacks(hideBar);
                    main.postDelayed(hideBar, BAR_MS);
                } else if (s == Player.STATE_ENDED) {
                    // a channel that "ends" dropped: back on it; a film is over
                    if (item().live) retry("ended");
                    else finish();
                }
            }

            @Override
            public void onPlayerError(PlaybackException e) {
                // a live window the player fell behind: straight back to the live edge, not a failure
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition();
                    player.prepare();
                    return;
                }
                Trouble.note("PLAY", "stream error " + e.getErrorCodeName());
                retry(e.getErrorCodeName());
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
        float s = Math.min(sw / videoW, sh / videoH);
        int w = Math.round(videoW * s), h = Math.round(videoH * s);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (lp.width == w && lp.height == h) return;
        lp.width = w;
        lp.height = h;
        lp.gravity = Gravity.CENTER;
        surface.setLayoutParams(lp);
    }

    private Item item() {
        return queue.get(at);
    }

    /** The current item opened from the start ({@code fresh}: a new item, its tries counted from none). */
    private void open(boolean fresh) {
        Item it = item();
        if (fresh) {
            tries = 0;
            showItem(it);
        }
        failed = false;
        started = false;
        status.setText(R.string.play_loading);
        try {
            player.setMediaSource(source(this, it));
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

    /** What ExoPlayer reads {@code it} from: its headers, and its kind when the address tells. Also the game page's preview. */
    static androidx.media3.exoplayer.source.MediaSource source(Context c, Item it) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(PlayNet.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(20_000);
        if (!it.headers.isEmpty()) http.setDefaultRequestProperties(it.headers);
        DefaultMediaSourceFactory sources = new DefaultMediaSourceFactory(new DefaultDataSource.Factory(c, http));
        MediaItem.Builder mi = new MediaItem.Builder().setUri(Uri.parse(it.url));
        String path = Uri.parse(it.url).getPath();
        String low = (path != null ? path : it.url).toLowerCase(Locale.ROOT);
        // addresses without a telling ending: say what they are when the address does
        if (low.endsWith(".m3u8") || low.contains("/hls/") || it.url.toLowerCase(Locale.ROOT).contains("m3u8")) mi.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (low.endsWith(".mpd")) mi.setMimeType(MimeTypes.APPLICATION_MPD);
        return sources.createMediaSource(mi.build());
    }

    /** Opened again after a wait that grows with each try, as Vesper does; past the tries, given up. */
    private void retry(String why) {
        if (failed) return;
        // a film's sources: one retry each, then the next source
        int max = item().live ? LIVE_TRIES : sources ? 1 : FILM_TRIES;
        if (tries >= max) {
            giveUp();
            return;
        }
        tries++;
        status.setText(getString(R.string.play_reconnecting, tries, max));
        showBar(false);
        main.removeCallbacks(tune);
        main.postDelayed(() -> {
            if (!isFinishing()) open(false);
        }, Math.min(8, tries) * 1000L);
    }

    private void giveUp() {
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
        status.setText(getString(R.string.play_cant_here));
        showBar(false);
    }

    /** Once a second: a picture that stopped moving while it should play is a stall; a good run resets the tries. */
    private void check() {
        if (player == null || failed) return;
        long now = SystemClock.uptimeMillis();
        if (now - savedAt > 10_000) {
            savedAt = now;
            remember();
        }
        boolean wants = player.getPlayWhenReady();
        long pos = player.getCurrentPosition();
        if (!wants || player.getPlaybackState() == Player.STATE_IDLE) {
            movedAt = now;
            return;
        }
        if (pos != lastPos) {
            lastPos = pos;
            movedAt = now;
        }
        // a source still not showing anything after its time: as if it failed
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
        kicker.setText(it.live ? (queue.size() > 1 ? (at + 1) + "  ·  " : "") + it.kicker : it.kicker);
        title.setText(it.title);
        logo.setVisibility(it.logo.isEmpty() ? View.GONE : View.VISIBLE);
        art.into(logo, it.logo, Ui.dp(96));
        showBar(true);
    }

    private void showBar(boolean thenHide) {
        main.removeCallbacks(hideBar);
        bar.animate().cancel();
        bar.setAlpha(1f);
        if (thenHide && player != null && player.getPlaybackState() == Player.STATE_READY) main.postDelayed(hideBar, BAR_MS);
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

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        boolean live = item().live;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                if (failed || player == null) {
                    openElsewhere();
                } else if (!live) {
                    player.setPlayWhenReady(!player.getPlayWhenReady());
                    showBar(player.getPlayWhenReady());
                } else {
                    showBar(true);
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                openElsewhere();
                return true;
            // Up and Down only show what's on; the remote's own channel keys change channel
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                // a game's options: the next or the one before, among the ways to watch it only
                if ((options || Prefs.of(this).getBoolean(UPDOWN, false)) && live && queue.size() > 1) step(code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                else showBar(true);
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
                    long to = player.getCurrentPosition() + (back ? -SKIP_MS : SKIP_MS);
                    player.seekTo(Math.max(0, to));
                }
                showBar(true);
                return true;
            default:
                return super.onKeyDown(code, e);
        }
    }

    /** Where a film or an episode is, kept for Continue watching (past its first half minute). */
    private void remember() {
        if (watching == null || player == null || !started || item().live) return;
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        if (pos <= 0 || dur <= 0) return;
        watching.pos = pos;
        watching.dur = dur;
        Progress.save(this, watching);
    }

    @Override
    protected void onStop() {
        remember();
        super.onStop();
        // a stream left behind keeps the network and the decoder busy for nothing
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
        if (art != null) art.release();
        // the queue can be a whole list: let it go with the player
        queue = new ArrayList<>();
    }
}
