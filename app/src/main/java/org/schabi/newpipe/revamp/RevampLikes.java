package org.schabi.newpipe.revamp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.playlist.PlaylistDuplicatesEntry;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: local "like". Tapping 👍 adds the video to a local playlist called
 * "Videos que me gustan" (and removes it when tapped again). Nothing is sent to YouTube.
 */
public final class RevampLikes {
    private RevampLikes() { }

    @Nullable
    public static Disposable bind(@Nullable final View pill, @Nullable final ImageView thumb,
                                  @NonNull final StreamInfo info) {
        if (pill == null || thumb == null) {
            return null;
        }
        final Context ctx = pill.getContext();
        final String name = ctx.getString(R.string.revamp_liked_playlist);
        final LocalPlaylistManager manager =
                new LocalPlaylistManager(NewPipeDatabase.getInstance(ctx));
        return manager.getPlaylistDuplicates(info.getUrl())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(entries -> {
                    long playlistId = -1;
                    boolean liked = false;
                    for (final PlaylistDuplicatesEntry e : entries) {
                        if (name.equals(e.getOrderingName())) {
                            playlistId = e.getUid();
                            liked = e.getTimesStreamIsContained() > 0;
                            break;
                        }
                    }
                    if (liked) {
                        thumb.setColorFilter(ContextCompat.getColor(ctx, R.color.yt_light_blue),
                                PorterDuff.Mode.SRC_IN);
                    } else {
                        thumb.clearColorFilter();
                    }
                    final long id = playlistId;
                    final boolean isLiked = liked;
                    pill.setOnClickListener(v -> toggle(ctx, manager, name, id, isLiked, info));
                }, e -> { });
    }

    private static void toggle(final Context ctx, final LocalPlaylistManager manager,
                               final String name, final long playlistId, final boolean liked,
                               final StreamInfo info) {
        final List<StreamEntity> stream = new ArrayList<>();
        stream.add(new StreamEntity(info));
        if (playlistId < 0) {
            //noinspection ResultOfMethodCallIgnored
            manager.createPlaylist(name, stream)
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(ids -> toast(ctx, R.string.revamp_liked_added), e -> { });
        } else if (!liked) {
            //noinspection ResultOfMethodCallIgnored
            manager.appendToPlaylist(playlistId, stream)
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(ids -> toast(ctx, R.string.revamp_liked_added), e -> { });
        } else {
            //noinspection ResultOfMethodCallIgnored
            manager.getPlaylistStreams(playlistId)
                    .firstElement()
                    .flatMapCompletable(list -> {
                        final List<Long> keep = new ArrayList<>();
                        for (final PlaylistStreamEntry entry : list) {
                            if (!info.getUrl().equals(entry.getStreamEntity().getUrl())) {
                                keep.add(entry.getStreamId());
                            }
                        }
                        return manager.updateJoin(playlistId, keep);
                    })
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(() -> toast(ctx, R.string.revamp_liked_removed), e -> { });
        }
    }

    private static void toast(final Context ctx, final int text) {
        Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show();
    }
}
