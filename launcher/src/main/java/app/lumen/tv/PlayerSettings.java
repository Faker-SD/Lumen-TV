package app.lumen.tv;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * The player's own settings, from a key on its bar (the owner, 2026-12-23: as the other app has them in its player,
 * not only in Settings → Movies): languages, subtitles, the end of an episode, the controls. Each opens its
 * choices; picked, it applies and the list comes back. The same settings as Settings → Movies keeps.
 */
final class PlayerSettings {
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private PlayerSettings() {
    }

    static void open(final PlayVideo pv) {
        final SharedPreferences sp = Prefs.of(pv);
        final String[] codes = new String[SourceRules.LANGS.length + 1];
        final String[] langs = new String[codes.length];
        codes[0] = "";
        langs[0] = pv.getString(R.string.ws_automatic);
        for (int i = 0; i < SourceRules.LANGS.length; i++) {
            codes[i + 1] = SourceRules.LANGS[i];
            langs[i + 1] = PlayerSubs.name(pv, SourceRules.LANGS[i]);
        }
        final String[] next = {pv.getString(R.string.set_next_auto), pv.getString(R.string.set_next_ask_c), pv.getString(R.string.set_next_off)};
        final String[] still = {pv.getString(R.string.set_next_off), pv.getString(R.string.set_still_1), pv.getString(R.string.set_still_2), pv.getString(R.string.set_still_3)};
        final String[] skip = {pv.getString(R.string.set_skip_button), pv.getString(R.string.set_skip_auto), pv.getString(R.string.set_next_off)};
        final String[] onOff = {pv.getString(R.string.on), pv.getString(R.string.off)};
        final int[] hides = {3000, 4000, 6000, 10000};
        final String[] hideNames = {"3 s", "4 s", "6 s", "10 s"};

        int audio = Math.max(0, java.util.Arrays.asList(codes).indexOf(sp.getString(PlayVideo.AUDIO_LANG, "")));
        int sub = Math.max(0, java.util.Arrays.asList(codes).indexOf(sp.getString(PlayVideo.SUB_LANG, "")));
        int nm = Math.max(0, Math.min(2, sp.getInt(PlayVideo.NEXT_MODE, 0)));
        int st = Math.max(0, Math.min(3, sp.getInt(PlayVideo.STILL_AFTER, 0)));
        int sk = Math.max(0, Math.min(2, sp.getInt(Segments.MODE, 0)));
        int hideAt = 1;
        for (int i = 0; i < hides.length; i++) if (hides[i] == sp.getInt(PlayVideo.HIDE_MS, 4000)) hideAt = i;
        boolean autoSubs = sp.getBoolean(PlayVideo.SUB_AUTO, false);

        final List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{pv.getString(R.string.ws_audio_lang), langs[audio]});
        rows.add(new String[]{pv.getString(R.string.ws_sub_lang), langs[sub]});
        rows.add(new String[]{pv.getString(R.string.ws_sub_auto), autoSubs ? onOff[0] : onOff[1]});
        rows.add(new String[]{pv.getString(R.string.pc_subs) + "  \u00b7  " + pv.getString(R.string.ps_style), ""});
        rows.add(new String[]{pv.getString(R.string.set_next_mode), next[nm]});
        rows.add(new String[]{pv.getString(R.string.set_still), still[st]});
        rows.add(new String[]{pv.getString(R.string.set_skip_mode), skip[sk]});
        rows.add(new String[]{pv.getString(R.string.pls_controls_hide), hideNames[hideAt]});
        final int fAudio = audio, fSub = sub, fNm = nm, fSt = st, fSk = sk, fHide = hideAt;
        pv.panels.pick("player-settings", pv.getString(R.string.pls_title), rows, -1, i -> {
            switch (i) {
                case 0:
                    choose(pv, rows.get(0)[0], langs, fAudio, k -> sp.edit().putString(PlayVideo.AUDIO_LANG, codes[k]).apply());
                    break;
                case 1:
                    choose(pv, rows.get(1)[0], langs, fSub, k -> sp.edit().putString(PlayVideo.SUB_LANG, codes[k]).apply());
                    break;
                case 2:
                    choose(pv, rows.get(2)[0], onOff, autoSubs ? 0 : 1, k -> sp.edit().putBoolean(PlayVideo.SUB_AUTO, k == 0).apply());
                    break;
                case 3:
                    // the subtitles' own panel, with their style
                    MAIN.post(pv.panels::subtitles);
                    break;
                case 4:
                    choose(pv, rows.get(4)[0], next, fNm, k -> sp.edit().putInt(PlayVideo.NEXT_MODE, k).apply());
                    break;
                case 5:
                    choose(pv, rows.get(5)[0], still, fSt, k -> sp.edit().putInt(PlayVideo.STILL_AFTER, k).apply());
                    break;
                case 6:
                    choose(pv, rows.get(6)[0], skip, fSk, k -> sp.edit().putInt(Segments.MODE, k).apply());
                    break;
                default:
                    choose(pv, rows.get(7)[0], hideNames, fHide, k -> sp.edit().putInt(PlayVideo.HIDE_MS, hides[k]).apply());
                    break;
            }
        });
    }

    /** One setting's choices; picked, it's kept and the settings list comes back. */
    private static void choose(final PlayVideo pv, String title, String[] names, int at, final PlayerPanels.Choose then) {
        List<String[]> rows = new ArrayList<>();
        for (String n : names) rows.add(new String[]{n, ""});
        MAIN.post(() -> pv.panels.pick("player-setting", title, rows, at, k -> {
            then.at(k);
            MAIN.post(() -> open(pv));
        }));
    }
}
