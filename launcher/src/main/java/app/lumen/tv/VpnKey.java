package app.lumen.tv;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Sports' VPN key (the owner, 2026-12-07, to try): whether a VPN is on now, and a press opens the VPN app the person
 * picked from their own apps. Lumen names, recommends and switches on none: Android lets only that app, or the
 * person, connect it.
 */
final class VpnKey {
    static final String APP = "vpn_app";

    private VpnKey() {
    }

    /** A VPN carries this TV's traffic now. */
    static boolean on(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    /** The app picked opens; none picked yet (or gone): the list to pick from first. */
    static void open(Activity a) {
        String pkg = Prefs.of(a).getString(APP, "");
        Intent i = pkg.isEmpty() ? null : launch(a, pkg);
        if (i == null) {
            pick(a, true);
            return;
        }
        try {
            a.startActivity(i);
        } catch (RuntimeException e) {
            pick(a, true);
        }
    }

    /** The person's own apps, by name: the one picked is kept, and opened if {@code thenOpen}. */
    static void pick(final Activity a, final boolean thenOpen) {
        PackageManager pm = a.getPackageManager();
        TreeMap<String, String> apps = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            for (ResolveInfo r : pm.queryIntentActivities(q, 0)) {
                String p = r.activityInfo.packageName;
                if (p.equals(a.getPackageName())) continue;
                apps.put(String.valueOf(r.loadLabel(pm)).trim(), p);
            }
        }
        final List<String> names = new ArrayList<>(apps.keySet());
        final List<String> pkgs = new ArrayList<>(apps.values());
        String now = Prefs.of(a).getString(APP, "");
        int at = pkgs.indexOf(now);
        TvPicker.show(a, a.getString(R.string.vpn_pick), names.toArray(new String[0]), at, w -> {
            Prefs.of(a).edit().putString(APP, pkgs.get(w)).apply();
            if (thenOpen) open(a);
        });
    }

    private static Intent launch(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        if (i != null) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /** The key's words: a dot and whether it is on. */
    /** Just the words, for a key that draws its own shield, as the phone's. */
    static String word(Context c) {
        return c.getString(on(c) ? R.string.vpn_on : R.string.vpn_off);
    }

    static String label(Context c) {
        return on(c) ? "●  " + c.getString(R.string.vpn_on) : "○  " + c.getString(R.string.vpn_off);
    }
}
