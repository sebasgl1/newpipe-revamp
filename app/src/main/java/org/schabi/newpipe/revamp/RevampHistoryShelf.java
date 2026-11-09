package org.schabi.newpipe.revamp;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;

/**
 * NewPipe Revamp: a horizontal row of videos from the local history, like the YouTube app's
 * "Seguir viendo" shelf on Home and the history row of the "Tú" page.
 */
public final class RevampHistoryShelf {
    private static final int MAX_ITEMS = 20;

    private final View root;
    @Nullable
    private Disposable disposable;

    private RevampHistoryShelf(final View root) {
        this.root = root;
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
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(all -> {
                    final List<StreamStatisticsEntry> list = new ArrayList<>(all);
                    Collections.sort(list,
                            (a, b) -> b.getLatestAccessDate().compareTo(a.getLatestAccessDate()));
                    row.removeAllViews();
                    int count = 0;
                    for (final StreamStatisticsEntry entry : list) {
                        if (count >= MAX_ITEMS) {
                            break;
                        }
                        final StreamEntity s = entry.getStreamEntity();
                        final long durationMs = s.getDuration() * 1000;
                        final long progress = entry.getProgressMillis();
                        if (onlyInProgress && (progress < 5000 || durationMs <= 0
                                || progress > durationMs - 10000)) {
                            continue;
                        }
                        row.addView(item(context, row, fm, s, progress, durationMs));
                        count++;
                    }
                    root.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
                }, e -> root.setVisibility(View.GONE));
        return shelf;
    }

    private static View item(final Context context, final ViewGroup row,
                             final FragmentManager fm, final StreamEntity s,
                             final long progress, final long durationMs) {
        final View v = LayoutInflater.from(context)
                .inflate(R.layout.revamp_history_item, row, false);
        final ImageView thumb = v.findViewById(R.id.revamp_item_thumb);
        CoilHelper.INSTANCE.loadThumbnail(thumb, s.getThumbnailUrl());
        final ProgressBar bar = v.findViewById(R.id.revamp_item_progress);
        if (durationMs > 0 && progress > 0) {
            bar.setMax((int) (durationMs / 1000));
            bar.setProgress((int) (Math.min(progress, durationMs) / 1000));
            bar.setVisibility(View.VISIBLE);
        } else {
            bar.setVisibility(View.GONE);
        }
        ((TextView) v.findViewById(R.id.revamp_item_title)).setText(s.getTitle());
        ((TextView) v.findViewById(R.id.revamp_item_channel)).setText(s.getUploader());
        v.setOnClickListener(view -> NavigationHelper.openVideoDetailFragment(context, fm,
                s.getServiceId(), s.getUrl(), s.getTitle(), null, false));
        return v;
    }

    public void dispose() {
        if (disposable != null) {
            disposable.dispose();
            disposable = null;
        }
    }
}
