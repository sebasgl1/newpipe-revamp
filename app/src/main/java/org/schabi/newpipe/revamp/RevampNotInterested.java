package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.HashSet;
import java.util.Set;

/**
 * NewPipe Revamp: "No me interesa" and "No recomendar este canal" for the "Para ti" feed.
 * Kept on the phone only; the lists are capped so they never grow without limit.
 */
public final class RevampNotInterested {
    private static final String KEY_VIDEOS = "revamp_not_interested_videos";
    private static final String KEY_CHANNELS = "revamp_not_interested_channels";
    private static final int MAX_VIDEOS = 500;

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
    public static void hideVideo(@NonNull final Context context,
                                 @NonNull final StreamInfoItem item) {
        add(context, KEY_VIDEOS, videoKey(item.getUrl()), MAX_VIDEOS);
    }

    /**
     * Never recommend videos from this channel again.
     *
     * @param context any context
     * @param item    a video of the channel
     */
    public static void hideChannel(@NonNull final Context context,
                                   @NonNull final StreamInfoItem item) {
        add(context, KEY_CHANNELS, item.getUploaderUrl(), Integer.MAX_VALUE);
    }

    private static void add(final Context context, final String key,
                            @Nullable final String value, final int max) {
        if (value == null || value.isEmpty()) {
            return;
        }
        final Set<String> set = new HashSet<>(prefs(context).getStringSet(key, new HashSet<>()));
        if (set.size() >= max) {
            set.clear(); // simple cap: start over rather than grow forever
        }
        set.add(value);
        prefs(context).edit().putStringSet(key, set).apply();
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
        return new Filter(new HashSet<>(p.getStringSet(KEY_VIDEOS, new HashSet<>())),
                new HashSet<>(p.getStringSet(KEY_CHANNELS, new HashSet<>())));
    }
}
