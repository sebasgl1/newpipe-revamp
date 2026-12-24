package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.ContextWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: a horizontal row of videos from the local history, like the YouTube app's
 * "Seguir viendo" shelf on Home and the history row of the "Tú" page.
 */
public final class RevampHistoryShelf {
    private static final int MAX_ITEMS = 20;

    private final View root;
    /* Videos currently in the row, to tell a real change from a progress update. */
    private List<String> shownUrls = new ArrayList<>();
    @Nullable
    private Disposable disposable;
    private boolean allowed = true;
    private boolean hasItems;

    private RevampHistoryShelf(final View root) {
        this.root = root;
    }

    /**
     * Shows or hides the row whatever its content (e.g. only on the "Para ti" chip).
     *
     * @param show whether the row may be shown
     */
    public void setAllowed(final boolean show) {
        allowed = show;
        updateVisibility();
    }

    private void updateVisibility() {
        root.setVisibility(allowed && hasItems ? View.VISIBLE : View.GONE);
    }

    @NonNull
    public View getView() {
        return root;
    }

    /**
     * @param onlyInProgress {@code true} = only videos left half-way ("Seguir viendo"),
     *                       {@code false} = the latest videos played ("Historial")
     * @param onSeeAll       action of the "Ver todo" button, or {@code null} to hide it
     */
    @NonNull
    public static RevampHistoryShelf create(@NonNull final Context context,
                                            @Nullable final ViewGroup parent,
                                            @NonNull final FragmentManager fm,
                                            final boolean onlyInProgress,
                                            @NonNull final String title,
                                            @Nullable final Runnable onSeeAll) {
        final View root = LayoutInflater.from(context)
                .inflate(R.layout.revamp_history_shelf, parent, false);
        final RevampHistoryShelf shelf = new RevampHistoryShelf(root);
        ((TextView) root.findViewById(R.id.revamp_shelf_title)).setText(title);
        final View more = root.findViewById(R.id.revamp_shelf_more);
        if (onSeeAll != null) {
            more.setVisibility(View.VISIBLE);
            more.setOnClickListener(v -> onSeeAll.run());
        }
        final LinearLayout row = root.findViewById(R.id.revamp_shelf_row);
        shelf.disposable = new HistoryRecordManager(context).getStreamStatistics()
                // the history changes every few seconds while a video plays, and it can be
                // long: at most once per second, and sorted away from the UI thread
                .throttleLatest(1, TimeUnit.SECONDS)
                .observeOn(Schedulers.computation())
                .map(all -> latest(all, onlyInProgress))
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(shown -> {
                    final List<String> urls = new ArrayList<>();
                    for (final StreamStatisticsEntry entry : shown) {
                        urls.add(entry.getStreamEntity().getUrl());
                    }
                    if (urls.equals(shelf.shownUrls)) {
                        // same videos: only refresh the red bars, keep the scroll position
                        for (int i = 0; i < shown.size() && i < row.getChildCount(); i++) {
                            final StreamStatisticsEntry entry = shown.get(i);
                            setProgress(row.getChildAt(i), entry.getProgressMillis(),
                                    entry.getStreamEntity().getDuration() * 1000);
                        }
                        return;
                    }
                    shelf.shownUrls = urls;
                    row.removeAllViews();
                    for (final StreamStatisticsEntry entry : shown) {
                        final StreamEntity s = entry.getStreamEntity();
                        row.addView(item(context, row, fm, s, entry.getProgressMillis(),
                                s.getDuration() * 1000));
                    }
                    shelf.hasItems = !shown.isEmpty();
                    shelf.updateVisibility();
                }, e -> {
                    shelf.hasItems = false;
                    shelf.updateVisibility();
                });
        return shelf;
    }

    /* The latest videos of the history that go in the row. */
    private static List<StreamStatisticsEntry> latest(final List<StreamStatisticsEntry> all,
                                                      final boolean onlyInProgress) {
        final List<StreamStatisticsEntry> list = new ArrayList<>(all);
        Collections.sort(list,
                (a, b) -> b.getLatestAccessDate().compareTo(a.getLatestAccessDate()));
        final List<StreamStatisticsEntry> shown = new ArrayList<>();
        for (final StreamStatisticsEntry entry : list) {
            if (shown.size() >= MAX_ITEMS) {
                break;
            }
            final long durationMs = entry.getStreamEntity().getDuration() * 1000;
            final long progress = entry.getProgressMillis();
            if (onlyInProgress && (progress < 5000 || durationMs <= 0
                    || progress > durationMs - 10000)) {
                continue;
            }
            shown.add(entry);
        }
        return shown;
    }

    private static View item(final Context context, final ViewGroup row,
                             final FragmentManager fm, final StreamEntity s,
                             final long progress, final long durationMs) {
        final View v = LayoutInflater.from(context)
                .inflate(R.layout.revamp_history_item, row, false);
        final ImageView thumb = v.findViewById(R.id.revamp_item_thumb);
        CoilHelper.INSTANCE.loadThumbnail(thumb, s.getThumbnailUrl());
        setProgress(v, progress, durationMs);
        ((TextView) v.findViewById(R.id.revamp_item_title)).setText(s.getTitle());
        ((TextView) v.findViewById(R.id.revamp_item_channel)).setText(s.getUploader());
        v.setOnClickListener(view -> open(context, fm, s));
        return v;
    }

    /* Opens a video of the row: Shorts in the Shorts player, the rest in the normal one. */
    private static void open(final Context context, final FragmentManager fm,
                             final StreamEntity s) {
        Context c = context;
        while (c instanceof ContextWrapper && !(c instanceof FragmentActivity)) {
            c = ((ContextWrapper) c).getBaseContext();
        }
        if (c instanceof FragmentActivity && RevampShortsHistory.isShort(context, s.getUrl())) {
            final StreamInfoItem item = s.toStreamInfoItem();
            item.setShortFormContent(true);
            RevampShortsPlayerFragment.open((FragmentActivity) c,
                    Collections.singletonList(item), item);
            return;
        }
        NavigationHelper.openVideoDetailFragment(context, fm,
                s.getServiceId(), s.getUrl(), s.getTitle(), null, false);
    }

    private static void setProgress(final View item, final long progress,
                                    final long durationMs) {
        final ProgressBar bar = item.findViewById(R.id.revamp_item_progress);
        if (bar == null) {
            return;
        }
        if (durationMs > 0 && progress > 0) {
            bar.setMax((int) (durationMs / 1000));
            bar.setProgress((int) (Math.min(progress, durationMs) / 1000));
            bar.setVisibility(View.VISIBLE);
        } else {
            bar.setVisibility(View.GONE);
        }
    }

    public void dispose() {
        if (disposable != null) {
            disposable.dispose();
            disposable = null;
        }
    }
}
