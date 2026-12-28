package app.lumen.tv;

import android.net.Uri;

import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * A YouTube file read a piece at a time. Asked for whole, YouTube sends it hardly faster than it plays, so a trailer over
 * 720p stopped after some seconds (2026-12-03) and Lumen kept to small ones, soft on a whole screen (the owner,
 * 2026-12-28); asked for in pieces, as YouTube's own player does, each comes at full speed.
 */
final class Pieces implements DataSource {
    private static final long PIECE = 4L << 20;
    /** Turned off for the rest of the run when a trailer read this way didn't start: whole again, as it was. */
    static volatile boolean off;
    private final DataSource up;
    private DataSpec all;
    /** Where the next byte is, where this piece ends, and where the file does (-1: not known, read whole). */
    private long at, pieceEnd, end;
    private boolean open;

    private Pieces(DataSource up) {
        this.up = up;
    }

    static DataSource.Factory of(DataSource.Factory f) {
        return () -> new Pieces(f.createDataSource());
    }

    /** Whether {@code url} is one of YouTube's files. */
    static boolean needed(String url) {
        String h = off ? null : Uri.parse(url).getHost();
        return h != null && h.endsWith(".googlevideo.com");
    }

    @Override
    public void addTransferListener(TransferListener l) {
        up.addTransferListener(l);
    }

    @Override
    public long open(DataSpec s) throws IOException {
        all = s;
        at = s.position;
        end = s.length >= 0 ? s.position + s.length : size(s.uri);
        if (end < 0 || end <= at) {
            // its size not said: whole, as it was
            end = -1;
            long n = up.open(s);
            open = true;
            return n;
        }
        piece();
        return end - s.position;
    }

    private void piece() throws IOException {
        long n = Math.min(PIECE, end - at);
        up.open(all.subrange(at - all.position, n));
        open = true;
        pieceEnd = at + n;
    }

    private static long size(Uri u) {
        try {
            String n = u.getQueryParameter("clen");
            return n == null ? -1 : Long.parseLong(n);
        } catch (RuntimeException e) {
            return -1;
        }
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        if (len == 0) return 0;
        if (end < 0) return up.read(b, off, len);
        if (at >= end) return -1;
        if (at >= pieceEnd) {
            shut();
            piece();
        }
        int n = up.read(b, off, (int) Math.min(len, pieceEnd - at));
        // cut short: said, so the player asks again from here
        if (n < 0) throw new IOException("a piece ended early");
        at += n;
        return n;
    }

    private void shut() throws IOException {
        if (!open) return;
        open = false;
        up.close();
    }

    @Override
    public Uri getUri() {
        Uri u = up.getUri();
        return u != null || all == null || !open ? u : all.uri;
    }

    @Override
    public Map<String, List<String>> getResponseHeaders() {
        return up.getResponseHeaders();
    }

    @Override
    public void close() throws IOException {
        shut();
    }
}
