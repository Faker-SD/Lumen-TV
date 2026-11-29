package app.lumen.tv;

import android.content.Context;

import androidx.media3.common.PlaybackException;
import androidx.media3.datasource.HttpDataSource;

/**
 * Why a stream won't play, in plain words, as Vesper says it: the server's answer (too many
 * connections open on the account, refused, gone, down) or the network. Never the raw error,
 * which can quote a link holding the password.
 */
final class Why {
    private Why() {
    }

    /** The server's HTTP answer behind a playback error, or 0. */
    static int code(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof HttpDataSource.InvalidResponseCodeException) return ((HttpDataSource.InvalidResponseCodeException) t).responseCode;
            // a live channel kept on the TV (LiveShift): the server's answer to its one connection
            if (t instanceof LiveShift.Refused) return ((LiveShift.Refused) t).code;
            if (t instanceof PlayNet.Failed && ((PlayNet.Failed) t).code > 0) return ((PlayNet.Failed) t).code;
            if (t.getCause() == t) break;
        }
        return 0;
    }

    /** True when the account's connection limit is the likely cause. */
    static boolean limit(PlaybackException e) {
        int c = code(e);
        return c == 456 || c == 458;
    }

    static String words(Context c, PlaybackException e) {
        int code = code(e);
        switch (code) {
            case 456:
            case 458:
                return c.getString(R.string.why_limit, code);
            case 403:
                return c.getString(R.string.why_refused, code);
            case 401:
                return c.getString(R.string.why_login, code);
            case 404:
            case 410:
                return c.getString(R.string.why_gone, code);
            case 429:
                return c.getString(R.string.why_too_many_tries, code);
            case 0:
                break;
            default:
                if (code >= 500) return c.getString(R.string.why_down, code);
                return c.getString(R.string.why_other, code);
        }
        // no answer from the server at all
        if (e != null && (e.errorCode == 2001 || e.errorCode == 2002)) return c.getString(R.string.why_unreachable);
        return null;
    }
}
