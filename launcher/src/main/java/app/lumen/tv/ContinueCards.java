package app.lumen.tv;

import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Continue watching as wide cards (owner, 2026-12-01, as Nuvio's): the episode's own picture, how long is
 * left at the top right, the episode, the series and the episode's name at the bottom, and a blue line as
 * far as it went.
 */
final class ContinueCards {
    private ContinueCards() { }

    /** Each title's details once a session: its episodes' pictures and names. */
    private static final Map<String, Stremio.Meta> METAS = new ConcurrentHashMap<>();

    static View card(final PlayHub hub, final Progress.Entry e, Runnable click) {
        // as big as Continue watching's size in Settings → Movies (small 240, medium 300, large 350 wide)
        final int W = Math.round(PlayHub.cwPosterW(hub) * 300f / 112f), H = W * 9 / 16;
        final FrameLayout card = new FrameLayout(hub);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xFF1C1F26);
        shape.setCornerRadius(Ui.dpf(14));
        card.setBackground(shape);
        card.setClipToOutline(true);
        final ImageView img = new ImageView(hub);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(img, new FrameLayout.LayoutParams(-1, -1));
        String first = e.metaId.startsWith("tt") ? "https://images.metahub.space/background/medium/" + e.metaId + "/img" : e.poster;
        hub.art.into(img, first, Ui.dp(W));
        // dark towards the bottom, for the words
        View shade = new View(hub);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x33000000, 0xE6000000}));
        card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        // how long is left
        TextView left = Ui.text(hub, 11.5f, Ui.bold, 0xFFFFFFFF);
        left.setText(Progress.left(hub, e));
        left.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
        left.setBackground(PlayHub.pill(0xB3000000, 9));
        FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        ll.setMargins(0, Ui.dp(10), Ui.dp(10), 0);
        card.addView(left, ll);
        // the episode, the series, the episode's name
        LinearLayout words = new LinearLayout(hub);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView ep = Ui.text(hub, 11, Ui.bold, 0xCCFFFFFF);
        String what = e.what == null ? "" : e.what.split(" ·")[0].trim();
        ep.setText(what);
        ep.setVisibility(what.isEmpty() ? View.GONE : View.VISIBLE);
        words.addView(ep);
        TextView name = Ui.text(hub, 15, Ui.heavy, 0xFFFFFFFF);
        name.setText(e.name);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(name);
        final TextView title = Ui.text(hub, 11.5f, Ui.semibold, 0xB3FFFFFF);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setVisibility(View.GONE);
        words.addView(title);
        FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        wl.setMargins(Ui.dp(14), 0, Ui.dp(14), Ui.dp(14));
        card.addView(words, wl);
        // how far along, in blue
        View track = new View(hub);
        track.setBackgroundColor(0x40FFFFFF);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-1, Ui.dp(4), Gravity.BOTTOM);
        card.addView(track, tl);
        View fill = new View(hub);
        fill.setBackgroundColor(0xFF2F8CFF);
        card.addView(fill, new FrameLayout.LayoutParams(Math.max(Ui.dp(6), Math.round(Ui.dp(W) * e.done())), Ui.dp(4), Gravity.BOTTOM | Gravity.START));

        card.setFocusable(true);
        card.setClickable(true);
        card.setOnClickListener(v -> click.run());
        View out = SportsPage.ringed(card, 14, 1.0f);
        out.setLayoutParams(PlayHub.lp(Ui.dp(W), Ui.dp(H), 0, 0, 16, 0));

        // an episode: its own picture and name, from the series' details
        if (e.type.equals("series") && e.videoId.contains(":")) {
            final android.content.Context app = hub.getApplicationContext();
            hub.net.execute(() -> {
                Stremio.Meta m = METAS.get(e.metaId);
                if (m == null) {
                    m = Stremio.meta(Stremio.installed(app), e.type, e.metaId);
                    if (m != null) METAS.put(e.metaId, m);
                }
                if (m == null) return;
                Stremio.Video v = null;
                for (Stremio.Video x : m.videos) if (x.id.equals(e.videoId)) v = x;
                if (v == null) return;
                final String thumb = v.thumbnail, t = v.title;
                hub.main.post(() -> {
                    if (hub.isDestroyed()) return;
                    if (thumb != null && !thumb.isEmpty()) hub.art.into(img, thumb, Ui.dp(W));
                    if (t != null && !t.isEmpty()) {
                        title.setText(t);
                        title.setVisibility(View.VISIBLE);
                    }
                });
            });
        }
        return out;
    }
}
