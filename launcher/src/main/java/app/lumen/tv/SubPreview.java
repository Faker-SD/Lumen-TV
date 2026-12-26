package app.lumen.tv;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/**
 * How subtitles will look, in small: a line over a picture, bright at one side and dark at the other, drawn by the
 * same code as the player's ({@link PlayerSubs#apply}), so a font, a size, a colour, the outline, the box and the
 * height show as they're picked (the owner, 2026-12-25: a preview at the right in every subtitle setting).
 */
final class SubPreview {
    /** The letters against the player's own size: a little larger than the picture is small, to be read from a sofa. */
    private static final float LETTERS = 0.6f;
    /** The screen the player lays subtitles out on, in dp: 960 × 540. */
    private static final float SCREEN_H = 540f, BOTTOM = 56f;

    private SubPreview() {
    }

    static View card(Context c, int heightDp) {
        FrameLayout box = new FrameLayout(c);
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFFE9C38F, 0xFF7C8FA6, 0xFF1B2634});
        box.setBackground(sky);
        box.setClipToOutline(true);
        box.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dpf(14));
            }
        });
        PlayerSubs.Style s = PlayerSubs.style(c);
        PlayerSubs.Outlined line = new PlayerSubs.Outlined(c);
        line.setGravity(Gravity.CENTER);
        PlayerSubs.apply(s, line);
        line.setTextSize(TypedValue.COMPLEX_UNIT_SP, s.size * LETTERS);
        line.setText(R.string.sub_sample);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        // as high up this picture as the player puts them up the screen
        float up = Math.max(10f, BOTTOM + s.pos * SCREEN_H / 100f) / SCREEN_H * heightDp;
        l.setMargins(Ui.dp(10), 0, Ui.dp(10), Ui.dp(Math.round(up)));
        box.addView(line, l);
        return box;
    }
}
