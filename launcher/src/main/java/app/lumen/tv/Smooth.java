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

        /** The page placed by its own code only (Movies' modern layout: a row at a time), not followed to focus. */
        boolean manual;

        @Override
        public boolean requestChildRectangleOnScreen(View child, Rect rect, boolean immediate) {
            // a card opening out asks to be shown whole: not here, the row stays where it was put
            if (manual) return false;
            return super.requestChildRectangleOnScreen(child, rect, immediate);
        }

        @Override
        public void requestChildFocus(View child, View focused) {
            if (manual) {
                // no scroll at all: the plain ScrollView would bring the card wholly into view, a few dp each time
                own = true;
                super.requestChildFocus(child, focused);
                own = false;
                return;
            }
            own = true;
            super.requestChildFocus(child, focused);
            own = false;
            if (focused == null || getHeight() == 0) return;
            focused.getDrawingRect(r);
            offsetDescendantRectToMyCoords(focused, r);
            int top = getScrollY(), h = getHeight(), edge = h / 4;
            // near the top of the page (Movies' spotlight and the row under it): the page stays at its top
            if (r.bottom <= h - edge / 2) {
                if (top != 0) glideTo(0);
                return;
            }
            int dy = 0;
            if (r.top < top + edge) dy = r.top - (top + edge);
            else if (r.bottom > top + h - edge) dy = Math.min(r.bottom - (top + h - edge), r.top - (top + edge));
            if (dy != 0) glideTo(top + dy);
        }

        private android.animation.ValueAnimator glide;

        /**
         * To {@code y} gliding, the further the longer and slowing at the end (owner, 2026-12-01: going down from
         * Movies' spotlight to Continue watching was a jolt); the system's own scroll was a quarter second whatever
         * the distance.
         */
        void glideTo(int y) {
            int max = Math.max(0, getChildCount() > 0 ? getChildAt(0).getHeight() - getHeight() : 0);
            final int to = Math.max(0, Math.min(max, y)), from = getScrollY();
            if (glide != null) glide.cancel();
            if (to == from) return;
            int far = Math.abs(to - from);
            glide = android.animation.ValueAnimator.ofInt(from, to);
            glide.setDuration(Math.max(260, Math.min(560, 200 + far / 2)));
            glide.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
            glide.addUpdateListener(a -> scrollTo(getScrollX(), (int) a.getAnimatedValue()));
            glide.start();
        }

        @Override
        protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            // nor while gliding: posters laid out mid-glide made the system jump to the card, and the glide pull
            // it back, a bounce at every row (the owner, 2026-12-03)
            return own || (glide != null && glide.isRunning()) ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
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

        /**
         * Left for a row above or below, a row goes back to its start, so a row come to again starts at its
         * first card and Left from there opens the menu (the owner, 2026-12-03: each row moved along had to be
         * walked back first).
         */
        /** Left and Right stay in this row at its ends, never dropping to the row below or above. */
        boolean keepRow;

        /** The card last in focus in this row: come back to from above or below, it's the one given focus. */
        private View last;

        private final android.view.ViewTreeObserver.OnGlobalFocusChangeListener leave = (was, now) -> {
            // a row of seasons or episodes stays where it was, and Up comes back to the episode left (the owner,
            // 2026-12-03: down to the cast and back up was episode 1 again)
            // every row keeps its place now: come back to it and it's where it was left (the owner, 2026-12-05:
            // "que se quede donde me quedé"), no longer walked back to its start
            if (inside(now)) last = now;
        };

        /** Come to from above or below, a row that keeps its place gives focus back to the card it last had. */
        @Override
        public void addFocusables(java.util.ArrayList<View> views, int direction, int mode) {
            View f = findFocus();
            if (f == null && last != null && last.isAttachedToWindow() && last.isShown() && inside(last)
                    && (direction == View.FOCUS_UP || direction == View.FOCUS_DOWN)) {
                views.add(last);
                return;
            }
            super.addFocusables(views, direction, mode);
        }

        @Override
        public View focusSearch(View focused, int direction) {
            View next = super.focusSearch(focused, direction);
            if (keepRow && (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) && focused != null && (next == null || !inside(next))) return focused;
            // any row: Right at its last card or Left at its first stays put rather than dropping into another row
            // (the owner, 2026-12-05: right at the end of Live TV went down into the films); Left still reaches
            // the menu, which isn't a row
            if ((direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) && focused != null && next != null && !inside(next) && inRow(next)) return focused;
            return next;
        }

        /** Every row inside {@code v} back to its first card, and its card kept forgotten. */
        static void resetAll(View v) {
            if (v instanceof Horizontal) {
                ((Horizontal) v).scrollTo(0, 0);
                ((Horizontal) v).last = null;
            }
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) resetAll(g.getChildAt(i));
            }
        }

        /** Whether {@code v} is in a row (another of these). */
        private static boolean inRow(View v) {
            if (v == null) return false;
            for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p instanceof HorizontalScrollView) return true;
            return false;
        }

        private boolean inside(View v) {
            // focus gone from everything (Settings opening over the page): nothing is inside (it was an error that
            // left Settings black: the owner, 2026-12-05)
            if (v == null) return false;
            for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == this) return true;
            return false;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            getViewTreeObserver().addOnGlobalFocusChangeListener(leave);
        }

        @Override
        protected void onDetachedFromWindow() {
            getViewTreeObserver().removeOnGlobalFocusChangeListener(leave);
            super.onDetachedFromWindow();
        }

        @Override
        public void requestChildFocus(View child, View focused) {
            own = true;
            super.requestChildFocus(child, focused);
            own = false;
            if (focused != null) last = focused;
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
