package org.schabi.newpipe.revamp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;

import io.reactivex.rxjava3.disposables.CompositeDisposable;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.NavigationHelper;

/**
 * NewPipe Revamp: top of the "Tú" tab, like the YouTube app: the history shelf,
 * shortcuts (Historial, Descargas, Configuración) and the "Playlists" heading.
 */
public final class RevampYouHeader {
    private final LinearLayout root;
    private final RevampHistoryShelf shelf;
    private TextView heading;
    private final CompositeDisposable opening = new CompositeDisposable();

    private RevampYouHeader(final LinearLayout root, final RevampHistoryShelf shelf) {
        this.root = root;
        this.shelf = shelf;
    }

    /**
     * Shows the "Playlists" heading only when there are playlists under it.
     *
     * @param has whether there are bookmarked or local playlists
     */
    public void setHasPlaylists(final boolean has) {
        if (heading != null) {
            heading.setVisibility(has ? View.VISIBLE : View.GONE);
        }
    }

    @NonNull
    public LinearLayout getView() {
        return root;
    }

    public void dispose() {
        shelf.dispose();
        opening.clear();
    }

    @NonNull
    public static RevampYouHeader create(@NonNull final Activity activity,
                                         @NonNull final ViewGroup parent,
                                         @NonNull final FragmentManager fm) {
        final Context ctx = activity;
        final float dp = ctx.getResources().getDisplayMetrics().density;
        final LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final RevampHistoryShelf shelf = RevampHistoryShelf.create(ctx, root, fm, false,
                ctx.getString(R.string.title_activity_history),
                () -> NavigationHelper.openStatisticFragment(fm));
        root.addView(shelf.getView());
        final RevampYouHeader header = new RevampYouHeader(root, shelf);

        // shortcuts row
        final HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding((int) (12 * dp), (int) (4 * dp), (int) (12 * dp), (int) (8 * dp));
        final LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(pill(ctx, dp, R.drawable.ic_history, R.string.title_activity_history,
                () -> NavigationHelper.openStatisticFragment(fm)));
        row.addView(pill(ctx, dp, R.drawable.ic_watch_later, R.string.revamp_watch_later_playlist,
                () -> header.opening.add(RevampLocalList.WATCH_LATER.open(ctx, fm))));
        row.addView(pill(ctx, dp, R.drawable.ic_thumb_up, R.string.revamp_liked_playlist,
                () -> header.opening.add(RevampLocalList.LIKED.open(ctx, fm))));
        row.addView(pill(ctx, dp, R.drawable.ic_file_download, R.string.downloads,
                () -> NavigationHelper.openDownloads(activity)));
        row.addView(pill(ctx, dp, R.drawable.ic_settings, R.string.settings,
                () -> NavigationHelper.openSettings(ctx)));
        scroll.addView(row);
        root.addView(scroll);

        // "Playlists" heading above the bookmarked playlists
        final TextView playlistsTitle = new TextView(ctx);
        header.heading = playlistsTitle;
        playlistsTitle.setVisibility(View.GONE); // until we know there are playlists
        playlistsTitle.setText(R.string.revamp_playlists);
        playlistsTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        playlistsTitle.setTypeface(Typeface.DEFAULT_BOLD);
        playlistsTitle.setTextColor(ContextCompat.getColorStateList(ctx,
                resolveRes(ctx, android.R.attr.textColorPrimary)));
        playlistsTitle.setPadding((int) (12 * dp), (int) (12 * dp), (int) (12 * dp),
                (int) (4 * dp));
        root.addView(playlistsTitle);
        return header;
    }

    private static TextView pill(final Context ctx, final float dp, @DrawableRes final int icon,
                                 @StringRes final int text, final Runnable action) {
        final TextView v = new TextView(ctx);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0);
        v.setCompoundDrawablePadding((int) (6 * dp));
        v.setPadding((int) (12 * dp), 0, (int) (14 * dp), 0);
        v.setBackgroundResource(R.drawable.revamp_pill_bg);
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (36 * dp));
        lp.setMarginEnd((int) (8 * dp));
        v.setLayoutParams(lp);
        v.setOnClickListener(x -> action.run());
        return v;
    }

    private static int resolveRes(final Context ctx, final int attr) {
        final TypedValue tv = new TypedValue();
        ctx.getTheme().resolveAttribute(attr, tv, true);
        return tv.resourceId != 0 ? tv.resourceId : android.R.color.primary_text_dark;
    }
}
