package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * NewPipe Revamp: "No me interesa" and "No recomendar este canal" for the "Para ti" feed.
 * Kept on the phone only; the oldest videos are forgotten after
 * a while, and channels can be recommended again from the settings.
 */
public final class RevampNotInterested {
    private static final String KEY_VIDEOS = "revamp_not_interested_videos";
    private static final String KEY_CHANNELS = "revamp_not_interested_channels";
    private static final String KEY_VIDEOS_LIST = "revamp_not_interested_videos_list";
    private static final String KEY_NAME = "revamp_not_interested_name_";
    private static final int MAX_VIDEOS = 2000;

    private RevampNotInterested() { }

    private static SharedPreferences prefs(final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    /**
     * The key of a video: its YouTube id when there is one, else its url.
     *
     * @param url the video's url
     * @return the key
     */
    @Nullable
    static String videoKey(@Nullable final String url) {
        final String id = RevampShortsSource.videoId(url);
        return id != null ? id : url;
    }

    /**
     * Never recommend this video again.
     *
     * @param context any context
     * @param item    the video
     */
    public static synchronized void hideVideo(@NonNull final Context context,
                                              @NonNull final StreamInfoItem item) {
        final String key = videoKey(item.getUrl());
        if (key == null || key.isEmpty()) {
            return;
        }
        final Set<String> set = videos(context);
        set.remove(key); // move it to the end (newest)
        set.add(key);
        final Iterator<String> oldest = set.iterator();
        while (set.size() > MAX_VIDEOS && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
        prefs(context).edit().putString(KEY_VIDEOS_LIST, TextUtils.join("\n", set))
                .remove(KEY_VIDEOS).apply();
    }

    /* The hidden videos, oldest first. */
    private static Set<String> videos(final Context context) {
        final SharedPreferences p = prefs(context);
        // earlier versions kept them without an order
        final Set<String> out = new LinkedHashSet<>(p.getStringSet(KEY_VIDEOS, new HashSet<>()));
        final String saved = p.getString(KEY_VIDEOS_LIST, "");
        if (!TextUtils.isEmpty(saved)) {
            out.addAll(Arrays.asList(saved.split("\n")));
        }
        return out;
    }

    /**
     * Never recommend videos from this channel again.
     *
     * @param context any context
     * @param item    a video of the channel
     */
    public static synchronized void hideChannel(@NonNull final Context context,
                                                @NonNull final StreamInfoItem item) {
        final String url = item.getUploaderUrl();
        if (url == null || url.isEmpty()) {
            return;
        }
        final Set<String> set =
                new HashSet<>(prefs(context).getStringSet(KEY_CHANNELS, new HashSet<>()));
        set.add(url);
        final SharedPreferences.Editor editor = prefs(context).edit()
                .putStringSet(KEY_CHANNELS, set);
        if (!TextUtils.isEmpty(item.getUploaderName())) {
            editor.putString(KEY_NAME + url, item.getUploaderName());
        }
        editor.apply();
    }

    /**
     * The hidden channels, for the settings.
     *
     * @param context any context
     * @return the url of each channel and the name to show, sorted by name
     */
    @NonNull
    public static List<Pair<String, String>> hiddenChannels(@NonNull final Context context) {
        final SharedPreferences p = prefs(context);
        final List<Pair<String, String>> out = new ArrayList<>();
        for (final String url : p.getStringSet(KEY_CHANNELS, new HashSet<>())) {
            // channels hidden by an earlier version have no name saved
            out.add(new Pair<>(url, p.getString(KEY_NAME + url,
                    url.substring(url.lastIndexOf('/') + 1))));
        }
        Collections.sort(out, (x, y) -> x.second.compareToIgnoreCase(y.second));
        return out;
    }

    /**
     * Recommends a channel again.
     *
     * @param context any context
     * @param url     the channel
     */
    public static synchronized void restoreChannel(@NonNull final Context context,
                                                   @NonNull final String url) {
        final Set<String> set =
                new HashSet<>(prefs(context).getStringSet(KEY_CHANNELS, new HashSet<>()));
        set.remove(url);
        prefs(context).edit().putStringSet(KEY_CHANNELS, set).remove(KEY_NAME + url).apply();
    }

    /**
     * How many videos are hidden.
     *
     * @param context any context
     * @return the number of videos
     */
    public static int hiddenVideoCount(@NonNull final Context context) {
        return videos(context).size();
    }

    /**
     * Recommends again the videos marked "No me interesa".
     *
     * @param context any context
     */
    public static synchronized void restoreVideos(@NonNull final Context context) {
        prefs(context).edit().remove(KEY_VIDEOS).remove(KEY_VIDEOS_LIST).apply();
    }

    /** A snapshot of both lists, to filter a batch of videos. */
    public static final class Filter {
        private final Set<String> videos;
        private final Set<String> channels;

        Filter(final Set<String> videos, final Set<String> channels) {
            this.videos = videos;
            this.channels = channels;
        }

        /**
         * Whether the user asked not to see this video (or its channel).
         *
         * @param item the video
         * @return true to leave it out
         */
        public boolean isHidden(@NonNull final StreamInfoItem item) {
            return videos.contains(videoKey(item.getUrl()))
                    || item.getUploaderUrl() != null && channels.contains(item.getUploaderUrl());
        }
    }

    /**
     * Reads both lists.
     *
     * @param context any context
     * @return the filter
     */
    @NonNull
    public static Filter filter(@NonNull final Context context) {
        final SharedPreferences p = prefs(context);
        return new Filter(videos(context),
                new HashSet<>(p.getStringSet(KEY_CHANNELS, new HashSet<>())));
    }
}
