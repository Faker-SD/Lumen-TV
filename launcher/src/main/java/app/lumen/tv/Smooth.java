package app.lumen.tv;

import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * Scroll views that glide to what has focus instead of jumping, and keep it away from the edge
 * (a quarter of the way in), so moving between cards reads as one steady motion.
 */
final class Smooth {
    private Smooth() { }

    static final class Vertical extends ScrollView {
        private boolean own;
        private final Rect r = new Rect();

        Vertical(Context c) {
            super(c);
            setSmoothScrollingEnabled(true);
        }

        @Override
        public void requestChildFocus(View child, View focused) {
            own = true;
            super.requestChildFocus(child, focused);
            own = false;
            if (focused == null || getHeight() == 0) return;
            focused.getDrawingRect(r);
            offsetDescendantRectToMyCoords(focused, r);
            int top = getScrollY(), h = getHeight(), edge = h / 4;
            // near the top of the page (Movies' spotlight and the row under it): the page stays at its top
            if (r.bottom <= h - edge / 2) {
                if (top != 0) smoothScrollTo(0, 0);
                return;
            }
            int dy = 0;
            if (r.top < top + edge) dy = r.top - (top + edge);
            else if (r.bottom > top + h - edge) dy = Math.min(r.bottom - (top + h - edge), r.top - (top + edge));
            if (dy != 0) smoothScrollBy(0, dy);
        }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            return own ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
        }
    }

    static final class Horizontal extends HorizontalScrollView {
        private boolean own;
        private final Rect r = new Rect();

        Horizontal(Context c) {
            super(c);
            setSmoothScrollingEnabled(true);
            setHorizontalScrollBarEnabled(false);
        }

        @Override
        public void requestChildFocus(View child, View focused) {
            own = true;
            super.requestChildFocus(child, focused);
            own = false;
            if (focused == null || getWidth() == 0) return;
            focused.getDrawingRect(r);
            offsetDescendantRectToMyCoords(focused, r);
            int left = getScrollX(), w = getWidth(), edge = w / 5;
            int dx = 0;
            if (r.left < left + edge) dx = r.left - (left + edge);
            else if (r.right > left + w - edge) dx = r.right - (left + w - edge);
            if (dx != 0) smoothScrollBy(dx, 0);
        }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            return own ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
        }
    }
}
