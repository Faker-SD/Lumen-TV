package app.lumen.tv;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The EmuScape wallpapers that come with Lumen: one chosen in Settings → Wallpaper stays on the
 * wall instead of the rotating photographs. Three of them also move (a ten-second loop, played
 * from the app itself, silent); "Moving" off keeps the still picture.
 */
final class Fondos {
    static final String KEY = "set_fondo", MOVE = "set_fondo_move";

    /** id, name, still (in assets/wallpapers), loop (in assets/fondos, or null), accent. */
    static final String[][] ALL = {
            {"cherry", "Cherry Blossom", "emuscape-cherry-blossom.webp", "emuscape-cherry-blossom.mp4", "#D58BC0"},
            {"horizon", "Event Horizon", "emuscape-event-horizon.webp", "emuscape-event-horizon.mp4", "#EFA966"},
            {"neon", "Neon City", "emuscape-neon-city.webp", "emuscape-neon-city.mp4", "#4FD6E8"},
            {"spectrum", "Spectrum", "emuscape-spectrum.webp", null, "#6E63E6"},
    };

    private Fondos() { }

    /** The one chosen, or null for the photographs. */
    static String[] chosen(Context c) {
        String id = Prefs.of(c).getString(KEY, "");
        for (String[] f : ALL) if (f[0].equals(id)) return f;
        return null;
    }

    static String name(Context c) {
        String[] f = chosen(c);
        return f == null ? c.getString(R.string.photographs) : f[1];
    }

    /** Next in the list: the photographs, then each wallpaper in turn. */
    static void next(Context c) {
        String[] f = chosen(c);
        int i = -1;
        for (int k = 0; f != null && k < ALL.length; k++) if (ALL[k] == f) i = k;
        String id = i + 1 < ALL.length ? ALL[i + 1][0] : "";
        Prefs.of(c).edit().putString(KEY, id).apply();
    }

    static boolean moves(Context c) {
        String[] f = chosen(c);
        return f != null && f[3] != null && Prefs.on(c, MOVE) && android.os.Build.VERSION.SDK_INT >= 21;
    }

    static Backdrop.Wallpaper wall(String[] f) {
        try {
            return new Backdrop.Wallpaper(new JSONObject().put("file", f[2]).put("place", f[1]).put("region", "EmuScape")
                    .put("mood", "night").put("accent", f[4]).put("line", ""));
        } catch (JSONException e) {
            return null;
        }
    }

    /** Off the main thread: the loop as a file of the app's (copied out of the app once), or null. */
    static File loop(Context c, String[] f) {
        if (f == null || f[3] == null) return null;
        File d = new File(c.getFilesDir(), "fondos");
        File out = new File(d, f[3]);
        if (out.length() > 0) return out;
        if (!d.isDirectory() && !d.mkdirs()) return null;
        File part = new File(d, f[3] + ".part");
        try (InputStream in = c.getAssets().open("fondos/" + f[3]); OutputStream o = new FileOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
        } catch (IOException e) {
            part.delete();
            return null;
        }
        return part.renameTo(out) ? out : null;
    }

    /**
     * The moving wallpaper: the loop filling the screen (cropped as a photo is), above the still
     * one, which shows until its first frame and again if it stops. A light shade keeps text clear.
     */
    static final class Layer extends FrameLayout implements TextureView.SurfaceTextureListener {
        private final android.widget.ImageView still;
        private String stillId;
        private final TextureView tex;
        private final View shade;
        private MediaPlayer mp;
        private Surface surface;
        private File file;
        private boolean wanted;
        private final java.util.concurrent.ExecutorService io = Compat.background("fondo", android.os.Process.THREAD_PRIORITY_BACKGROUND);

