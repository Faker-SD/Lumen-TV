package app.lumen.tv;

import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/**
 * Live TV's right-hand panel, as Vesper's: the channel in focus previewed (muted, after a moment's
 * rest on it) and its guide under it, what's on with how far along, then what follows. OK on the
 * channel previewing goes full screen on the same connection.
 */
final class Peek {
    private final PlayHub hub;
    final LinearLayout view;
    private final FrameLayout box;
    /** A SurfaceView (not a TextureView): the TV composes it itself, so moving down the list stays smooth while it plays. */
    private final SurfaceView tex;
    private final View blank;
    private final ProgressBar spin;
    private final TextView name, now, when, next, msg, playing;
    private final ProgressBar bar;
    private final LinearLayout later;
    private androidx.media3.exoplayer.ExoPlayer pv;
    private M3u.Channel on;
    private String onUrl;
    private final Runnable start = this::startNow;
    private M3u.Channel pending;

    Peek(PlayHub hub) {
        this.hub = hub;
        view = new LinearLayout(hub);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setPadding(0, Ui.dp(16), Ui.dp(28), 0);
        box = new FrameLayout(hub);
        box.setClipToOutline(true);
        box.setBackground(PlayHub.pill(0xFF000000, 14));
        tex = new SurfaceView(hub);
        box.addView(tex, PlayHub.match());
        blank = new View(hub);
        blank.setBackgroundColor(0xFF000000);
        box.addView(blank, PlayHub.match());
        spin = new ProgressBar(hub);
        spin.setVisibility(View.GONE);
        box.addView(spin, new FrameLayout.LayoutParams(Ui.dp(36), Ui.dp(36), Gravity.CENTER));
        msg = Ui.text(hub, 11, Ui.medium, 0xCCFFFFFF);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        box.addView(msg, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        // the channel previewing, named over its picture while the list is on another one
        playing = Ui.text(hub, 11, Ui.bold, 0xFFFFFFFF);
        playing.setSingleLine(true);
        playing.setEllipsize(android.text.TextUtils.TruncateAt.END);
        playing.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3));
        playing.setBackground(PlayHub.pill(0xB3000000, 8));
        playing.setVisibility(View.GONE);
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pl.setMargins(Ui.dp(8), Ui.dp(8), Ui.dp(8), 0);
        box.addView(playing, pl);
        view.addView(box, new LinearLayout.LayoutParams(-1, Ui.dp(200)));
        name = Ui.text(hub, 15, Ui.heavy, PlayHub.INK);
        name.setSingleLine(true);
        view.addView(name, PlayHub.lp(-1, -2, 2, 12, 0, 6));
        now = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        now.setMaxLines(2);
        view.addView(now, PlayHub.lp(-1, -2, 2, 0, 0, 4));
        when = Ui.text(hub, 11, Ui.regular, PlayHub.FAINT);
        view.addView(when, PlayHub.lp(-1, -2, 2, 0, 0, 6));
        bar = new ProgressBar(hub, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        view.addView(bar, PlayHub.lp(-1, Ui.dp(4), 2, 0, 0, 12));
        next = Ui.text(hub, 10.5f, Ui.bold, PlayHub.SOFT);
        next.setText(hub.getString(R.string.peek_next).toUpperCase(java.util.Locale.getDefault()));
        view.addView(next, PlayHub.lp(-1, -2, 2, 0, 0, 6));
        later = new LinearLayout(hub);
        later.setOrientation(LinearLayout.VERTICAL);
        view.addView(later, PlayHub.lp(-1, -2, 2, 0, 0, 0));
        // out of sight (another tab, the full screen, another app): the preview's connection let go
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                stop();
            }
        });
        tex.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                stop();
            }
        });
        show(null);
    }

    /** The channel in focus: its guide at once, its preview after a moment's rest (moving on cancels it). */
    void focus(M3u.Channel ch) {
        show(ch);
        box.removeCallbacks(start);
        // the preview starts on OK only, and stays on while the list moves, till OK on another (owner, 2026-11-28)
        boolean other = pv != null && on != null && ch != on;
        playing.setVisibility(other ? View.VISIBLE : View.GONE);
        if (other) playing.setText("▶  " + Countries.shown(hub, on.name));
    }

    /** OK on a channel not previewing: its preview, muted (OK again: full screen). */
    void preview(M3u.Channel ch) {
        show(ch);
        if (ch == on) return;
        pending = ch;
        startNow();
    }

    /** Whether {@code ch} is the one previewing. */
    boolean previewing(M3u.Channel ch) {
        return ch != null && ch == on && pv != null;
    }

    /** Leaving the channels: no preview. */
    void away() {
        box.removeCallbacks(start);
        pending = null;
        stop();
    }

    /** OK on {@code ch}: when it's the one previewing, its player goes to the full screen with it. */
    boolean handTo(M3u.Channel ch, String url) {
        int st = pv != null ? pv.getPlaybackState() : 0;
        boolean going = st == androidx.media3.common.Player.STATE_READY || st == androidx.media3.common.Player.STATE_BUFFERING;
        if (ch != on || pv == null || !going || pv.getPlayerError() != null) {
            stop();
            return false;
        }
        if (PlayVideo.preview == pv) PlayVideo.preview = null;
        PlayVideo.handOff = pv;
        PlayVideo.handOffUrl = url;
        pv = null;
        on = null;
        blank.setVisibility(View.VISIBLE);
        return true;
    }

    private void startNow() {
        final M3u.Channel ch = pending;
        if (ch == null || !view.isAttachedToWindow() || hub.isDestroyed()) return;
        stop();
        on = ch;
        playing.setVisibility(View.GONE);
        spin.setVisibility(View.VISIBLE);
        msg.setText("");
        try {
            PlayVideo.Item it = PlayHub.channelItems(hub.getApplicationContext(), java.util.Collections.singletonList(ch)).get(0);
            onUrl = it.url;
            final androidx.media3.exoplayer.ExoPlayer p = new androidx.media3.exoplayer.ExoPlayer.Builder(hub, PlayVideo.renderers(hub))
                    .setLoadControl(new androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 20_000, 1_000, 2_000)
                            .setTargetBufferBytes(16 << 20).setPrioritizeTimeOverSizeThresholds(false).build())
                    .build();
            pv = p;
            p.setVideoSurfaceView(tex);
            p.setVolume(0f);
            PlayVideo.preview = p;
            p.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int s) {
                    if (pv != p) return;
                    boolean ready = s == androidx.media3.common.Player.STATE_READY;
                    if (ready) {
                        blank.setVisibility(View.GONE);
                        PlayVideo.wayWorked(hub);
                    }
                    spin.setVisibility(ready ? View.GONE : View.VISIBLE);
                }

                @Override
                public void onPlayerError(androidx.media3.common.PlaybackException e) {
                    if (pv != p) return;
                    spin.setVisibility(View.GONE);
                    String why = Why.words(hub, e);
                    msg.setText(why != null ? why : hub.getString(R.string.game_preview_failed));
                    stop();
                }
            });
            p.setMediaSource(PlayVideo.source(hub.getApplicationContext(), it));
            p.prepare();
            p.setPlayWhenReady(true);
        } catch (RuntimeException e) {
            Trouble.caught("live preview", e);
            stop();
        }
    }

    private void stop() {
        if (PlayVideo.preview == pv) PlayVideo.preview = null;
        androidx.media3.exoplayer.ExoPlayer p = pv;
        pv = null;
        on = null;
        playing.setVisibility(View.GONE);
        blank.setVisibility(View.VISIBLE);
        spin.setVisibility(View.GONE);
        if (p != null) {
            try {
                p.release();
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** The channel's name and guide: what's on, how far along, then what follows. */
    private void show(M3u.Channel ch) {
        later.removeAllViews();
        if (ch == null) {
            name.setText("");
            now.setText(R.string.peek_pick_ok);
            when.setText("");
            bar.setVisibility(View.GONE);
            next.setVisibility(View.GONE);
            return;
        }
        name.setText(Countries.shown(hub, ch.name));
        long t = System.currentTimeMillis();
        List<Guide.Show> l = Guide.shows(ch, t, t + 8 * 3600_000L);
        DateFormat f = android.text.format.DateFormat.getTimeFormat(hub);
        if (l.isEmpty()) {
            now.setText(R.string.peek_no_guide);
            when.setText("");
            bar.setVisibility(View.GONE);
            next.setVisibility(View.GONE);
            return;
        }
        Guide.Show s = l.get(0);
        now.setText(s.title);
        when.setText(f.format(new Date(s.start)) + " – " + f.format(new Date(s.stop)));
        bar.setVisibility(View.VISIBLE);
        bar.setProgress((int) Math.max(0, Math.min(1000, (t - s.start) * 1000 / Math.max(1, s.stop - s.start))));
        next.setVisibility(l.size() > 1 ? View.VISIBLE : View.GONE);
        for (int i = 1; i < Math.min(l.size(), 6); i++) {
            Guide.Show x = l.get(i);
            LinearLayout r = new LinearLayout(hub);
            TextView tm = Ui.text(hub, 11, Ui.bold, PlayHub.SOFT);
            tm.setText(f.format(new Date(x.start)));
            r.addView(tm, new LinearLayout.LayoutParams(Ui.dp(64), -2));
            TextView ti = Ui.text(hub, 11.5f, Ui.medium, PlayHub.INK);
            ti.setSingleLine(true);
            ti.setEllipsize(android.text.TextUtils.TruncateAt.END);
            ti.setText(x.title);
            r.addView(ti, new LinearLayout.LayoutParams(0, -2, 1f));
            later.addView(r, PlayHub.lp(-1, -2, 0, 0, 0, 6));
        }
    }
}
