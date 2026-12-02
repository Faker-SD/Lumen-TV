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
        line = Ui.text(hub, 13, Ui.bold, PlayHub.INK);
        line.setText(p.year);
        words.addView(line, PlayHub.lp(-1, -2, 0, 16, 0, 0));
        // its ratings as badges under the year, as Vesper shows them (IMDb's yellow)
        ratings = new LinearLayout(hub);
        ratings.setGravity(Gravity.CENTER_VERTICAL);
        ratings.setVisibility(View.GONE);
        words.addView(ratings, PlayHub.lp(-2, -2, 0, 8, 0, 0));
        genres = Ui.text(hub, 12, Ui.medium, PlayHub.SOFT);
        words.addView(genres, PlayHub.lp(-1, -2, 0, 8, 0, 0));
        about = Ui.text(hub, 13, Ui.regular, 0xD9FFFFFF);
        about.setSingleLine(false);
        about.setMaxLines(4);
        about.setLineSpacing(0, 1.25f);
        about.setEllipsize(TextUtils.TruncateAt.END);
        about.setText(p.raw.optString("description", ""));
        words.addView(about, PlayHub.lp(-1, -2, 0, 12, 0, 0));
        buttons = new LinearLayout(hub);
        // room round them: a round button growing in focus was cut at its edge (owner, 2026-12-01)
        buttons.setClipChildren(false);
        buttons.setClipToPadding(false);
        buttons.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        words.setClipChildren(false);
        words.setClipToPadding(false);
        words.addView(buttons, PlayHub.lp(-1, -2, 0, 22, 0, 0));
        below = new LinearLayout(hub);
        below.setOrientation(LinearLayout.VERTICAL);
        col.addView(below, PlayHub.lp(-1, -2, 0, 26, 0, 0));
        hub.art.into(back, PlayHub.sharper(p.poster), Ui.dp(320));
        // Watch is there from the start: a film plays even before its details have come
        final Progress.Entry was = Progress.of(hub, p.id);
        if (!p.type.equals("series")) buttons.addView(primary(was != null
                ? hub.getString(R.string.cw_resume) + "  ·  " + Progress.left(hub, was)
                : hub.getString(R.string.play_watch_now), () -> hub.watch(was != null ? was : entry(p.type, p.id, p.name, "", p.poster))));
        load();
    }

    View view() {
        return page;
    }

    /** Watch: white, the one button that stands out. */
    private TextView primary(String text, Runnable go) {
        TextView b = hub.button("▶  " + text, false, go);
        // smaller, as Nuvio's (owner, 2026-12-01)
        b.setTextSize(13);
        b.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(22), Ui.dp(10));
        b.setBackground(PlayHub.pill(0xF2FFFFFF, 26));
        b.setTextColor(0xFF111111);
        b.setOnFocusChangeListener((v, has) -> {
            b.setBackground(PlayHub.pill(has ? Ui.RING_TOP : 0xD9FFFFFF, 26));
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
        });
        return b;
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
        if (m != null) {
            name.setText(m.name);
            if (!m.background.isEmpty()) hub.art.into(back, m.background, Ui.dp(960));
            // the film's picture behind the player's Loading (owner, 2026-11-29)
            PlayVideo.cover = !m.background.isEmpty() ? m.background : m.poster;
            PlayVideo.coverId = m.id;
            if (!m.logo.isEmpty()) {
                logo.setVisibility(View.VISIBLE);
                hub.art.into(logo, m.logo, Ui.dp(340));
                // the name stays until the logo has come, and comes back if it never does
                logo.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> name.setVisibility(logo.getDrawable() != null ? View.GONE : View.VISIBLE));
            }
            List<String> bits = new ArrayList<>();
            for (String s : new String[]{m.year, m.runtime}) if (!s.isEmpty()) bits.add(s);
            ratings.removeAllViews();
            if (!m.rating.isEmpty()) badge("IMDb", m.rating, 0xFFF5C518, 0xFF000000);
            String tmdb = m.raw.optString("tmdbRating", "");
            if (!tmdb.isEmpty()) badge("TMDB", tmdb, 0xFF01B4E4, 0xFF001A26);
            ratings.setVisibility(ratings.getChildCount() > 0 ? View.VISIBLE : View.GONE);
            // the rest from MDBList with the owner's key, as on the phone: TMDB, RT, Popcorn, Metacritic, Letterboxd
            final String rid = m.raw.optString("imdb_id", m.id), rtype = m.type, had = tmdb;
            final android.content.Context rapp = hub.getApplicationContext();
            if (!Mdblist.key(rapp).isEmpty()) new SafeThread(() -> {
                final java.util.Map<String, String> got = Mdblist.ratings(rapp, rid, rtype);
                if (got.isEmpty()) return;
                hub.main.post(() -> {
                    if (hub.isDestroyed()) return;
                    if (had.isEmpty() && got.containsKey("TMDB")) badge("TMDB", got.get("TMDB"), 0xFF01B4E4, 0xFF001A26);
                    if (got.containsKey("RT")) badge("RT", got.get("RT"), 0xFFFA320A, 0xFFFFFFFF);
                    if (got.containsKey("Popcorn")) badge("Popcorn", got.get("Popcorn"), 0xFFFA320A, 0xFFFFFFFF);
                    if (got.containsKey("Metacritic")) badge("Metacritic", got.get("Metacritic"), 0xFFFFCC33, 0xFF000000);
                    if (got.containsKey("Letterboxd")) badge("Letterboxd", got.get("Letterboxd"), 0xFF40BCF4, 0xFF000000);
                    if (got.containsKey("Rated")) badge(got.get("Rated"), "", 0x33FFFFFF, 0xFFFFFFFF);
                    ratings.setVisibility(ratings.getChildCount() > 0 ? View.VISIBLE : View.GONE);
                });
            }, "ratings").start();
            line.setText(TextUtils.join("   ·   ", bits));
            String director = names(m.raw.optJSONArray("director"), 2);
            genres.setText(m.genres + (director.isEmpty() ? "" : (m.genres.isEmpty() ? "" : "   ·   ") + hub.getString(R.string.play_director, director)));
            if (!m.description.isEmpty()) about.setText(m.description);
        }
        boolean series = m != null && !m.videos.isEmpty() && !p.type.equals("movie");
        View first = buttons.getChildCount() > 0 ? buttons.getChildAt(0) : null;
        if (series) {
            // the one after the last watched (Friends at S6 E8 offered S1 E1), else the first
            final Stremio.Video after = Seen.next(hub, m);
            final Stremio.Video next = after != null ? after : firstEpisode(m);
            final Progress.Entry left = Progress.of(hub, p.id);
            View w = left != null && left.type.equals(m.type)
                    ? primary(hub.getString(R.string.cw_resume) + "  " + left.what + "  ·  " + Progress.left(hub, left), () -> hub.watch(left))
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
                    } catch (org.json.JSONException ignored) {
                        return;
                    }
                    saveB[0].setImageResource(on ? R.drawable.ic_star_filled : R.drawable.ic_star);
                    saveB[0].setTag(on);
                    if (!saveB[0].hasFocus()) saveB[0].setColorFilter(on ? 0xFFF5C518 : 0xFFFFFFFF);
                });
        saveB[0].setTag(Shelves.saved(hub, p.id));
        if (Shelves.saved(hub, p.id)) saveB[0].setColorFilter(0xFFF5C518);
        // watched or not, as Nuvio's eye (owner, 2026-12-01): a film marked by hand
        if (!series) {
            final ImageView[] eye = new ImageView[1];
            eye[0] = round(Seen.done(Seen.of(hub, p.id)) ? R.drawable.ic_eye : R.drawable.ic_eye_off, "", () -> {
                boolean on = !Seen.done(Seen.of(hub, p.id));
                Seen.mark(hub, p.id, p.id, on);
                if (on) Progress.forget(hub, p.id);
                eye[0].setImageResource(on ? R.drawable.ic_eye : R.drawable.ic_eye_off);
                android.widget.Toast.makeText(hub, on ? R.string.ep_mark_watched : R.string.ep_mark_unwatched, android.widget.Toast.LENGTH_SHORT).show();
            });
        }
        // the trailer, as Nuvio's third button
        final String yt = m != null ? firstTrailer(m.raw) : null;
        if (yt != null) round(R.drawable.mi_play_circle, "", () -> hub.openUri("https://www.youtube.com/watch?v=" + yt));
        // kept on the TV to watch later, as Vesper's Download
        if (!series && Downloads.ON_THIS_DEVICE) round(R.drawable.mi_download, hub.getString(R.string.dl_button), () -> hub.download(entry(p.type, p.id, title, "", poster)));
        if (Progress.of(hub, p.id) != null) round(R.drawable.mi_check, hub.getString(R.string.cw_remove), () -> {
            Progress.forget(hub, p.id);
            android.widget.Toast.makeText(hub, R.string.cw_removed, android.widget.Toast.LENGTH_SHORT).show();
        });
        // no Stremio or Nuvio buttons here (owner, 2026-11-28): Lumen plays it itself
        if (series) {
            Progress.Entry lp = Progress.of(hub, p.id);
            Stremio.Video at = Seen.next(hub, m);
            int season = at != null ? at.season : -1;
            if (lp != null) for (Stremio.Video v : m.videos) if (v.id.equals(lp.videoId)) season = v.season;
            seasons(m, title, poster, season);
        }
        if (m != null) {
            // the trailers after the cast, also when the faces come a moment later
            if (!cast(m.raw)) trailers(m.raw);
            like(m);
        }
        if (first != null && !first.hasFocus()) first.requestFocus();
    }

    /** A rating as a badge: the source's name on its colour, the value after it. */
    private void badge(String who, String value, int bg, int ink) {
        LinearLayout b = new LinearLayout(hub);
        b.setGravity(Gravity.CENTER_VERTICAL);
        TextView w = Ui.text(hub, 10, Ui.heavy, ink);
        w.setText(who);
        w.setPadding(Ui.dp(5), Ui.dp(1), Ui.dp(5), Ui.dp(1));
        w.setBackground(PlayHub.pill(bg, 4));
        b.addView(w);
        TextView v = Ui.text(hub, 12.5f, Ui.bold, PlayHub.INK);
        v.setText(value);
        b.addView(v, PlayHub.lp(-2, -2, 6, 0, 0, 0));
        ratings.addView(b, PlayHub.lp(-2, -2, 0, 0, 14, 0));
    }

    /** A round icon button in the row after Play; its name said under focus, as a hint. */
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
        buttons.addView(b, PlayHub.lp(Ui.dp(46), Ui.dp(46), 12, 0, 0, 0));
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
        HorizontalScrollView hs = new Smooth.Horizontal(hub);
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

    private void seasons(Stremio.Meta m, String title, String poster, int openSeason) {
        heading(hub.getString(R.string.play_episodes));
        LinearLayout row = strip();
        final LinearLayout list = new LinearLayout(hub);
        list.setOrientation(LinearLayout.VERTICAL);
        below.addView(list, PlayHub.lp(-1, -2, 0, 10, 0, 0));
        for (final int season : m.seasons()) {
            String label = season == 0 ? hub.getString(R.string.play_specials) : hub.getString(R.string.play_season, season);
            row.addView(hub.button(label, false, () -> {
                list.removeAllViews();
                for (Stremio.Video v : m.videos) {
                    if (v.season != season) continue;
                    String ep = (v.episode > 0 ? hub.getString(R.string.play_episode, v.episode) + "   " : "") + v.title;
                    String when = v.released.length() >= 10 ? v.released.substring(0, 10) : v.released;
                    String sub = v.overview.isEmpty() ? when : when + (when.isEmpty() ? "" : "  ·  ") + v.overview;
                    final String what = season > 0 && v.episode > 0 ? "S" + season + " E" + v.episode : ep.trim();
                    // watched: ✓; begun: how much is left, and a line under its picture as far as it went
                    long[] w = Seen.of(hub, v.id);
                    boolean done = Seen.done(w);
                    if (done) sub = hub.getString(R.string.ep_watched) + (sub.isEmpty() ? "" : "  ·  " + sub);
                    else if (w != null && w[0] > 0) sub = hub.getString(R.string.cw_left_min, Math.max(1, (w[1] - w[0]) / 60_000)) + (sub.isEmpty() ? "" : "  ·  " + sub);
                    View r = hub.listRow(ep.trim().isEmpty() ? v.id : ep.trim(), sub, v.thumbnail, () -> hub.watch(entry(m.type, v.id, title, what, poster)));
                    if (w != null && w[1] > 0) bar(r, done ? 1f : (float) w[0] / w[1]);
                    list.addView(r);
                }
            }));
        }
        int open = 0;
        java.util.List<Integer> ss = m.seasons();
        if (openSeason >= 0 && ss.indexOf(openSeason) >= 0) open = ss.indexOf(openSeason);
        if (row.getChildCount() > open) row.getChildAt(open).performClick();
    }

    /** A line along the bottom of an episode's picture: how far it went (all of it when watched). */
    private void bar(View row, float part) {
        if (!(row instanceof LinearLayout)) return;
        LinearLayout r = (LinearLayout) row;
        View img = r.getChildAt(0);
        if (!(img instanceof ImageView) || img.getLayoutParams().width <= 0) return;
        android.view.ViewGroup.LayoutParams il = img.getLayoutParams();
        r.removeViewAt(0);
        android.widget.FrameLayout box = new android.widget.FrameLayout(hub);
        box.addView(img, new android.widget.FrameLayout.LayoutParams(-1, -1));
        View track = new View(hub);
        track.setBackgroundColor(0x66000000);
        box.addView(track, new android.widget.FrameLayout.LayoutParams(-1, Ui.dp(4), Gravity.BOTTOM));
        View fill = new View(hub);
        fill.setBackgroundColor(0xFF2F8CFF);
        box.addView(fill, new android.widget.FrameLayout.LayoutParams((int) (il.width * Math.max(0.04f, Math.min(1f, part))), Ui.dp(4), Gravity.BOTTOM | Gravity.START));
        r.addView(box, 0, il);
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