        Layer(Context c) {
            super(c);
            // the still picture, at once (the wall's own photograph only changes once the remote rests)
            still = new android.widget.ImageView(c);
            still.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            addView(still, new LayoutParams(-1, -1));
            tex = new TextureView(c);
            tex.setSurfaceTextureListener(this);
            tex.setAlpha(0f);
            addView(tex, new LayoutParams(-1, -1));
            shade = new View(c);
            shade.setBackgroundColor(0x38000000);
            shade.setAlpha(0f);
            addView(shade, new LayoutParams(-1, -1));
            setVisibility(GONE);
        }

        /** As Settings say now: playing the chosen loop, or nothing. Call it from onStart and after a change. */
        void apply() {
            final Context app = getContext().getApplicationContext();
            final String[] f = chosen(app);
            wanted = moves(app);
            if (f == null) {
                stop();
                setVisibility(GONE);
                still.setImageDrawable(null);
                stillId = null;
                return;
            }
            setVisibility(VISIBLE);
            shade.setAlpha(1f);
            if (!f[0].equals(stillId)) {
                stillId = f[0];
                final int w = Math.max(960, getResources().getDisplayMetrics().widthPixels);
                io.execute(() -> {
                    android.graphics.Bitmap b = null;
                    try (InputStream in = app.getAssets().open("wallpapers/" + f[2])) {
                        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                        o.inSampleSize = w < 1400 ? 2 : 1;
                        b = android.graphics.BitmapFactory.decodeStream(in, null, o);
                    } catch (IOException | OutOfMemoryError ignored) {
                    }
                    final android.graphics.Bitmap got = b;
                    post(() -> {
                        if (got != null && f[0].equals(stillId)) still.setImageBitmap(got);
                    });
                });
            }
            if (!wanted) {
                stop();
                return;
            }
            io.execute(() -> {
                final File got = loop(app, f);
                post(() -> {
                    if (!wanted || got == null) return;
                    if (got.equals(file) && mp != null) {
                        try {
                            if (!mp.isPlaying()) mp.start();
                        } catch (IllegalStateException ignored) {
                        }
                        return;
                    }
                    file = got;
                    play();
                });
            });
        }

        /** Out of sight (another app, the player): the decoder let go. */
        void stop() {
            if (mp != null) {
                try {
                    mp.release();
                } catch (RuntimeException ignored) {
                }
                mp = null;
            }
            file = file != null && wanted ? file : null;
            tex.setAlpha(0f);
        }

        void pause() {
            wanted = false;
            stop();
            file = null;
        }

        private void play() {
            if (surface == null || file == null) return;
            if (mp != null) {
                try {
                    mp.release();
                } catch (RuntimeException ignored) {
                }
            }
            final MediaPlayer p = new MediaPlayer();
            mp = p;
            try {
                p.setDataSource(file.getPath());
                p.setSurface(surface);
                p.setLooping(true);
                p.setVolume(0f, 0f);
                p.setOnVideoSizeChangedListener((m, w, h) -> crop(w, h));
                p.setOnInfoListener((m, what, extra) -> {
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        tex.animate().alpha(1f).setDuration(600).start();
                    }
                    return false;
                });
                p.setOnErrorListener((m, what, extra) -> {
                    // the still picture beneath stays
                    stop();
                    return true;
                });
                p.setOnPreparedListener(MediaPlayer::start);
                p.prepareAsync();
            } catch (IOException | RuntimeException e) {
                stop();
            }
        }

        /** Fills the screen, the loop's middle kept, as the photographs are. */
        private void crop(int vw, int vh) {
            int w = tex.getWidth(), h = tex.getHeight();
            if (vw <= 0 || vh <= 0 || w <= 0 || h <= 0) return;
            float k = Math.max(w / (float) vw, h / (float) vh);
            Matrix m = new Matrix();
            m.setScale(vw * k / w, vh * k / h, w / 2f, h / 2f);
            tex.setTransform(m);
        }

        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
            surface = new Surface(st);
            if (wanted) play();
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
            if (mp != null) crop(mp.getVideoWidth(), mp.getVideoHeight());
        }

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
            stop();
            if (surface != null) surface.release();
            surface = null;
            return true;
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture st) {
        }
    }
}
