package app.lumen.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A problem report sent by itself, from the owner's own account and nobody else's (his ask, 2026-12-28): Lumen
 * crashed or froze, an error of its own, or something that didn't open or kept stopping. Never while something plays,
 * the same problem once a day, {@link #MOST} reports a day. The phone's and the PC's is `auto_report.dart`.
 */
final class AutoReport {
    private AutoReport() { }

    static final int MOST = 4;
    private static final String ON = "auto_report", FROM = "auto_report_from", DAY = "auto_report_day", SENT = "auto_report_sent", TOLD = "auto_report_told";
    private static final long FIRST_MS = 90_000, EVERY_MS = 5 * 60_000L, AGAIN_MS = 30 * 60_000L, AFTER_FILM_MS = 2 * 60_000L;
    /** A failed try followed this soon by one of its kind that opened was only passed over. */
    private static final long PASSED_OVER_MS = 3 * 60_000L;
    private static long notBefore;

    /** As the process starts: looked for a little later, then every five minutes. */
    static void start(Context c) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                main.postDelayed(this, EVERY_MS);
                if (playing()) return;
                Thread t = new SafeThread(() -> look(app), "auto-report");
                t.setPriority(Thread.MIN_PRIORITY);
                t.start();
            }
        }, FIRST_MS);
    }

    /** Whether the account signed in is the owner's: only then is any of this on, or seen in Settings. */
    static boolean mine(Context c) {
        return Brand.OWNER_ACCOUNT.equals(LumenSync.shortName(c));
    }

    static boolean on(Context c) {
        return Prefs.device(c).getBoolean(ON, true);
    }

    static void set(Context c, boolean on) {
        Prefs.device(c).edit().putBoolean(ON, on).apply();
        upToNow(c);
    }

    /** Everything up to now was told of, or isn't to be: only what comes after counts. */
    static void upToNow(Context c) {
        Prefs.device(c).edit().putLong(FROM, System.currentTimeMillis()).apply();
    }

    private static boolean playing() {
        return PlayLog.busy() || PlayVideo.closedAt > 0 && SystemClock.uptimeMillis() - PlayVideo.closedAt < AFTER_FILM_MS;
    }

    /** Looks for something new that went wrong, and sends it. Off the main thread. */
    private static synchronized void look(Context c) {
        if (!LumenSync.signedIn(c) || !mine(c) || !on(c)) return;
        SharedPreferences p = Prefs.device(c);
        long now = System.currentTimeMillis(), from = p.getLong(FROM, 0);
        // the first time: what is from before stays where it is
        if (from == 0) {
            upToNow(c);
            return;
        }
        // the TV's clock isn't set yet (the first seconds after a boot), or not to be tried again so soon
        if (now < from || SystemClock.elapsedRealtime() < notBefore) return;
        Map<String, String> wrong = Trouble.wrongSince(c, from);
        wrong.putAll(plays(PlayLog.all(c), from));
        if (wrong.isEmpty()) return;
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(now));
        boolean today = day.equals(p.getString(DAY, ""));
        int sent = today ? p.getInt(SENT, 0) : 0;
        Set<String> told = new LinkedHashSet<>();
        if (today) told.addAll(Arrays.asList(p.getString(TOLD, "").split("\n")));
        List<String> said = new ArrayList<>();
        for (Map.Entry<String, String> e : wrong.entrySet()) if (told.add(e.getKey())) said.add(e.getValue());
        if (!said.isEmpty()) {
            // enough for today: these go tomorrow
            if (sent >= MOST) return;
            String title = "by itself: " + said.get(0) + (said.size() > 1 ? ", and " + (said.size() - 1) + " more" : "");
            StringBuilder b = new StringBuilder("SENT BY ITSELF\n");
            for (String s : said) b.append(s).append('\n');
            if (!Trouble.send(c, PublicReport.clean(title), PublicReport.clean(b.toString()))) {
                notBefore = SystemClock.elapsedRealtime() + AGAIN_MS;
                return;
            }
            sent++;
        }
        StringBuilder keys = new StringBuilder();
        for (String k : told) if (!k.isEmpty()) keys.append(k).append('\n');
        p.edit().putLong(FROM, now).putString(DAY, day).putInt(SENT, sent).putString(TOLD, keys.toString()).apply();
    }

    /** What went wrong with what was played since {@code from}: never what it was, only its kind and the add-on's name. */
    static Map<String, String> plays(List<PlayLog.Try> all, long from) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < all.size(); i++) {
            PlayLog.Try t = all.get(i);
            if (t.at < from) continue;
            String of = t.kind + (t.addon.isEmpty() ? "" : " from " + t.addon);
            if (t.failed()) {
                boolean other = false;
                for (int k = i + 1; k < all.size() && !other; k++) {
                    PlayLog.Try o = all.get(k);
                    other = !o.failed() && o.kind.equals(t.kind) && o.at - t.at <= PASSED_OVER_MS;
                }
                if (!other) out.put("open|" + of, of + " didn't open");
            } else if (t.stops >= 5 || t.stoppedMs >= 30_000) {
                out.put("stops|" + of, of + " stopped to load " + t.stops + " times, " + String.format(Locale.ROOT, "%.1f", t.stoppedMs / 1000f) + " s in all");
            }
        }
        return out;
    }
}
