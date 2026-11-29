package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.FragmentManager;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.R;
import org.schabi.newpipe.database.playlist.PlaylistDuplicatesEntry;
import org.schabi.newpipe.database.playlist.PlaylistMetadataEntry;
import org.schabi.newpipe.database.playlist.PlaylistStreamEntry;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.local.playlist.LocalPlaylistManager;
import org.schabi.newpipe.util.NavigationHelper;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: a local playlist the app manages by itself, toggled with one tap
 * ("Videos que me gustan", "Ver más tarde"). Nothing is sent to YouTube.
 * <p>
 * The playlist is remembered by its id, so it is still found if the phone's language (and so
 * the playlist's name) changes or the user renames it.
 * </p>
 */
public final class RevampLocalList {
    public static final RevampLocalList LIKED = new RevampLocalList(
            R.string.revamp_liked_playlist, "revamp_liked_playlist_id",
            R.string.revamp_liked_added, R.string.revamp_liked_removed);
    public static final RevampLocalList WATCH_LATER = new RevampLocalList(
            R.string.revamp_watch_later_playlist, "revamp_watch_later_playlist_id",
            R.string.revamp_watch_later_added, R.string.revamp_watch_later_removed);

    /** Receives whether the video is in the playlist, now and whenever it changes. */
    public interface StateListener {
        void onState(boolean contained);
    }

    @StringRes
    private final int nameRes;
    private final String idKey;
    @StringRes
    private final int addedRes;
    @StringRes
    private final int removedRes;

    private RevampLocalList(@StringRes final int nameRes, final String idKey,
                            @StringRes final int addedRes, @StringRes final int removedRes) {
        this.nameRes = nameRes;
        this.idKey = idKey;
        this.addedRes = addedRes;
        this.removedRes = removedRes;
    }

    /**
     * Finds this playlist among the playlists of a video (and remembers its id).
     *
     * @param context any context
     * @param entries the playlists, with how many times the video is in each
     * @return this playlist, or null if it was not created yet
     */
    @Nullable
    private PlaylistDuplicatesEntry find(@NonNull final Context context,
                                         @NonNull final List<PlaylistDuplicatesEntry> entries) {
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        final long savedId = prefs.getLong(idKey, -1);
        final String name = context.getString(nameRes);
        PlaylistDuplicatesEntry byName = null;
        for (final PlaylistDuplicatesEntry e : entries) {
            if (e.getUid() == savedId) {
                return e;
            }
            if (byName == null && name.equals(e.getOrderingName())) {
                byName = e;
            }
        }
        if (byName != null) {
            prefs.edit().putLong(idKey, byName.getUid()).apply();
        }
        return byName;
    }

    /**
     * Follows whether the video at {@code url} is in this playlist.
     *
     * @param context  any context
     * @param url      the video's url
     * @param listener gets the state on the main thread
     * @return what to dispose when the view goes away
     */
    @NonNull
    public Disposable observe(@NonNull final Context context, @NonNull final String url,
                              @NonNull final StateListener listener) {
        final Context app = context.getApplicationContext();
        return new LocalPlaylistManager(NewPipeDatabase.getInstance(app))
                .getPlaylistDuplicates(url)
                .map(entries -> {
                    final PlaylistDuplicatesEntry e = find(app, entries);
                    return e != null && e.getTimesStreamIsContained() > 0;
                })
                .distinctUntilChanged()
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(listener::onState, e -> { });
    }

    /**
     * Adds the video to the playlist, or removes it if it is already there.
     *
     * @param context any context
     * @param stream  the video
     */
    public void toggle(@NonNull final Context context, @NonNull final StreamEntity stream) {
        change(context, stream, null);
    }

    /**
     * Adds the video to the playlist (does nothing if it is already there).
     *
     * @param context any context
     * @param stream  the video
     */
    public void add(@NonNull final Context context, @NonNull final StreamEntity stream) {
        change(context, stream, true);
    }

    private void change(final Context context, final StreamEntity stream,
                        @Nullable final Boolean wanted) {
        final Context app = context.getApplicationContext();
        final LocalPlaylistManager manager =
                new LocalPlaylistManager(NewPipeDatabase.getInstance(app));
        final List<StreamEntity> streams = new ArrayList<>();
        streams.add(stream);
        //noinspection ResultOfMethodCallIgnored
        manager.getPlaylistDuplicates(stream.getUrl())
                .firstElement()
                .flatMapCompletable(entries -> {
                    final PlaylistDuplicatesEntry playlist = find(app, entries);
                    final boolean contained =
                            playlist != null && playlist.getTimesStreamIsContained() > 0;
                    final boolean add = wanted != null ? wanted : !contained;
                    if (add == contained) {
                        return Completable.complete();
                    }
                    if (playlist == null) {
                        return manager.createPlaylist(app.getString(nameRes), streams)
                                .ignoreElement()
                                .doOnComplete(() -> toast(app, addedRes));
                    } else if (add) {
                        return manager.appendToPlaylist(playlist.getUid(), streams)
                                .ignoreElement()
                                .doOnComplete(() -> toast(app, addedRes));
                    }
                    final long playlistId = playlist.getUid();
                    return manager.getPlaylistStreams(playlistId)
                            .firstElement()
                            .flatMapCompletable(list -> {
                                final List<Long> keep = new ArrayList<>();
                                for (final PlaylistStreamEntry entry : list) {
                                    if (!stream.getUrl().equals(
                                            entry.getStreamEntity().getUrl())) {
                                        keep.add(entry.getStreamId());
                                    }
                                }
                                return manager.updateJoin(playlistId, keep);
                            })
                            .doOnComplete(() -> toast(app, removedRes));
                })
                .subscribeOn(Schedulers.io())
                .subscribe(() -> { }, e -> { });
    }

    /**
     * Opens the playlist, or says it is still empty.
     *
     * @param context any context
     * @param fm      the activity's fragment manager
     * @return what to dispose if the screen goes away first
     */
    @NonNull
    public Disposable open(@NonNull final Context context, @NonNull final FragmentManager fm) {
        final Context app = context.getApplicationContext();
        final long savedId = PreferenceManager.getDefaultSharedPreferences(app)
                .getLong(idKey, -1);
        final String name = app.getString(nameRes);
        return new LocalPlaylistManager(NewPipeDatabase.getInstance(app)).getPlaylists()
                .firstElement()
                .map(list -> {
                    PlaylistMetadataEntry byName = null;
                    for (final PlaylistMetadataEntry e : list) {
                        if (e.getUid() == savedId) {
                            return e;
                        }
                        if (byName == null && name.equals(e.getOrderingName())) {
                            byName = e;
                        }
                    }
                    if (byName == null) {
                        throw new IllegalStateException("not created yet");
                    }
                    return byName;
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(e -> NavigationHelper.openLocalPlaylistFragment(fm, e.getUid(),
                                e.getOrderingName()),
                        e -> Toast.makeText(app, R.string.revamp_list_empty,
                                Toast.LENGTH_SHORT).show());
    }

    private static void toast(final Context context, @StringRes final int text) {
        AndroidSchedulers.mainThread().scheduleDirect(() ->
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show());
    }
}
