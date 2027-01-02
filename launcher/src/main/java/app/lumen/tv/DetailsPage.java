package app.lumen.tv;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A film's or a series' page, the way Vesper shows one: its picture across the screen, its logo
 * (or its name), the year, length and rating, what it's about, then Watch, which plays the first
 * source that works ({@link PlayHub#watch}). Below: seasons and episodes, the cast and the
 * trailers, as far as the add-on tells.
 */
final class DetailsPage {
    private final PlayHub hub;
    private final Stremio.Preview p;
    private final FrameLayout page;
    private final ImageView back, logo;
    private LinearLayout ratings;
    private final TextView name, line, genres, about;
    private final LinearLayout buttons, below;

    DetailsPage(PlayHub hub, Stremio.Preview p) {
        this.hub = hub;
        this.p = p;
        page = new FrameLayout(hub);
        page.setBackgroundColor(0xFF07080C);
        back = new ImageView(hub);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        page.addView(back, PlayHub.match());
        // dark from the left, where the words are, and from the foot, where the rows are
        View left = new View(hub);
        left.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xF507080C, 0xB307080C, 0x0007080C}));
        page.addView(left, PlayHub.match());
        View foot = new View(hub);
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xFF07080C, 0x0007080C}));
        page.addView(foot, new FrameLayout.LayoutParams(-1, Ui.dp(260), Gravity.BOTTOM));
        ScrollView sv = hub.scroller();
        page.addView(sv, PlayHub.match());
        LinearLayout col = new LinearLayout(hub);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(48), Ui.dp(150), Ui.dp(48), Ui.dp(60));
        col.setClipChildren(false);
        sv.addView(col, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        col.addView(words, new LinearLayout.LayoutParams(Ui.dp(430), -2));
        logo = new ImageView(hub);
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        logo.setAdjustViewBounds(true);
        logo.setMaxHeight(Ui.dp(110));
        logo.setVisibility(View.GONE);
        words.addView(logo, new LinearLayout.LayoutParams(Ui.dp(340), -2));
        name = Ui.text(hub, 34, Ui.heavy, PlayHub.INK);
        name.setSingleLine(false);
        name.setMaxLines(2);
        name.setText(p.name);
        words.addView(name);
        logoFirst(col, words);
        // Play right under the name, as Nuvio's (the owner, 2026-12-14: he liked that one better)
        buttons = new LinearLayout(hub);
        words.addView(buttons, PlayHub.lp(-1, -2, 0, 18, 0, 0));
        line = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        line.setText(p.year);
        words.addView(line, PlayHub.lp(-1, -2, 0, 16, 0, 0));
        // its ratings as badges under the year, as Vesper shows them (IMDb's yellow)
        ratings = new LinearLayout(hub);
        ratings.setGravity(Gravity.CENTER_VERTICAL);
        ratings.setClipChildren(false);
        // their line kept from the start when they're coming, so nothing under it moves
        ratings.setMinimumHeight(Ui.dp(20));
        ratings.setVisibility(Mdblist.key(hub).isEmpty() ? View.GONE : View.VISIBLE);
        words.addView(ratings, PlayHub.lp(-2, -2, 0, 8, 0, 0));
        rates(PlayHub.imdbOf(p, p.raw), p.type);
        genres = Ui.text(hub, 12, Ui.medium, PlayHub.SOFT);
        words.addView(genres, PlayHub.lp(-1, -2, 0, 8, 0, 0));
        about = Ui.text(hub, 13, Ui.regular, 0xD9FFFFFF);
        about.setSingleLine(false);
        about.setMaxLines(4);
        about.setLineSpacing(0, 1.25f);
        about.setEllipsize(TextUtils.TruncateAt.END);
        about.setText(p.raw.optString("description", ""));
        words.addView(about, PlayHub.lp(-1, -2, 0, 12, 0, 0));
        // room round them: a round button growing in focus was cut at its edge (owner, 2026-12-01)
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        buttons.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        words.setClipChildren(false);
        words.setClipToPadding(false);
        below = new LinearLayout(hub);
        below.setOrientation(LinearLayout.VERTICAL);
        col.addView(below, PlayHub.lp(-1, -2, 0, 26, 0, 0));
        // the very picture the spotlight showed, at its size (already kept): no other one flashing in as the page
        // opens (the owner, 2026-12-23)
        cardBack = WidePick.of(hub, p);
        if (!cardBack.isEmpty()) picture(cardBack);
        // an old title's small picture: a larger one over it once found (the owner, 2027-01-02)
        back.postDelayed(() -> {
            if (back.isAttachedToWindow()) WidePick.ask(hub.getApplicationContext(), p, url -> {
                final int full = Math.max(hub.heroWidth(), Math.min(1920, hub.getResources().getDisplayMetrics().widthPixels));
                if (back.isAttachedToWindow()) hub.art.into(back, Posters.bestFor(url, full), full, true);
            });
        }, 1200);
        // a film's cast starts below the screen's foot: the page opens on its picture and words alone (the owner,
        // 2026-12-23)
        if (!"series".equals(p.type)) words.setMinimumHeight(hub.getResources().getDisplayMetrics().heightPixels - col.getPaddingTop() - Ui.dp(40));
        // the trailer the card was playing goes on here, over the picture, as it was (sound and all)
        if (PlayHub.carried != null && p.id.equals(PlayHub.carriedId)) {
            trailer = PlayHub.carried;
            PlayHub.carried = null;
            PlayHub.carriedId = null;
            trailerOnce = true;
            android.view.TextureView tv = new android.view.TextureView(hub);
            page.addView(tv, 1, PlayHub.match());
            tvView = tv;
            trailer.setVideoTextureView(tv);
            trailer.setPlayWhenReady(true);
            // at its end the title's picture and its page come back (the owner, 2026-12-26)
            final androidx.media3.exoplayer.ExoPlayer mine = trailer;
            mine.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    if (state == androidx.media3.common.Player.STATE_ENDED && trailer == mine) trailerFull(false);
                }

                @Override
                public void onVideoSizeChanged(androidx.media3.common.VideoSize z) {
                    PlayHub.shape(tv, z, false);
                }
            });
            PlayHub.shape(tv, trailer.getVideoSize(), false);
            PlayVideo.preview = trailer;
            HomeKeys.trailer(hub, true);
            // it opens on the trailer, full screen, going on; Back shows the page (the owner, 2026-12-03)
            page.post(() -> trailerFull(true));
        }
        shade = new View[]{left, foot, sv};
        scroll = sv;
        page.getViewTreeObserver().addOnWindowFocusChangeListener(has -> {
            // a film opened from here, or home: its trailer's decoder and its sound let go at once
            if (has) return;
            trailerOnce = true;
            if (trailerShown) trailerFull(false);
            else dropTrailer();
        });
        page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                trailerOnce = true;
                if (trailer == null) return;
                letTrailerGo();
                hub.pageBack = null;
            }
        });
        // Watch is there from the start: a film plays even before its details have come
        final Progress.Entry was = Progress.of(hub, p.id);
        // and its sources asked as the page opens, so Watch has them
        if (!p.type.equals("series")) hub.soon(p.type, was != null ? was.videoId : p.id);
        else if (was != null && !Progress.finished(was)) hub.soon(was.type, was.videoId);
        if (!p.type.equals("series")) buttons.addView(primary(was != null
                ? hub.getString(R.string.cw_resume)
                : hub.getString(R.string.play_watch_now), () -> hub.watch(was != null ? was : entry(p.type, p.id, p.name, "", p.poster))));
        load();
    }

    View view() {
        return page;
    }

    /** The card's trailer, playing on behind the page; null when none came. */
    private androidx.media3.exoplayer.ExoPlayer trailer;
    /** What lies over the trailer: faded away for it alone, full screen. */
    private View[] shade;
    private View fullCatch;

    private void letTrailerGo() {
        androidx.media3.exoplayer.ExoPlayer t = trailer;
        trailer = null;
        if (t == null) return;
        if (PlayVideo.preview == t) PlayVideo.preview = null;
        HomeKeys.trailer(hub, false);
        try {
            t.release();
        } catch (RuntimeException ignored) {
        }
    }

    // ---- the trailer alone, full screen ----------------------------------------------------------------
    //
    // The page left alone some seconds: its words go, its logo goes down into the corner, small, the picture goes dark
    // and the trailer plays with its sound (the owner's film, 2026-12-28). Back, or its end, puts the page back, and it
    // doesn't start by itself again there. One carried on from a card (2026-12-03) looks the same.

    private android.view.TextureView tvView;
    private ScrollView scroll;
    /** It has played, or something was opened from here: never by itself again on this page. */
    private boolean trailerOnce;
    private boolean trailerReady, trailerShown, trailerSharp;
    private String trailerYt, trailerUrl;
    /** 0 the sharpest, 1 at 1080p, 2 the light one. */
    private int trailerStep;
    private long calmAt;
    /** The logo on its way down and back, over everything, and what Back does, under it. */
    private View downLogo;
    private TextView downHint;

    /** Its trailer found and got ready while the page rests; it plays once the remote has been still for long enough. */
    private void trailerSoon(final Stremio.Meta m) {
        final int wait = Prefs.of(hub).getInt(PlayHub.PAGE_TRAILER, PlayHub.PAGE_TRAILER_DEFAULT);
        if (wait <= 0 || trailerOnce || trailer != null || m == null) return;
        calmAt = android.os.SystemClock.uptimeMillis();
        page.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> calmAt = android.os.SystemClock.uptimeMillis());
        page.postDelayed(() -> {
            if (trailerOnce || !page.isAttachedToWindow()) return;
            final android.content.Context app = hub.getApplicationContext();
            hub.net.execute(() -> {
                final String[] t = PlayHub.trailerLink(app, m.raw, p.type, p.id, () -> trailerOnce, true);
                hub.main.post(() -> {
                    if (t[1] == null || trailerOnce || trailer != null || !page.isAttachedToWindow()) return;
                    trailerYt = t[0];
                    trailerUrl = t[1];
                    final long since = android.os.SystemClock.uptimeMillis();
                    page.post(new Runnable() {
                        private boolean said;

                        @Override
                        public void run() {
                            if (trailerOnce || trailerShown || !page.isAttachedToWindow()) return;
                            long now = android.os.SystemClock.uptimeMillis();
                            if (!page.hasWindowFocus() || !page.isShown() || hub.loading() || scroll.getScrollY() > Ui.dp(20)) calmAt = now;
                            if (trailer == null && now - calmAt >= wait - 2500) readyTrailer(0);
                            if (trailer != null && trailerReady && now - calmAt >= wait) trailerFull(true);
                            else {
                                if (!said && now - since > 15_000) {
                                    said = true;
                                    Trouble.note("TRAILER", "still waiting: focus " + page.hasWindowFocus() + ", shown " + page.isShown() + ", loading " + hub.loading()
                                            + ", scrolled " + scroll.getScrollY() + ", still for " + (now - calmAt) + " ms, player " + (trailer == null ? "none" : trailerReady ? "ready" : "not ready"));
                                }
                                page.postDelayed(this, 300);
                            }
                        }
                    });
                });
            });
        }, 900);
    }

    /** The trailer button: the same, at once; YouTube's own app only when Lumen can't get it. */
    private void trailerNow(final Stremio.Meta m, final String yt) {
        if (trailerShown) return;
        // the last one still on its way out
        if (tvView == null) letTrailerGo();
        if (trailerUrl != null) {
            if (trailer == null) readyTrailer(0);
            trailerFull(true);
            return;
        }
        final android.content.Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            final String[] t = PlayHub.trailerLink(app, m.raw, p.type, p.id, () -> false, true);
            hub.main.post(() -> {
                if (!page.isAttachedToWindow() || trailerShown) return;
                if (t[1] == null) {
                    hub.notice(hub.getString(R.string.trailer_opening));
                    hub.openUri("https://www.youtube.com/watch?v=" + yt);
                    return;
                }
                trailerYt = t[0];
                trailerUrl = t[1];
                if (trailer == null) readyTrailer(0);
                trailerFull(true);
            });
        });
    }

    /** Its player made, out of sight, stopped at {@code from}. */
    private void readyTrailer(final long from) {
        final boolean again = tvView != null;
        try {
            final android.view.TextureView tv = again ? tvView : new android.view.TextureView(hub);
            if (!again) {
                tv.setAlpha(0f);
                page.addView(tv, 1, PlayHub.match());
                tvView = tv;
            }
            // the sharpest here, where it's the whole screen; when that stalls 1080p, then the light one
            if (!again) trailerStep = Perf.lowEnd(hub) ? 2 : 0;
            String big = trailerStep == 0 ? Trailers.sharpUrl(trailerYt) : null;
            if (big == null && trailerStep <= 1) {
                trailerStep = 1;
                big = Trailers.largeUrl(trailerYt);
            }
            trailerSharp = big != null;
            trailerReady = false;
            final String url = big != null ? big : trailerUrl, snd = Trailers.soundUrl(trailerYt);
            final androidx.media3.exoplayer.ExoPlayer x = PlayHub.peekPlayer(hub);
            trailer = x;
            x.setVideoTextureView(tv);
            x.setVolume(1f);
            // whole, as it was made, its black bands too: zoomed past them it grew as it played, and lost its sides
            // (the owner, 2026-12-28)
            x.addListener(new androidx.media3.common.Player.Listener() {
                @Override
                public void onVideoSizeChanged(androidx.media3.common.VideoSize z) {
                    PlayHub.shape(tv, z, false);
                }

                @Override
                public void onPlaybackStateChanged(int state) {
                    if (trailer != x) return;
                    if (state == androidx.media3.common.Player.STATE_READY) {
                        trailerReady = true;
                        if (trailerShown) rollTrailer();
                    } else if (state == androidx.media3.common.Player.STATE_ENDED) trailerFull(false);
                    else if (state == androidx.media3.common.Player.STATE_BUFFERING && trailerSharp) page.postDelayed(() -> {
                        if (trailer == x && trailerShown && x.getPlaybackState() == androidx.media3.common.Player.STATE_BUFFERING) lighter(x);
                    }, 3500);
                }

                @Override
                public void onPlayerError(androidx.media3.common.PlaybackException e) {
                    if (trailer != x) return;
                    Throwable t = e.getCause();
                    String why = e.getErrorCodeName() + (t instanceof androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
                            ? " " + ((androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) t).responseCode : "");
                    page.post(() -> trailerFailed(x, why));
                }
            });
            // not begun after some seconds: another way, not nothing (the owner waited 20 s, 2026-12-28)
            page.postDelayed(() -> {
                if (trailer == x && !trailerReady) trailerFailed(x, "nothing after 6 s, state " + x.getPlaybackState() + ", " + x.getTotalBufferedDuration() + " ms in");
            }, 6000);
            androidx.media3.exoplayer.source.MediaSource src = PlayVideo.source(hub, new PlayVideo.Item(p.name, url, "", "", false, Trailers.headers(url)));
            if (snd != null) src = new androidx.media3.exoplayer.source.MergingMediaSource(src, PlayVideo.source(hub, new PlayVideo.Item(p.name, snd, "", "", false, Trailers.headers(snd))));
            x.setMediaSource(src, from);
            x.setPlayWhenReady(false);
            x.prepare();
        } catch (RuntimeException | LinkageError e) {
            Trouble.caught("page trailer", e);
            trailerOnce = true;
            dropTrailer();
        }
    }

    /** It didn't play: read whole instead of in pieces, then the lighter ones, then the page as it is. */
    private void trailerFailed(androidx.media3.exoplayer.ExoPlayer x, String why) {
        if (trailer != x) return;
        Trouble.note("TRAILER", "didn't play, step " + trailerStep + (Pieces.off ? ", whole" : ", in pieces") + ": " + why);
        if (!Pieces.off) {
            Pieces.off = true;
            long at = Math.max(0, x.getCurrentPosition());
            letTrailerGo();
            readyTrailer(at);
        } else if (trailerSharp) lighter(x);
        else if (trailerShown) trailerFull(false);
        else {
            trailerOnce = true;
            dropTrailer();
        }
    }

    /** From the 1080p one to the lighter, where it was. */
    private void lighter(androidx.media3.exoplayer.ExoPlayer x) {
        long at = Math.max(0, x.getCurrentPosition());
        String had = trailerStep == 0 ? Trailers.sharpUrl(trailerYt) : null;
        // the same one again is no lighter
        trailerStep = trailerStep == 0 && !java.util.Objects.equals(had, Trailers.largeUrl(trailerYt)) ? 1 : 2;
        Trouble.note("TRAILER", "stalled: step " + trailerStep);
        letTrailerGo();
        readyTrailer(at);
    }

    private void rollTrailer() {
        final android.view.TextureView tv = tvView;
        if (trailer == null || tv == null || !trailerDark) return;
        trailer.setPlayWhenReady(true);
        tv.animate().alpha(1f).setDuration(350).start();
    }

    private boolean trailerDark;

    /** The player and its picture gone, nothing of the page touched. */
    private void dropTrailer() {
        letTrailerGo();
        if (tvView != null) page.removeView(tvView);
        tvView = null;
        trailerReady = false;
    }

    /** The page's words away and its trailer alone; or, false, the page back and the trailer over for good. */
    private void trailerFull(boolean on) {
        if (on == trailerShown) return;
        trailerShown = on;
        if (on) {
            trailerOnce = true;
            for (View v : shade) v.animate().alpha(0f).setStartDelay(0).setDuration(300).start();
            logoDown();
            if (fullCatch == null) {
                fullCatch = new View(hub);
                fullCatch.setFocusable(true);
                fullCatch.setOnKeyListener((v, code, e) -> {
                    boolean leave = code == android.view.KeyEvent.KEYCODE_BACK || code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER;
                    // the arrows stay here: what's under is out of sight
                    if (!leave) return code >= android.view.KeyEvent.KEYCODE_DPAD_UP && code <= android.view.KeyEvent.KEYCODE_DPAD_RIGHT;
                    // the press that opened it (its button's OK) is let go here: only one that began here leaves
                    if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) catchDown = true;
                    else if (catchDown) trailerFull(false);
                    return true;
                });
                page.addView(fullCatch, PlayHub.match());
            }
            catchDown = false;
            fullCatch.setVisibility(View.VISIBLE);
            fullCatch.requestFocus();
            // inside home, Back reaches the hub first: it asks here
            hub.pageBack = () -> {
                if (!trailerShown || !page.isAttachedToWindow()) return false;
                trailerFull(false);
                return true;
            };
            // one carried on from its card is playing already
            if (tvView != null && tvView.getAlpha() == 1f && trailer != null && trailer.getPlayWhenReady()) {
                // dark over and under a wide one, not the title's picture
                back.animate().alpha(0f).setStartDelay(0).setDuration(300).start();
                return;
            }
            back.animate().alpha(0f).setStartDelay(650).setDuration(450).withEndAction(() -> {
                if (!trailerShown) return;
                trailerDark = true;
                if (trailerReady) rollTrailer();
            }).start();
            return;
        }
        hub.pageBack = null;
        trailerDark = false;
        final android.view.TextureView tv = tvView;
        final androidx.media3.exoplayer.ExoPlayer x = trailer;
        if (x != null) x.setPlayWhenReady(false);
        back.animate().cancel();
        back.setAlpha(1f);
        if (tv != null) {
            tv.animate().alpha(0f).setStartDelay(0).setDuration(300).start();
            tv.postDelayed(() -> {
                if (trailer == x) letTrailerGo();
                page.removeView(tv);
            }, 320);
            tvView = null;
        }
        for (View v : shade) v.animate().alpha(1f).setStartDelay(220).setDuration(300).start();
        logoUp();
        if (fullCatch != null) fullCatch.setVisibility(View.GONE);
        if (buttons.getChildCount() > 0) buttons.getChildAt(0).requestFocus();
    }

    private boolean catchDown;

    /** The title's logo (its name in letters without one) from its place down into the corner, small. */
    private void logoDown() {
        if (downLogo != null) page.removeView(downLogo);
        final boolean pic = logo.getVisibility() == View.VISIBLE && logo.getDrawable() instanceof android.graphics.drawable.BitmapDrawable;
        final View from = pic ? logo : name;
        if (from.getWidth() <= 0 || page.getHeight() <= 0) return;
        final View v;
        if (pic) {
            ImageView i = new ImageView(hub);
            i.setScaleType(ImageView.ScaleType.FIT_START);
            i.setImageBitmap(((android.graphics.drawable.BitmapDrawable) logo.getDrawable()).getBitmap());
            v = i;
        } else {
            TextView t = Ui.text(hub, 34, Ui.heavy, PlayHub.INK);
            t.setSingleLine(false);
            t.setMaxLines(2);
            t.setText(name.getText());
            v = t;
        }
        int[] a = new int[2], o = new int[2];
        from.getLocationOnScreen(a);
        page.getLocationOnScreen(o);
        final int w = from.getWidth(), h = from.getHeight(), x0 = a[0] - o[0], y0 = a[1] - o[1];
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(w, h);
        l.leftMargin = x0;
        l.topMargin = y0;
        page.addView(v, l);
        downLogo = v;
        v.setPivotX(0f);
        v.setPivotY(0f);
        final float k = Math.min(1f, Math.min(Ui.dpf(140) / w, Ui.dpf(48) / h));
        v.animate().scaleX(k).scaleY(k).translationX(Ui.dp(48) - x0).translationY(page.getHeight() - Ui.dp(72) - h * k - y0)
                .setStartDelay(180).setDuration(650).setInterpolator(Ui.EMPHASIZED).start();
        if (downHint == null) {
            downHint = Ui.text(hub, 11.5f, Ui.medium, 0xE6FFFFFF);
            downHint.setText(R.string.trailer_leave);
            downHint.setShadowLayer(Ui.dpf(5), 0, 0, 0xCC000000);
            FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            hl.setMargins(Ui.dp(48), 0, 0, Ui.dp(44));
            page.addView(downHint, hl);
        }
        downHint.animate().cancel();
        downHint.setAlpha(0f);
        downHint.animate().alpha(1f).setStartDelay(600).setDuration(300).start();
    }

    private void logoUp() {
        if (downHint != null) downHint.animate().alpha(0f).setStartDelay(0).setDuration(150).start();
        final View v = downLogo;
        if (v == null) return;
        v.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).setStartDelay(0).setDuration(500).setInterpolator(Ui.EMPHASIZED).withEndAction(() -> {
            page.removeView(v);
            if (downLogo == v) downLogo = null;
        }).start();
    }

    /**
     * Play: a white pill as Nuvio's, as wide as its word (Resume a little longer), orange with white words in focus
     * (the owner, 2026-12-14).
     */
    private TextView primary(String text, Runnable go) {
        TextView b = hub.button("▶   " + text, false, () -> {
            // its trailer's decoder let go first: some TVs have only one
            trailerOnce = true;
            if (!trailerShown) dropTrailer();
            go.run();
        });
        b.setTypeface(Ui.medium);
        b.setTextSize(15);
        b.setPadding(Ui.dp(24), Ui.dp(11), Ui.dp(30), Ui.dp(11));
        b.setBackground(PlayHub.pill(0xFFF2F2F5, 28));
        b.setTextColor(0xFF15161A);
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(PlayHub.pill(has ? Tint.fill() : 0xFFF2F2F5, 28));
            b.setTextColor(has ? 0xFFFFFFFF : 0xFF15161A);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
        return b;
    }

    // ---- its logo from the first moment (the owner, 2026-12-28: plain letters came first, and the logo elsewhere) ----

    /** A logo is on its way: its name in letters waits a little for it. */
    private boolean logoLate;
    private String detailsLogo = "";

    private void logoFirst(final LinearLayout col, final LinearLayout words) {
        if (PlayHub.logoPic != null && p.id.equals(PlayHub.logoId)) {
            // the spotlight's own, exactly as it was on the screen
            final int[] at = PlayHub.logoAt;
            logo.setAdjustViewBounds(false);
            logo.setMaxHeight(Integer.MAX_VALUE);
            logo.setLayoutParams(new LinearLayout.LayoutParams(at[2], at[3]));
            logo.setImageBitmap(PlayHub.logoPic);
            logo.setVisibility(View.VISIBLE);
            name.setVisibility(View.GONE);
            PlayHub.logoPic = null;
            PlayHub.logoId = null;
            col.setPadding(col.getPaddingLeft(), Math.max(0, at[1]), col.getPaddingRight(), col.getPaddingBottom());
            // measured once it's laid out, before it's first drawn: whatever is above or beside the page is made up for
            page.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (logo.getWidth() == 0) return true;
                    if (page.getViewTreeObserver().isAlive()) page.getViewTreeObserver().removeOnPreDrawListener(this);
                    int[] now = new int[2];
                    logo.getLocationOnScreen(now);
                    int dx = at[0] - now[0], dy = at[1] - now[1];
                    if (dx == 0 && dy == 0) return true;
                    logo.setTranslationX(dx);
                    col.setPadding(col.getPaddingLeft(), Math.max(0, col.getPaddingTop() + dy), col.getPaddingRight(), col.getPaddingBottom());
                    return false;
                }
            });
            return;
        }
        String url = p.raw.optString("logo");
        if (url.isEmpty()) return;
        logoLate = true;
        logo.setVisibility(View.VISIBLE);
        name.setVisibility(View.INVISIBLE);
        logo.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (logo.getDrawable() == null) return;
            name.setVisibility(View.GONE);
            trimLogo();
        });
        hub.art.into(logo, url, Ui.dp(700));
        // none came: the name in letters
        name.postDelayed(() -> {
            logoLate = false;
            if (logo.getDrawable() != null) return;
            name.setVisibility(View.VISIBLE);
            if (!detailsLogo.isEmpty() && !detailsLogo.equals(url)) hub.art.into(logo, detailsLogo, Ui.dp(340));
        }, 1500);
    }

    // ---- the picture behind the page: black till it's here, then risen into, and never the poster stretched over the
    //      screen while the right one comes (the owner's film, 2026-12-28) ----------------------------------------

    /** The card's picture; the details' own, null till they've come. */
    private String cardBack = "", detailsBack;
    private boolean cardFailed, posterLast;

    /** {@code url} behind the page, the quick one first and the same one at its sharpest a moment later over it. */
    private void picture(String url) {
        final int wide = hub.heroWidth();
        final String quick = Posters.quickest(url), best = Posters.bestFor(url, wide);
        final String seen = hub.art.kept(best, wide) ? best : quick;
        hub.art.rise(back, seen, wide, () -> {
            if (url.equals(cardBack)) cardFailed = true;
            if (detailsBack != null) next();
        });
        // then the same one at the whole screen's width: the spotlight keeps to 1280 on a TV with little memory, and the
        // page looked softer than it had (the owner, 2026-12-28); one picture alone, read off the main thread
        final int full = Math.max(wide, Math.min(1920, hub.getResources().getDisplayMetrics().widthPixels));
        final String sharp = Posters.bestFor(url, full);
        if (!seen.equals(sharp) || full != wide) back.postDelayed(() -> {
            if ((seen + "@" + wide).equals(back.getTag()) && back.isAttachedToWindow()) hub.art.into(back, sharp, full, true);
        }, 600);
    }

    /** The details' picture; the poster only for a title with no other picture at all. */
    private void next() {
        String d = detailsBack;
        detailsBack = "";
        if (!d.isEmpty() && !d.equals(cardBack)) picture(d);
        else if (!posterLast && !p.poster.isEmpty()) {
            posterLast = true;
            hub.art.rise(back, PlayHub.sharper(p.poster), Ui.dp(320), null);
        }
    }

    private void load() {
        final Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            final Stremio.Meta m = Stremio.meta(Stremio.installed(app), p.type, p.id);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                fill(m);
            });
        });
    }

    private void fill(Stremio.Meta m) {
        final String title = m != null ? m.name : p.name;
        final String poster = m != null && !m.poster.isEmpty() ? m.poster : p.poster;
        // the card's own picture stays (the spotlight's); the add-on's only when the card had none, or it never came
        detailsBack = m != null ? m.background : "";
        if (cardBack.isEmpty() || cardFailed) next();
        if (m != null) {
            name.setText(m.name);
            // the film's picture behind the player's Loading (owner, 2026-11-29)
            PlayVideo.cover = !m.background.isEmpty() ? m.background : m.poster;
            PlayVideo.coverId = m.id;
            PlayVideo.coverLogo = m.logo;
            PlayVideo.coverName = m.name;
            PlayVideo.coverRating = m.raw.optString("imdbRating", "");
            // the logo already there stays: the same one read again would blink, another would jump
            detailsLogo = m.logo;
            if (!m.logo.isEmpty() && !logoLate && logo.getDrawable() == null) {
                logo.setVisibility(View.VISIBLE);
                hub.art.into(logo, m.logo, Ui.dp(340));
                // the name stays until the logo has come, and comes back if it never does
                logo.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    name.setVisibility(logo.getDrawable() != null ? View.GONE : View.VISIBLE);
                    trimLogo();
                });
            }
            List<String> bits = new ArrayList<>();
            for (String s : new String[]{m.year, m.runtime}) if (!s.isEmpty()) bits.add(s);
            Map<String, String> own = new java.util.LinkedHashMap<>();
            if (!m.rating.isEmpty()) own.put("IMDb", m.rating);
            if (!m.raw.optString("tmdbRating", "").isEmpty()) own.put("TMDB", m.raw.optString("tmdbRating"));
            // the rest from MDBList with the owner's key, as on the phone: TMDB, RT, Popcorn, Metacritic, Letterboxd; its
            // IMDb and TMDB too when they come together
            String rid = m.raw.optString("imdb_id", m.id);
            if (!rates(rid, m.type)) rate(own);
            else {
                // not kept waiting long: the add-on's own first, the rest after them
                ownRates = own;
                page.postDelayed(() -> {
                    if (ratesComing) rate(ownRates);
                }, 150);
            }
            line.setText(TextUtils.join("   ·   ", bits));
            String director = names(m.raw.optJSONArray("director"), 2);
            genres.setText(m.genres + (director.isEmpty() ? "" : (m.genres.isEmpty() ? "" : "   ·   ") + hub.getString(R.string.play_director, director)));
            if (!m.description.isEmpty()) about.setText(m.description);
        }
        trailerSoon(m);
        boolean series = m != null && !m.videos.isEmpty() && !p.type.equals("movie");
        View first = buttons.getChildCount() > 0 ? buttons.getChildAt(0) : null;
        if (series) {
            // the one after the last watched (Friends at S6 E8 offered S1 E1), else the first
            final Stremio.Video after = Seen.next(hub, m);
            final Stremio.Video next = after != null ? after : firstEpisode(m);
            final Progress.Entry left = Progress.of(hub, p.id);
            if (left == null || !left.type.equals(m.type) || Progress.finished(left)) hub.soon(m.type, next.id);
            View w = left != null && left.type.equals(m.type) && !Progress.finished(left)
                    ? primary(hub.getString(R.string.cw_resume) + "  " + left.what, () -> hub.watch(left))
                    : primary(hub.getString(R.string.play_watch_episode, next.season, next.episode), () -> hub.watch(entry(m.type, next.id, title, "S" + next.season + " E" + next.episode, poster)));
            buttons.addView(w, 0);
            first = w;
        }
        // the sources to choose from by hand, and the same title in Stremio or Nuvio
        // round buttons after Play, as Vesper's: the sources, the trailer, done with it
        // Watch and Save only (owner, 2026-12-01): the trailers are below, and Watch finds the source itself
        final ImageView[] saveB = new ImageView[1];
        saveB[0] = round(Shelves.saved(hub, p.id) ? R.drawable.ic_star_filled : R.drawable.ic_star,
                hub.getString(R.string.lib_save), () -> {
                    boolean on = !Shelves.saved(hub, p.id);
                    try {
                        JSONObject item = new JSONObject().put("id", p.id).put("type", p.type).put("name", title).put("poster", poster);
                        if (m != null) {
                            if (!m.raw.optString("background").isEmpty()) item.put("background", m.raw.optString("background"));
                            if (!m.raw.optString("releaseInfo").isEmpty()) item.put("releaseInfo", m.raw.optString("releaseInfo"));
                            if (!m.raw.optString("imdbRating").isEmpty()) item.put("imdbRating", m.raw.optString("imdbRating"));
                        }
                        Shelves.save(hub, item, on);
                        ShelfRules.bookmark(hub, p.id, on);
                    } catch (org.json.JSONException ignored) {
                        return;
                    }
                    saveB[0].setImageResource(on ? R.drawable.ic_star_filled : R.drawable.ic_star);
                    saveB[0].setTag(on);
                    hub.notice(hub.getString(on ? R.string.lib_saved : R.string.lib_unsaved));
                    if (!saveB[0].hasFocus()) saveB[0].setColorFilter(on ? 0xFFF5C518 : 0xFFFFFFFF);
                });
        saveB[0].setTag(Shelves.saved(hub, p.id));
        // held: which of the Library's lists it's on
        saveB[0].setOnLongClickListener(v -> {
            LibraryPage.move(hub, p.id, p.type, title, poster, null);
            return true;
        });
        if (Shelves.saved(hub, p.id)) saveB[0].setColorFilter(0xFFF5C518);
        // watched or not, as Nuvio's eye (owner, 2026-12-01): a film marked by hand
        if (!series) {
            final ImageView[] eye = new ImageView[1];
            eye[0] = round(Seen.done(Seen.of(hub, p.id)) ? R.drawable.ic_eye : R.drawable.ic_eye_off, "", () -> {
                boolean on = !Seen.done(Seen.of(hub, p.id));
                Seen.mark(hub, p.id, p.id, on);
                if (on) Progress.forget(hub, p.id);
                eye[0].setImageResource(on ? R.drawable.ic_eye : R.drawable.ic_eye_off);
                hub.notice(hub.getString(on ? R.string.ep_mark_watched : R.string.ep_mark_unwatched));
            });
        }
        // the trailer, as Nuvio's third button
        final String yt = m != null ? firstTrailer(m.raw) : null;
        if (yt != null) round(R.drawable.mi_play_circle, "", () -> {
            if (m != null) trailerNow(m, yt);
        });
        // add-ons off: the IPTV's other versions of it (languages, 4K) to pick (the owner, 2026-12-23)
        if (IptvVod.addonsOff(hub) && !IptvVod.is(p.id) && (!series || Progress.of(hub, p.id) != null)) round(R.drawable.mi_language, hub.getString(R.string.iptv_versions),
                () -> {
                    // where it was left (a series' episode), or the film itself
                    Progress.Entry at = Progress.of(hub, p.id);
                    hub.iptvVersions(at != null ? at : entry(p.type, p.id, title, "", poster));
                });
        // kept on the TV to watch later, as Vesper's Download
        if (!series && Downloads.ON_THIS_DEVICE) round(R.drawable.mi_download, hub.getString(R.string.dl_button), () -> hub.download(entry(p.type, p.id, title, "", poster)));
        if (Progress.of(hub, p.id) != null) round(R.drawable.mi_check, hub.getString(R.string.cw_remove), () -> {
            Progress.forget(hub, p.id);
            hub.notice(hub.getString(R.string.cw_removed));
        });
        // no Stremio or Nuvio buttons here (owner, 2026-11-28): Lumen plays it itself
        if (series) {
            Progress.Entry lp = Progress.of(hub, p.id);
            Stremio.Video at = Seen.next(hub, m);
            int season = at != null ? at.season : -1;
            String atId = at != null ? at.id : null;
            if (lp != null) for (Stremio.Video v : m.videos) if (v.id.equals(lp.videoId)) {
                season = v.season;
                atId = v.id;
            }
            seasons(m, title, poster, season, atId);
        }
        if (m != null) {
            // the trailers after the cast, also when the faces come a moment later
            if (!cast(m.raw)) trailers(m.raw);
            like(m);
        }
        if (first != null && !first.hasFocus()) first.requestFocus();
    }

    /** A rating as a badge: the source's name on its colour, the value after it. */
    // ---- ratings: read as the page opens, or before, and in one after another, softly (the owner, 2026-12-28) ------

    private String ratesOf = "";
    private boolean ratesComing;
    /** The add-on's own, for when MDBList gives none. */
    private Map<String, String> ownRates;
    private final java.util.Set<String> rated = new java.util.HashSet<>();

    /** MDBList's for {@code imdb}, asked once; false when they aren't to be waited for. */
    private boolean rates(final String imdb, final String type) {
        if (imdb.equals(ratesOf)) return ratesComing;
        final android.content.Context app = hub.getApplicationContext();
        if (!imdb.startsWith("tt") || Mdblist.key(app).isEmpty()) return false;
        ratesOf = imdb;
        Map<String, String> here = Mdblist.here(imdb);
        if (here != null) {
            rate(here);
            return false;
        }
        ratesComing = true;
        new SafeThread(() -> {
            final Map<String, String> got = Mdblist.ratings(app, imdb, type);
            hub.main.post(() -> {
                if (hub.isDestroyed()) return;
                ratesComing = false;
                rate(got);
                if (ownRates != null) rate(ownRates);
            });
        }, "ratings").start();
        return true;
    }

    /** Those of {@code got} not there yet, each rising in a moment after the one before. */
    private void rate(Map<String, String> got) {
        final String[] order = {"IMDb", "TMDB", "RT", "Popcorn", "Metacritic", "Letterboxd", "Rated"};
        int n = 0;
        for (String who : order) {
            String v = got.get(who);
            if (v == null || v.isEmpty() || !rated.add(who)) continue;
            View b;
            switch (who) {
                case "IMDb": b = badge(who, v, 0xFFF5C518, 0xFF000000); break;
                case "TMDB": b = badge(who, v, 0xFF01B4E4, 0xFF001A26); break;
                case "Rated": b = badge(v, "", 0x33FFFFFF, 0xFFFFFFFF); break;
                default: b = badge(who, v, 0x33FFFFFF, 0xFFFFFFFF); break;
            }
            b.setAlpha(0f);
            b.setTranslationY(Ui.dp(7));
            b.animate().alpha(1f).translationY(0f).setStartDelay(30L * n++).setDuration(200).setInterpolator(Ui.EMPHASIZED).start();
        }
        if (n > 0) ratings.setVisibility(View.VISIBLE);
    }

    private View badge(String who, String value, int bg, int ink) {
        LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        // a small picture instead of the long names (the owner, 2026-12-28), drawn for Lumen, not those sites' own marks
        final int icon = who.equals("RT") ? R.drawable.rate_tomato : who.equals("Popcorn") ? R.drawable.rate_popcorn
                : who.equals("Metacritic") ? R.drawable.rate_critics : who.equals("Letterboxd") ? R.drawable.rate_diary : 0;
        if (icon != 0) {
            ImageView i = new ImageView(hub);
            i.setImageResource(icon);
            i.setContentDescription(who);
            b.addView(i, new LinearLayout.LayoutParams(Ui.dp(18), Ui.dp(18)));
        } else {
            TextView w = Ui.text(hub, 10, Ui.heavy, ink);
            w.setText(who);
            w.setPadding(Ui.dp(5), Ui.dp(1), Ui.dp(5), Ui.dp(1));
            w.setBackground(PlayHub.pill(bg, 4));
            b.addView(w);
        }
        TextView v = Ui.text(hub, 12.5f, Ui.bold, PlayHub.INK);
        v.setText(value);
        b.addView(v, PlayHub.lp(-2, -2, 6, 0, 0, 0));
        ratings.addView(b, PlayHub.lp(-2, -2, 0, 0, 14, 0));
        return b;
    }

    /** A round icon button in the row after Play; its name said under focus, as a hint. */
    /**
     * The logo's empty see-through edges cut off, so it starts at the left like the words under it (the owner,
     * 2026-12-14: Child's Play's sat in the middle).
     */
    private void trimLogo() {
        if (!(logo.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)) return;
        android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) logo.getDrawable()).getBitmap();
        if (b == null || b == trimmed || b.getWidth() < 8 || b.getHeight() < 8) return;
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        int left = w, right = -1, top = h, bottom = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if ((px[y * w + x] >>> 24) > 24) {
                    if (x < left) left = x;
                    if (x > right) right = x;
                    if (y < top) top = y;
                    if (y > bottom) bottom = y;
                }
            }
        }
        if (right < left || bottom < top || left == 0 && top == 0 && right == w - 1 && bottom == h - 1) {
            trimmed = b;
            return;
        }
        trimmed = android.graphics.Bitmap.createBitmap(b, left, top, right - left + 1, bottom - top + 1);
        logo.setImageBitmap(trimmed);
    }

    private android.graphics.Bitmap trimmed;

    private ImageView round(int icon, String name, Runnable go) {
        final ImageView b = new ImageView(hub);
        b.setImageResource(icon);
        b.setColorFilter(0xFFFFFFFF);
        b.setPadding(Ui.dp(11), Ui.dp(11), Ui.dp(11), Ui.dp(11));
        b.setContentDescription(name);
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(PlayHub.pill(0x33FFFFFF, 23));
        b.setOnClickListener(v -> go.run());
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(PlayHub.pill(has ? 0xF2FFFFFF : 0x33FFFFFF, 23));
            // saved to Library: the star in gold (owner, 2026-12-01)
            b.setColorFilter(has ? 0xFF111111 : Boolean.TRUE.equals(b.getTag()) ? 0xFFF5C518 : 0xFFFFFFFF);
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start();
            // no words under it (owner, 2026-12-01): the icon says it
        });
        buttons.addView(b, PlayHub.lp(Ui.dp(46), Ui.dp(46), 6, 0, 0, 0));
        return b;
    }

    private static String firstTrailer(JSONObject raw) {
        JSONArray a = raw.optJSONArray("trailerStreams");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject t = a.optJSONObject(i);
            if (t != null && !t.optString("ytId").isEmpty()) return t.optString("ytId");
        }
        JSONArray b = raw.optJSONArray("trailers");
        for (int i = 0; b != null && i < b.length(); i++) {
            JSONObject t = b.optJSONObject(i);
            if (t != null && !t.optString("source").isEmpty()) return t.optString("source");
        }
        return null;
    }

    private static Stremio.Video firstEpisode(Stremio.Meta m) {
        for (Stremio.Video v : m.videos) if (v.season > 0) return v;
        return m.videos.get(0);
    }

    private static String names(JSONArray a, int max) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length() && out.size() < max; i++) {
            Object o = a.opt(i);
            String n = o instanceof JSONObject ? ((JSONObject) o).optString("name", "") : String.valueOf(o);
            if (!n.isEmpty()) out.add(n);
        }
        return TextUtils.join(", ", out);
    }

    private TextView heading(String text) {
        TextView t = Ui.text(hub, 18, Ui.bold, PlayHub.INK);
        t.setText(text);
        below.addView(t, PlayHub.lp(-1, -2, 0, 22, 0, 12));
        return t;
    }

    private LinearLayout strip() {
        Smooth.Horizontal hs = new Smooth.Horizontal(hub);
        // the end of a row of seasons or episodes is its end: Right no longer drops to the row below, nor Left
        // climbs to the one above (the owner, 2026-12-03)
        hs.keepRow = true;
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.setClipChildren(false);
        LinearLayout row = new LinearLayout(hub);
        row.setClipChildren(false);
        row.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(40), Ui.dp(6));
        hs.addView(row);
        below.addView(hs);
        return row;
    }

    // ---- seasons and episodes -------------------------------------------------------------

    /** An episode with no picture of its own shows the show's (the owner, 2026-12-03: some add-ons give none). */
    private String epFallback = "";

    private void seasons(Stremio.Meta m, String title, String poster, int openSeason, final String atId) {
        epFallback = !m.background.isEmpty() ? m.background : poster == null ? "" : poster;
        heading(hub.getString(R.string.play_episodes));
        LinearLayout row = strip();
        // the episodes side by side, as Nuvio's: each one's picture, its name, what happens, how long and when (owner, 2026-12-01)
        final LinearLayout list = strip();
        final HorizontalScrollView hs = (HorizontalScrollView) list.getParent();
        for (final int season : m.seasons()) {
            String label = season == 0 ? hub.getString(R.string.play_specials) : hub.getString(R.string.play_season, season);
            final TextView chip = hub.button(label, false, null);
            row.addView(chip);
            chip.setOnClickListener(cv -> {
                // the season you're in stays lit in the outline colour chosen (owner, 2026-12-01)
                pickSeason(row, chip);
                list.removeAllViews();
                View at = null;
                for (Stremio.Video v : m.videos) {
                    if (v.season != season) continue;
                    String ep = v.episode > 0 ? hub.getString(R.string.ep_card, v.episode) : "";
                    final String what = season > 0 && v.episode > 0 ? "S" + season + " E" + v.episode : (ep + " " + v.title).trim();
                    View card = episodeCard(v, ep, () -> hub.watch(entry(m.type, v.id, title, what, poster)));
                    list.addView(card);
                    if (v.id.equals(atId)) at = card;
                }
                hs.scrollTo(0, 0);
                final View go = at;
                if (go != null) hs.post(() -> hs.scrollTo(Math.max(0, go.getLeft() - Ui.dp(4)), 0));
            });
        }
        int open = 0;
        java.util.List<Integer> ss = m.seasons();
        if (openSeason >= 0 && ss.indexOf(openSeason) >= 0) open = ss.indexOf(openSeason);
        if (row.getChildCount() > open) row.getChildAt(open).performClick();
    }

    /** The season picked: its button in the chosen colour; the others as they were. Focus still shows white. */
    private void pickSeason(LinearLayout row, TextView picked) {
        final int pick = PlayHub.ringColor(hub);
        for (int i = 0; i < row.getChildCount(); i++) {
            if (!(row.getChildAt(i) instanceof TextView)) continue;
            final TextView b = (TextView) row.getChildAt(i);
            final boolean on = b == picked;
            final int rest = on ? pick : 0x24FFFFFF;
            // dark letters on a light colour (white chosen as the outline: the season's name vanished, the
            // owner, 2026-12-03); focus shows the season picked by a ring, not white over white
            final int ink = on && light(pick) ? 0xFF111111 : PlayHub.INK;
            final int focusBg = on ? pick : Ui.RING_TOP, focusInk = on ? ink : 0xFF111111;
            b.setBackground(b.hasFocus() ? ring(focusBg, on) : PlayHub.pill(rest, 22));
            b.setTextColor(b.hasFocus() ? focusInk : ink);
            b.setOnFocusChangeListener((v, has) -> {
                b.setBackground(has ? ring(focusBg, on) : PlayHub.pill(rest, 22));
                b.setTextColor(has ? focusInk : ink);
            });
        }
        // the season in sight
        android.view.ViewParent sp = row.getParent();
        if (sp instanceof HorizontalScrollView) {
            final HorizontalScrollView hs = (HorizontalScrollView) sp;
            hs.post(() -> hs.smoothScrollTo(Math.max(0, picked.getLeft() - Ui.dp(40)), 0));
        }
    }

    private static boolean light(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 160;
    }

    /** A pill in {@code fill}; the season picked, with focus, also ringed so it reads as focused. */
    private static android.graphics.drawable.Drawable ring(int fill, boolean picked) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(Ui.dpf(22));
        if (picked) d.setStroke(Ui.dp(3), light(fill) ? Tint.main : 0xFFFFFFFF);
        return d;
    }

    /** One episode as Nuvio's card: the picture behind, EPISODE n, the name, three lines of what happens, then how long, IMDb and the date. */
    private View episodeCard(Stremio.Video v, String ep, Runnable go) {
        final int W = 330, H = 190;
        android.widget.FrameLayout card = new android.widget.FrameLayout(hub);
        android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(0xFF1C1F26);
        shape.setCornerRadius(Ui.dpf(14));
        card.setBackground(shape);
        card.setClipToOutline(true);
        ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(img, new android.widget.FrameLayout.LayoutParams(-1, -1));
        String pic = !v.thumbnail.isEmpty() ? v.thumbnail : epFallback;
        if (!pic.isEmpty()) hub.art.into(img, pic, Ui.dp(W));
        View shade = new View(hub);
        shade.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x1A000000, 0x8C000000, 0xF0000000}));
        card.addView(shade, new android.widget.FrameLayout.LayoutParams(-1, -1));

        long[] w = Seen.of(hub, v.id);
        boolean done = Seen.done(w);
        if (done) {
            ImageView ok = new ImageView(hub);
            ok.setImageResource(R.drawable.mi_check);
            ok.setColorFilter(0xFFFFFFFF);
            ok.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
            ok.setBackground(PlayHub.pill(Tint.fill(), 13));
            android.widget.FrameLayout.LayoutParams ol = new android.widget.FrameLayout.LayoutParams(Ui.dp(26), Ui.dp(26), Gravity.TOP | Gravity.END);
            ol.setMargins(0, Ui.dp(10), Ui.dp(10), 0);
            card.addView(ok, ol);
        }

        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        if (!ep.isEmpty()) {
            TextView n = Ui.text(hub, 10.5f, Ui.heavy, 0xD9FFFFFF);
            n.setText(ep.toUpperCase(java.util.Locale.getDefault()));
            n.setLetterSpacing(0.06f);
            words.addView(n);
        }
        TextView name = Ui.text(hub, 15, Ui.heavy, 0xFFFFFFFF);
        name.setText(v.title.isEmpty() ? ep : v.title);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(name, PlayHub.lp(-1, -2, 0, 2, 0, 3));
        if (!v.overview.isEmpty()) {
            TextView about = Ui.text(hub, 11.5f, Ui.semibold, 0xD9FFFFFF);
            about.setText(v.overview);
            about.setMaxLines(3);
            about.setEllipsize(android.text.TextUtils.TruncateAt.END);
            words.addView(about);
        }
        LinearLayout foot = new LinearLayout(hub);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        String mins = v.runtime.replaceAll("[^0-9]", "");
        if (!mins.isEmpty()) {
            TextView t = Ui.text(hub, 11, Ui.bold, 0xD9FFFFFF);
            t.setText("◷ " + mins + "m");
            foot.addView(t, PlayHub.lp(-2, -2, 0, 0, 10, 0));
        }
        if (!v.rating.isEmpty() && !v.rating.equals("0")) {
            TextView imdb = Ui.text(hub, 9.5f, Ui.heavy, 0xFF000000);
            imdb.setText("IMDb");
            imdb.setPadding(Ui.dp(4), 0, Ui.dp(4), 0);
            imdb.setBackground(PlayHub.pill(0xFFF5C518, 3));
            foot.addView(imdb, PlayHub.lp(-2, -2, 0, 0, 4, 0));
            TextView r = Ui.text(hub, 11, Ui.bold, 0xD9FFFFFF);
            r.setText(v.rating);
            foot.addView(r);
        }
        View gap = new View(hub);
        foot.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));
        String when = dateOf(v.released);
        if (!when.isEmpty()) {
            TextView d = Ui.text(hub, 11, Ui.bold, 0xD9FFFFFF);
            d.setText(when);
            foot.addView(d);
        }
        words.addView(foot, PlayHub.lp(-1, -2, 0, 6, 0, 0));
        android.widget.FrameLayout.LayoutParams wl = new android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        wl.setMargins(Ui.dp(14), 0, Ui.dp(14), Ui.dp(12));
        card.addView(words, wl);

        // how far it went, in blue along the bottom (all of it when watched)
        if (w != null && w[1] > 0) {
            float part = done ? 1f : Math.max(0.04f, Math.min(1f, (float) w[0] / w[1]));
            View track = new View(hub);
            track.setBackgroundColor(0x40FFFFFF);
            card.addView(track, new android.widget.FrameLayout.LayoutParams(-1, Ui.dp(4), Gravity.BOTTOM));
            View fill = new View(hub);
            fill.setBackgroundColor(Tint.main);
            card.addView(fill, new android.widget.FrameLayout.LayoutParams(Math.round(Ui.dp(W) * part), Ui.dp(4), Gravity.BOTTOM | Gravity.START));
        }

        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(x -> go.run());
        View out = SportsPage.ringed(card, 14, 1.0f);
        out.setLayoutParams(PlayHub.lp(Ui.dp(W), Ui.dp(H), 0, 0, 12, 0));
        return out;
    }

    /** 1997-11-28 → November 28, 1997, in the TV's language. */
    private static String dateOf(String released) {
        if (released == null || released.length() < 10) return "";
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(released.substring(0, 10));
            return java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG).format(d);
        } catch (java.text.ParseException e) {
            return released.substring(0, 10);
        }
    }

    // ---- cast ---------------------------------------------------------------------------------

    private boolean askedFaces;

    /** The cast: with pictures when the add-on gives them (credits_cast, from TMDB), names alone otherwise. */
    /** The cast; true when its faces are being fetched (the trailers then follow it). */
    private boolean cast(final JSONObject raw) {
        // names alone from the add-on (Cinemeta): the faces from TMDB, with the account's key, as Vesper's
        if (raw.optJSONArray("credits_cast") == null && !askedFaces) {
            askedFaces = true;
            final String id = raw.optString("imdb_id", raw.optString("id", "")), type = raw.optString("type", p.type);
            final android.content.Context app = hub.getApplicationContext();
            new SafeThread(() -> {
                // TMDB with the account's key; else Cinemeta's own cast with faces (app_extras)
                JSONArray tm = Tmdb.cast(app, id, type);
                if (tm == null || tm.length() == 0) tm = cinemetaCast(raw, type, id);
                // fewer than a handful (a new film's Cinemeta has two or three): Wikidata's whole cast, as the phone
                if ((tm == null || tm.length() < 6) && id.startsWith("tt")) {
                    List<String> more = Wiki.cast(id);
                    if (more.size() > (tm == null ? 0 : tm.length())) {
                        JSONArray merged = new JSONArray();
                        java.util.Set<String> had = new java.util.HashSet<>();
                        for (int i = 0; tm != null && i < tm.length(); i++) {
                            JSONObject x = tm.optJSONObject(i);
                            if (x == null) continue;
                            merged.put(x);
                            had.add(x.optString("name").toLowerCase(java.util.Locale.ROOT));
                        }
                        for (String n : more) {
                            if (had.contains(n.toLowerCase(java.util.Locale.ROOT))) continue;
                            try {
                                merged.put(new JSONObject().put("name", n).put("character", "").put("profile_path", ""));
                            } catch (org.json.JSONException ignored) {
                            }
                        }
                        tm = merged;
                    }
                }
                // names alone: the faces from Wikipedia, as on the phone (a dozen at most)
                if (tm == null || tm.length() == 0) {
                    JSONArray names = raw.optJSONArray("cast");
                    if (names != null && names.length() > 0) {
                        tm = new JSONArray();
                        for (int i = 0; i < names.length(); i++) {
                            try {
                                tm.put(new JSONObject().put("name", names.optString(i)).put("character", "").put("profile_path", ""));
                            } catch (org.json.JSONException ignored) {
                            }
                        }
                    }
                }
                for (int i = 0; tm != null && i < tm.length() && i < 16; i++) {
                    JSONObject x = tm.optJSONObject(i);
                    if (x == null || !x.optString("profile_path", "").isEmpty()) continue;
                    String f = Mdblist.face(x.optString("name", ""));
                    if (!f.isEmpty()) {
                        try {
                            x.put("profile_path", f);
                        } catch (org.json.JSONException ignored) {
                        }
                    }
                }
                final JSONArray got = tm;
                hub.main.post(() -> {
                    if (hub.isDestroyed()) return;
                    if (got != null && got.length() > 0) {
                        try {
                            raw.put("credits_cast", got);
                        } catch (org.json.JSONException ignored) {
                        }
                    }
                    cast(raw);
                    trailers(raw);
                });
            }, "cast").start();
            return true;
        }
        JSONArray credits = raw.optJSONArray("credits_cast");
        JSONArray plain = raw.optJSONArray("cast");
        int n = credits != null ? credits.length() : plain != null ? plain.length() : 0;
        if (n == 0) return false;
        heading(hub.getString(R.string.play_cast));
        LinearLayout row = strip();
        for (int i = 0; i < n && i < 16; i++) {
            String who, role = "", photo = "";
            if (credits != null) {
                JSONObject c = credits.optJSONObject(i);
                if (c == null) continue;
                who = c.optString("name", "");
                role = c.optString("character", "");
                String path = c.optString("profile_path", "");
                if (!path.isEmpty()) photo = path.startsWith("http") ? path : "https://image.tmdb.org/t/p/w185" + path;
            } else {
                who = plain.optString(i, "");
            }
            if (who.isEmpty()) continue;
            row.addView(person(who, role, photo));
        }
        return false;
    }

    /** Cinemeta's cast with pictures: in the meta already, or asked of Cinemeta for this IMDb id. Off the main thread. */
    private static JSONArray cinemetaCast(JSONObject raw, String type, String id) {
        JSONObject ex = raw.optJSONObject("app_extras");
        JSONArray c = ex != null ? ex.optJSONArray("cast") : null;
        if ((c == null || c.length() == 0) && id.startsWith("tt")) {
            try {
                JSONObject m = new JSONObject(PlayNet.text("https://v3-cinemeta.strem.io/meta/" + ("series".equals(type) ? "series" : "movie") + "/" + id + ".json",
                        new java.util.HashMap<String, String>(), 2 << 20)).optJSONObject("meta");
                ex = m != null ? m.optJSONObject("app_extras") : null;
                c = ex != null ? ex.optJSONArray("cast") : null;
                if ((c == null || c.length() == 0) && m != null && raw.optJSONArray("cast") == null && m.optJSONArray("cast") != null) raw.put("cast", m.optJSONArray("cast"));
            } catch (Exception e) {
                c = null;
            }
        }
        if (c == null) return null;
        JSONArray out = new JSONArray();
        for (int i = 0; i < c.length(); i++) {
            JSONObject x = c.optJSONObject(i);
            if (x == null) continue;
            try {
                out.put(new JSONObject().put("name", x.optString("name")).put("character", x.optString("character"))
                        .put("profile_path", x.optString("photo", "")));
            } catch (org.json.JSONException ignored) {
            }
        }
        return out;
    }

    private View person(String who, String role, String photo) {
        LinearLayout v = new LinearLayout(hub);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        FrameLayout face = new FrameLayout(hub);
        GradientDrawable o = new GradientDrawable();
        o.setShape(GradientDrawable.OVAL);
        o.setColor(0xFF2A2E3A);
        face.setBackground(o);
        face.setClipToOutline(true);
        TextView initials = Ui.text(hub, 20, Ui.bold, PlayHub.SOFT);
        initials.setGravity(Gravity.CENTER);
        initials.setText(who.substring(0, 1));
        face.addView(initials, PlayHub.match());
        if (!photo.isEmpty()) {
            ImageView img = new ImageView(hub);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            face.addView(img, PlayHub.match());
            hub.art.into(img, photo, Ui.dp(84));
        }
        v.addView(face, new LinearLayout.LayoutParams(Ui.dp(76), Ui.dp(76)));
        TextView n = Ui.text(hub, 11.5f, Ui.semibold, PlayHub.INK);
        n.setGravity(Gravity.CENTER);
        n.setEllipsize(TextUtils.TruncateAt.END);
        n.setText(who);
        v.addView(n, new LinearLayout.LayoutParams(Ui.dp(96), -2));
        if (!role.isEmpty()) {
            TextView r = Ui.text(hub, 10, Ui.regular, PlayHub.FAINT);
            r.setGravity(Gravity.CENTER);
            r.setEllipsize(TextUtils.TruncateAt.END);
            r.setText(role);
            v.addView(r, new LinearLayout.LayoutParams(Ui.dp(96), -2));
        }
        // OK on someone: their films and series (as the phone's)
        hub.focusable(v, () -> hub.push(hub.actorPage(who, photo)));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
        l.rightMargin = Ui.dp(6);
        v.setLayoutParams(l);
        return v;
    }

    // ---- you might like ----------------------------------------------------------------------

    /** You might like: the film's own series first (Rocky: II, III…, Creed), then TMDB's picks (with a key). */
    private void like(final Stremio.Meta m) {
        final String id = m.id, type = m.type;
        final android.content.Context app = hub.getApplicationContext();
        hub.net.execute(() -> {
            final List<Stremio.Preview> l = new ArrayList<>("movie".equals(type) ? Wiki.sequels(id) : new ArrayList<Stremio.Preview>());
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (Stremio.Preview x : l) ids.add(x.id);
            for (Stremio.Preview x : Tmdb.like(app, id, type)) if (ids.add(x.id)) l.add(x);
            hub.main.post(() -> {
                if (hub.isDestroyed() || l.isEmpty()) return;
                heading(hub.getString(R.string.play_you_might_like));
                LinearLayout row = strip();
                for (final Stremio.Preview x : l) row.addView(hub.poster(x, () -> hub.picked(x), true));
            });
        });
    }

    // ---- trailers -----------------------------------------------------------------------------

    /** Trailers on YouTube (trailerStreams, or the older trailers list), opened in the YouTube app. */
    private void trailers(JSONObject raw) {
        List<String[]> ts = new ArrayList<>();
        JSONArray a = raw.optJSONArray("trailerStreams");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject t = a.optJSONObject(i);
            if (t != null && !t.optString("ytId").isEmpty()) ts.add(new String[]{t.optString("ytId"), t.optString("title", "Trailer")});
        }
        JSONArray b = raw.optJSONArray("trailers");
        for (int i = 0; ts.isEmpty() && b != null && i < b.length(); i++) {
            JSONObject t = b.optJSONObject(i);
            if (t != null && !t.optString("source").isEmpty()) ts.add(new String[]{t.optString("source"), t.optString("type", "Trailer")});
        }
        if (ts.isEmpty()) return;
        heading(hub.getString(R.string.play_trailers));
        LinearLayout row = strip();
        for (int i = 0; i < ts.size() && i < 8; i++) {
            final String id = ts.get(i)[0];
            LinearLayout v = new LinearLayout(hub);
            v.setOrientation(LinearLayout.VERTICAL);
            v.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
            FrameLayout f = new FrameLayout(hub);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF1C2030);
            bg.setCornerRadius(Ui.dpf(10));
            f.setBackground(bg);
            f.setClipToOutline(true);
            ImageView img = new ImageView(hub);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(img, PlayHub.match());
            hub.art.into(img, "https://img.youtube.com/vi/" + id + "/hqdefault.jpg", Ui.dp(200));
            TextView play = Ui.text(hub, 22, Ui.bold, 0xFFFFFFFF);
            play.setGravity(Gravity.CENTER);
            play.setText("▶");
            Ui.lift(play, 8);
            f.addView(play, PlayHub.match());
            v.addView(f, new LinearLayout.LayoutParams(Ui.dp(200), Ui.dp(112)));
            TextView t = Ui.text(hub, 11.5f, Ui.semibold, PlayHub.SOFT);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setText(ts.get(i)[1]);
            v.addView(t, new LinearLayout.LayoutParams(Ui.dp(200), -2));
            hub.focusable(v, () -> hub.openUri("https://www.youtube.com/watch?v=" + id));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, -2);
            l.rightMargin = Ui.dp(8);
            v.setLayoutParams(l);
            row.addView(v);
        }
    }

    /** A title (or one of its episodes) to watch, kept in Continue watching under the title's id. */
    private Progress.Entry entry(String type, String videoId, String name, String what, String poster) {
        Progress.Entry e = new Progress.Entry();
        e.type = type;
        e.metaId = p.id;
        e.videoId = videoId;
        e.name = name;
        e.what = what;
        e.poster = poster == null ? "" : poster;
        return e;
    }
}
