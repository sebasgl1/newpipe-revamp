package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashSet;

/**
 * NewPipe Revamp: which videos of the history were watched as Shorts. The history keeps the
 * same address for a Short and a normal video, so this list tells them apart: "Para ti" does
 * not build recommendations from Shorts, and the history row opens them in the Shorts player.
 * Kept in the app settings (so it travels with a settings backup), newest last, capped.
 */
public final class RevampShortsHistory {
    private static final String KEY = "revamp_watched_shorts";
    private static final int MAX = 3000;
    @Nullable
    private static LinkedHashSet<String> ids;

    private RevampShortsHistory() { }

    private static LinkedHashSet<String> load(final Context context) {
        if (ids == null) {
            final String saved = prefs(context).getString(KEY, "");
            ids = new LinkedHashSet<>();
            if (!TextUtils.isEmpty(saved)) {
                ids.addAll(Arrays.asList(saved.split(",")));
            }
        }
        return ids;
    }

    private static SharedPreferences prefs(final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
    }

    /**
     * Remembers that a video was watched as a Short.
     *
     * @param context any context
     * @param url     the video's url
     */
    public static synchronized void add(@NonNull final Context context,
                                        @Nullable final String url) {
        final String id = RevampShortsSource.videoId(url);
        if (id == null) {
            return;
        }
        final LinkedHashSet<String> set = load(context);
        set.remove(id); // move it to the end (newest)
        set.add(id);
        final Iterator<String> oldest = set.iterator();
        while (set.size() > MAX && oldest.hasNext()) {
            oldest.next();
            oldest.remove();
        }
        prefs(context).edit().putString(KEY, TextUtils.join(",", set)).apply();
    }

    /**
     * Forgets all of them (the watch history was cleared).
     *
     * @param context any context
     */
    public static synchronized void clear(@NonNull final Context context) {
        ids = null;
        prefs(context).edit().remove(KEY).apply();
    }

    /**
     * Whether a video was watched as a Short.
     *
     * @param context any context
     * @param url     the video's url
     * @return true for a Short
     */
    public static synchronized boolean isShort(@NonNull final Context context,
                                               @Nullable final String url) {
        final String id = RevampShortsSource.videoId(url);
        return id != null && load(context).contains(id);
    }
}
