package app.lumen.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.VideoView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Play's own player: a stream from an add-on or a channel from an M3U list, full screen through
 * Android's player (HLS, MP4, most TS streams). The remote works as on a TV: on a channel Up and
 * Down (or CH+ / CH−) change channel; on a film OK pauses and Left / Right skip ten seconds. Menu,
 * or OK after an error, hands the stream to another app (VLC, MX Player, Just Player) that may play
 * more formats.
 */
public class PlayVideo extends Activity {
    private static final long SKIP_MS = 10_000, BAR_MS = 4_000;

    static final class Item {
        final String title, url, logo, kicker;
        final Map<String, String> headers = new LinkedHashMap<>();
        final boolean live;

        Item(String title, String url, String logo, String kicker, boolean live, Map<String, String> headers) {
            this.title = title;
            this.url = url;
            this.logo = logo == null ? "" : logo;
            this.kicker = kicker == null ? "" : kicker;
            this.live = live;
            if (headers != null) this.headers.putAll(headers);
        }
    }

    /** What plays and what the channel keys step through; set just before the player opens. */
    private static List<Item> queue = new ArrayList<>();
    private static int startAt;

    static void start(Context c, List<Item> items, int at) {
        queue = new ArrayList<>(items);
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
    private VideoView video;
    private LinearLayout bar;
    private TextView kicker, title, status;
    private ImageView logo;
    private Posters art;
    private int at;
    private boolean failed, prepared;
    private final Runnable hideBar = () -> bar.animate().alpha(0f).setDuration(400).start();
    /** Channel keys pressed quickly: only the last one is tuned, a moment after. */
    private final Runnable tune = this::load;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Ui.init(this);
        if (queue.isEmpty()) {
            finish();
            return;
        }
        art = new Posters();
        at = startAt;
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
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
        video.setOnPreparedListener(mp -> {
            prepared = true;
            status.setText("");
            video.start();
            main.removeCallbacks(hideBar);
            main.postDelayed(hideBar, BAR_MS);
        });
        video.setOnInfoListener((mp, what, extra) -> {
            if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) status.setText(R.string.play_loading);
            else if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END || what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) status.setText("");
            return false;
        });
        video.setOnErrorListener((mp, what, extra) -> {
            failed = true;
            Trouble.note("PLAY", "couldn't play a stream (" + what + ", " + extra + ")");
            status.setText(getString(R.string.play_cant_here));
            showBar(false);
            return true;
        });
        video.setOnCompletionListener(mp -> {
            if (!item().live) finish();
        });
        load();
    }

    private Item item() {
        return queue.get(at);
    }

    private void load() {
        Item it = item();
        failed = false;
        prepared = false;
        video.stopPlayback();
        kicker.setText(it.live ? (queue.size() > 1 ? (at + 1) + "  ·  " : "") + it.kicker : it.kicker);
        title.setText(it.title);
        logo.setVisibility(it.logo.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
        art.into(logo, it.logo, Ui.dp(96));
        status.setText(R.string.play_loading);
        showBar(true);
        try {
            video.setVideoURI(Uri.parse(it.url), it.headers.isEmpty() ? null : it.headers);
        } catch (RuntimeException e) {
            failed = true;
            status.setText(getString(R.string.play_cant_here));
        }
    }

    private void showBar(boolean thenHide) {
        main.removeCallbacks(hideBar);
        bar.animate().cancel();
        bar.setAlpha(1f);
        if (thenHide && prepared) main.postDelayed(hideBar, BAR_MS);
    }

    private void step(int by) {
        if (queue.size() < 2) return;
        at = (at + by + queue.size()) % queue.size();
        Item it = item();
        kicker.setText((at + 1) + "  ·  " + it.kicker);
        title.setText(it.title);
        art.into(logo, it.logo, Ui.dp(96));
        showBar(false);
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
                if (failed) {
                    openElsewhere();
                } else if (!live && prepared) {
                    if (video.isPlaying()) {
                        video.pause();
                        showBar(false);
                    } else {
                        video.start();
                        showBar(true);
                    }
                } else {
                    showBar(true);
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
                openElsewhere();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (live) step(-1);
                else showBar(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (live) step(1);
                else showBar(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (!live && prepared) {
                    boolean back = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND;
                    int to = video.getCurrentPosition() + (int) (back ? -SKIP_MS : SKIP_MS);
                    video.seekTo(Math.max(0, to));
                }
                showBar(true);
                return true;
            default:
                return super.onKeyDown(code, e);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // a stream left behind keeps the network and the decoder busy for nothing
        if (video != null) video.stopPlayback();
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
        if (art != null) art.release();
    }
}
