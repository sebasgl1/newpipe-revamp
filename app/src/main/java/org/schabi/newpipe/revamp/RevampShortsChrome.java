package org.schabi.newpipe.revamp;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.google.android.material.tabs.TabLayout;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.ThemeHelper;

/**
 * NewPipe Revamp: what changes around the Shorts player, like in the YouTube app.
 * While Shorts are on screen the top toolbar is hidden (the player has its own title and
 * search button), and the status bar and the bottom navigation bar turn black, also in the
 * light theme. Leaving Shorts puts everything back.
 */
public final class RevampShortsChrome {
    /** Top margin of the page area under the toolbar, saved while the toolbar is hidden. */
    private static int savedTopMargin = -1;

    private RevampShortsChrome() { }

    public static void enter(@Nullable final Activity activity) {
        if (activity == null) {
            return;
        }
        final View toolbar = activity.findViewById(R.id.toolbar_layout);
        if (toolbar != null) {
            toolbar.setVisibility(View.GONE);
        }
        final View holder = activity.findViewById(R.id.fragment_holder);
        if (holder != null && holder.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            final ViewGroup.MarginLayoutParams p =
                    (ViewGroup.MarginLayoutParams) holder.getLayoutParams();
            if (p.topMargin > 0) {
                savedTopMargin = p.topMargin;
                p.topMargin = 0;
                holder.setLayoutParams(p);
            }
        }
        activity.getWindow().setStatusBarColor(Color.BLACK);
        final View decor = activity.getWindow().getDecorView();
        decor.setSystemUiVisibility(
                decor.getSystemUiVisibility() & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        final View bar = activity.findViewById(R.id.main_tab_layout);
        if (bar instanceof TabLayout && isAtBottom(bar)) {
            styleBottomBar((TabLayout) bar, true);
        }
    }

    public static void exit(@Nullable final Activity activity) {
        if (activity == null) {
            return;
        }
        final View toolbar = activity.findViewById(R.id.toolbar_layout);
        if (toolbar != null) {
            toolbar.setVisibility(View.VISIBLE);
        }
        final View holder = activity.findViewById(R.id.fragment_holder);
        if (savedTopMargin > 0 && holder != null
                && holder.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            final ViewGroup.MarginLayoutParams p =
                    (ViewGroup.MarginLayoutParams) holder.getLayoutParams();
            p.topMargin = savedTopMargin;
            holder.setLayoutParams(p);
        }
        activity.getWindow().setStatusBarColor(
                ThemeHelper.resolveColorFromAttr(activity, android.R.attr.statusBarColor));
        final View decor = activity.getWindow().getDecorView();
        if (ThemeHelper.isLightThemeSelected(activity)) {
            decor.setSystemUiVisibility(
                    decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        final View bar = activity.findViewById(R.id.main_tab_layout);
        if (bar instanceof TabLayout && isAtBottom(bar)) {
            styleBottomBar((TabLayout) bar, false);
        }
    }

    private static boolean isAtBottom(@NonNull final View bar) {
        return bar.getLayoutParams() instanceof RelativeLayout.LayoutParams
                && ((RelativeLayout.LayoutParams) bar.getLayoutParams())
                .getRule(RelativeLayout.ALIGN_PARENT_BOTTOM) != 0;
    }

    /* Colours of the bottom navigation bar: the app's colours, or black for Shorts. */
    public static void styleBottomBar(@NonNull final TabLayout bar, final boolean dark) {
        final Context ctx = bar.getContext();
        bar.setBackgroundColor(dark ? Color.BLACK
                : ThemeHelper.resolveColorFromAttr(ctx, android.R.attr.windowBackground));
        final int color = dark ? Color.WHITE
                : ThemeHelper.resolveColorFromAttr(ctx, android.R.attr.colorAccent);
        final int dim = ColorUtils.setAlphaComponent(color, 150);
        bar.setTabRippleColor(ColorStateList.valueOf(color).withAlpha(32));
        bar.setTabIconTint(new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {}}, new int[]{color, dim}));
        bar.setTabTextColors(dim, color);
        // Color.TRANSPARENT (0) means "no tint" for TabLayout and would show the white
        // indicator line; a transparent white really hides it
        bar.setSelectedTabIndicatorColor(0x00FFFFFF);
    }
}
