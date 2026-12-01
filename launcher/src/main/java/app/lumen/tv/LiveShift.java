package app.lumen.tv;

import android.content.Context;
import android.net.Uri;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A live channel kept on the TV as it plays, as Vesper keeps its last minutes: one connection to
 * the server writes the stream into files here, and the player reads from them. So the picture
 * can stop, go back a few seconds, catch up and go live again, with the server asked only once.
 * About five minutes are kept (less on a full TV); older ones are let go as new ones come.
 */
final class LiveShift {
    /** Each file's size; how many are kept (5 × 32 MB at a usual sports channel's 8 Mb/s: about five minutes). */
    private static final long SEG = 32L << 20;
    private static final int KEEP = 10;
    private static final int TS = 188;

    /** Not let in: the server's answer (403, 456…), for the player's reasons and its retries. */
    static final class Refused extends IOException {
        final int code;

        Refused(int code) {
            super("http " + code);
            this.code = code;
        }
    }

    private final File dir;
    private final String url;
    private final Map<String, String> headers;
    private volatile boolean stopped;
    private volatile IOException error;
    /** Bytes written so far (the live edge, as an offset into the whole stream); the oldest still kept. */
    private volatile long written, oldest;
    /** When each offset came in: every half second, (time, offset). */
    private final List<long[]> marks = new ArrayList<>();
    private final Thread thread;

    LiveShift(Context c, String url, Map<String, String> headers) {
        this.url = url;
        this.headers = headers;
        dir = new File(c.getCacheDir(), "liveshift");
        clear(dir);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        thread = new Thread(this::record, "liveshift");
        thread.setPriority(Thread.NORM_PRIORITY + 1);
        thread.start();
    }

    private static void clear(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    private File seg(long k) {
        return new File(dir, k + ".ts");
    }

    private void record() {
        HttpURLConnection h = null;
        RandomAccessFile out = null;
        long k = -1;
        try {
            h = PlayNet.open(url, headers, 20_000);
            int code = h.getResponseCode();
            if (code >= 400) throw new Refused(code);
            long keep = Math.min(KEEP, Math.max(3, dir.getUsableSpace() / 4 / SEG));
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[64 * 1024];
                long lastMark = 0;
                int n;
                while (!stopped && (n = in.read(buf)) > 0) {
                    int off = 0;
                    while (off < n) {
                        long at = written, sk = at / SEG;
                        if (sk != k) {
                            if (out != null) out.close();
                            k = sk;
                            out = new RandomAccessFile(seg(k), "rw");
                            // older than the files kept: let go
                            long drop = k - keep;
                            if (drop >= 0) {
                                //noinspection ResultOfMethodCallIgnored
                                seg(drop).delete();
                                oldest = (drop + 1) * SEG;
                            }
                        }
                        int room = (int) Math.min(n - off, (k + 1) * SEG - at);
                        out.seek(at - k * SEG);
                        out.write(buf, off, room);
                        off += room;
                        written = at + room;
                    }
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastMark >= 500) {
                        lastMark = now;
                        synchronized (marks) {
                            marks.add(new long[]{now, written});
                            while (!marks.isEmpty() && marks.get(0)[1] < oldest) marks.remove(0);
                        }
                    }
                }
            }
            if (!stopped) error = new IOException("the stream ended");
        } catch (IOException e) {
            if (!stopped) error = e;
        } finally {
            if (out != null) try {
                out.close();
            } catch (IOException ignored) {
            }
            if (h != null) h.disconnect();
        }
    }

    void stop() {
        stopped = true;
        thread.interrupt();
        new Thread(() -> clear(dir), "liveshift-clear").start();
    }

    boolean failed() {
        return error != null;
    }

    /** The offset of the stream as it was live at {@code ms} (elapsedRealtime); the oldest kept when that's gone. */
    long offsetAt(long ms) {
        synchronized (marks) {
            long best = Math.max(oldest, 0);
            for (long[] m : marks) {
                if (m[0] > ms) break;
                best = m[1];
            }
            return Math.max(oldest, best - best % TS);
        }
    }

    /** When offset {@code o} came in (elapsedRealtime). */
    long timeOf(long o) {
        synchronized (marks) {
            long t = marks.isEmpty() ? SystemClock.elapsedRealtime() : marks.get(0)[0];
            for (long[] m : marks) {
                if (m[1] > o) break;
                t = m[0];
            }
            return t;
        }
    }

    /** The newest offset a player can start at: a little before the edge, so it has something to read. */
    long liveOffset() {
        long w = Math.max(oldest, written - (512 << 10));
        return Math.max(0, w - w % TS);
    }

    /** How far back the TV can go, in ms. */
    long keptMs() {
        synchronized (marks) {
            if (marks.isEmpty()) return 0;
            return SystemClock.elapsedRealtime() - marks.get(0)[0];
        }
    }

    /** What the player reads: the files from {@code start} on, waiting at the live edge for more. */
    DataSource.Factory from(final long start) {
        // only the first reader starts at {@code start}: one made again for the same source (the player
        // prepared again after an error) reads on from the live edge
        final java.util.concurrent.atomic.AtomicBoolean made = new java.util.concurrent.atomic.AtomicBoolean();
        return () -> {
            Reader r = new Reader(start);
            r.opened = made.getAndSet(true);
            return r;
        };
    }

    private final class Reader implements DataSource {
        private final long start;
        private long pos;
        private RandomAccessFile file;
        private long fileK = -1;
        private Uri uri;

        Reader(long start) {
            this.start = start;
        }

        @Override
        public void addTransferListener(TransferListener l) {
        }

        private boolean opened;

        @Override
        public long open(DataSpec d) throws IOException {
            uri = d.uri;
            // opened again from the beginning (the player's retry after a hiccup reads a live stream from its
            // start): on at the live edge, not from the oldest kept (owner, 2026-12-01: games went ~10 min back)
            if (opened && d.position == 0) pos = liveOffset();
            else pos = Math.max(start + d.position, oldest);
            opened = true;
            return C.LENGTH_UNSET;
        }

        @Override
        public int read(byte[] b, int o, int n) throws IOException {
            if (n == 0) return 0;
            long waited = SystemClock.elapsedRealtime();
            while (pos >= written) {
                if (error != null) throw error;
                if (stopped) return C.RESULT_END_OF_INPUT;
                if (SystemClock.elapsedRealtime() - waited > 20_000) throw new IOException("nothing came for 20 s");
                try {
                    Thread.sleep(15);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new java.io.InterruptedIOException();
                }
            }
            // fell behind what's kept: on from the oldest still here
            if (pos < oldest) pos = oldest;
            long k = pos / SEG;
            if (k != fileK) {
                if (file != null) file.close();
                file = new RandomAccessFile(seg(k), "r");
                fileK = k;
            }
            int len = (int) Math.min(n, Math.min(written - pos, (k + 1) * SEG - pos));
            file.seek(pos - k * SEG);
            int got = file.read(b, o, len);
            if (got <= 0) return 0;
            pos += got;
            return got;
        }

        @Override
        public Uri getUri() {
            return uri;
        }

        @Override
        public void close() throws IOException {
            if (file != null) file.close();
            file = null;
            fileK = -1;
        }
    }
}
