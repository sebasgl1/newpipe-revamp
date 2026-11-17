package org.schabi.newpipe.revamp;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.R;

import java.lang.ref.WeakReference;

/**
 * NewPipe Revamp: places the mini player like the YouTube app does. On the main page (which
 * has the navigation bar at the bottom) the mini player sits right above the navigation bar;
 * on every other page it sits at the very bottom, as before.
 * <p>
 * The mini player is the top strip of the player sheet. To dock it above the navigation bar
 * the sheet is lifted by the bar's height and only that strip is drawn, so the bar below
 * stays visible and usable; the main page leaves a gap of the same height for it.
 * </p>
 */
public final class RevampMiniDock {
    private static WeakReference<View> mainPager = new WeakReference<>(null);
    private static int navBarHeight;
    private static boolean miniVisible;
    private static float slide;
    /** The mini player is docked above a navigation bar and not being opened. */
    private static boolean dockedCollapsed;

    private RevampMiniDock() { }

    /**
     * Called by the main page.
     *
     * @param pager  its view pager when the navigation bar is at the bottom, otherwise null
     * @param height the height of the navigation bar, in pixels
     */
    public static void setMainPage(@Nullable final Activity activity, @Nullable final View pager,
                                   final int height) {
        final View old = mainPager.get();
        if (old != null && old != pager) {
            setBottomMargin(old, 0);
        }
        mainPager = new WeakReference<>(pager);
        navBarHeight = height;
        apply(activity);
    }

    /* Forgets {@code page} if it is the one registered (it is going away). */
    public static void clearMainPage(@Nullable final Activity activity,
                                     @Nullable final View page) {
        if (page != null && mainPager.get() == page) {
            setMainPage(activity, null, 0);
        }
    }

    /* Called by the player: whether the mini player (or the open player) is showing. */
    public static void setMiniVisible(@Nullable final Activity activity, final boolean visible,
                                      final boolean expanded) {
        miniVisible = visible;
        slide = expanded ? 1f : 0f;
        apply(activity);
    }

    /* Called while the player sheet is dragged: 0 = mini player, 1 = fully open. */
    public static void setSlide(@Nullable final Activity activity, final float offset) {
        slide = Math.max(0f, Math.min(1f, offset));
        apply(activity);
    }

    private static void apply(@Nullable final Activity activity) {
        if (activity == null) {
            return;
        }
        final View holder = activity.findViewById(R.id.fragment_holder);
        final View sheet = activity.findViewById(R.id.fragment_player_holder);
        if (holder == null || sheet == null) {
            return;
        }
        final int mini = activity.getResources()
                .getDimensionPixelSize(R.dimen.mini_player_height);
        final View pager = mainPager.get();
        final boolean docked = miniVisible && pager != null && pager.isAttachedToWindow();

        // room for the mini player: inside the main page when docked, under the page otherwise
        final int padding = miniVisible && !docked ? mini : 0;
        if (holder.getPaddingBottom() != padding) {
            holder.setPadding(holder.getPaddingLeft(), holder.getPaddingTop(),
                    holder.getPaddingRight(), padding);
        }
        if (pager != null) {
            setBottomMargin(pager, docked ? mini : 0);
        }

        dockedCollapsed = docked && slide == 0f;
        sheet.setTranslationY(docked ? -navBarHeight * (1f - slide) : 0f);
        sheet.setClipBounds(docked && slide == 0f
                ? new Rect(0, 0, Math.max(sheet.getWidth(), 100000), mini) : null);
    }

    /**
     * Whether a touch at {@code y} (in the coordinates of the screen's root layout, whose
     * height is {@code parentHeight}) lands on the navigation bar under the docked mini player.
     * The player sheet covers that bar (only its top strip is drawn), so such touches must be
     * handed to the page instead.
     *
     * @param y            vertical position of the touch
     * @param parentHeight height of the root layout
     * @return true if the touch belongs to the navigation bar
     */
    public static boolean isOnNavigationBar(final float y, final int parentHeight) {
        return dockedCollapsed && miniVisible && navBarHeight > 0
                && y >= parentHeight - navBarHeight;
    }

    private static void setBottomMargin(@NonNull final View view, final int margin) {
        if (view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            final ViewGroup.MarginLayoutParams params =
                    (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin;
                view.setLayoutParams(params);
            }
        }
    }
}
