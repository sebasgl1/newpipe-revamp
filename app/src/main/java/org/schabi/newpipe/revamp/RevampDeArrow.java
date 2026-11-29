package org.schabi.newpipe.revamp;

import android.content.Context;
import android.util.LruCache;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.PreferenceManager;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;

import org.schabi.newpipe.DownloaderImpl;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.util.image.CoilHelper;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: DeArrow (https://dearrow.ajay.app). Replaces clickbait titles and
 * thumbnails in the lists with the ones voted by the DeArrow community. As with SponsorBlock
 * only a hash prefix of the video id is sent. Results are kept in memory, so scrolling back
 * and forth does not ask again.
 */
public final class RevampDeArrow {
    private static final String API = "https://sponsor.ajay.app/api/branding/";
    private static final String THUMBNAIL =
            "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID=%s&time=%s";
    private static final LruCache<String, Branding> CACHE = new LruCache<>(600);
    private static final Branding NONE = new Branding(null, null);

    /** What DeArrow has for a video (null = keep the original). */
    @VisibleForTesting
    static final class Branding {
        @Nullable
        final String title;
        @Nullable
        final String thumbnail;

        Branding(@Nullable final String title, @Nullable final String thumbnail) {
            this.title = title;
            this.thumbnail = thumbnail;
        }
    }

    private RevampDeArrow() { }

    public static boolean isEnabled(@NonNull final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.revamp_dearrow_key), false);
    }

    /**
     * Shows the DeArrow title and thumbnail of a list item, when there are some.
     *
     * @param title the item's title view (already showing the original title)
     * @param thumb the item's thumbnail view (already loading the original thumbnail)
     * @param item  the video
     */
    public static void bind(@NonNull final TextView title, @Nullable final ImageView thumb,
                            @NonNull final StreamInfoItem item) {
        final Context ctx = title.getContext();
        if (item.getServiceId() != ServiceList.YouTube.getServiceId() || !isEnabled(ctx)) {
            title.setTag(R.id.revamp_dearrow_tag, null);
            return;
        }
        final String id = RevampShortsSource.videoId(item.getUrl());
        title.setTag(R.id.revamp_dearrow_tag, id);
        if (id == null) {
            return;
        }
        final Branding cached = CACHE.get(id);
        if (cached != null) {
            show(title, thumb, id, cached);
            return;
        }
        final Context app = ctx.getApplicationContext();
        //noinspection ResultOfMethodCallIgnored
        Single.fromCallable(() -> fetch(app, id))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(branding -> {
                    CACHE.put(id, branding);
                    show(title, thumb, id, branding);
                }, e -> CACHE.put(id, NONE));
    }

    private static void show(final TextView title, @Nullable final ImageView thumb,
                             final String id, final Branding branding) {
        if (!id.equals(title.getTag(R.id.revamp_dearrow_tag))) {
            return; // the view now shows another video
        }
        if (branding.title != null) {
            title.setText(branding.title);
        }
        if (branding.thumbnail != null && thumb != null) {
            CoilHelper.INSTANCE.loadThumbnail(thumb, branding.thumbnail);
        }
    }

    private static Branding fetch(final Context context, final String id) throws Exception {
        final Response response = DownloaderImpl.getInstance()
                .get(API + RevampSponsorBlock.hashPrefix(id));
        if (response.responseCode() != 200) {
            return NONE;
        }
        final Branding parsed = parse(response.responseBody(), id);
        if (parsed.thumbnail != null
                && CoilHelper.INSTANCE.loadBitmapBlocking(context, parsed.thumbnail, 0) == null) {
            // the thumbnail server has not made it yet: keep the original one
            return new Branding(parsed.title, null);
        }
        return parsed;
    }

    /**
     * Reads the answer of the branding API for one video.
     *
     * @param body the JSON answer (an object with one entry per video sharing the hash)
     * @param id   the video
     * @return the title and thumbnail to show instead of the original ones
     * @throws JsonParserException if the answer is not valid JSON
     */
    @VisibleForTesting
    static Branding parse(@NonNull final String body, @NonNull final String id)
            throws JsonParserException {
        final JsonObject video = JsonParser.object().from(body).getObject(id);
        if (video == null || video.isEmpty()) {
            return NONE;
        }
        String title = null;
        final JsonArray titles = video.getArray("titles");
        if (titles != null && !titles.isEmpty()) {
            final JsonObject t = titles.getObject(0);
            if (!t.getBoolean("original", false)
                    && (t.getInt("votes", 0) >= 0 || t.getBoolean("locked", false))) {
                title = clean(t.getString("title", null));
            }
        }
        String thumbnail = null;
        final JsonArray thumbs = video.getArray("thumbnails");
        if (thumbs != null && !thumbs.isEmpty()) {
            final JsonObject t = thumbs.getObject(0);
            if (!t.getBoolean("original", false) && t.has("timestamp")
                    && (t.getInt("votes", 0) >= 0 || t.getBoolean("locked", false))) {
                thumbnail = String.format(THUMBNAIL, id, t.getNumber("timestamp"));
            }
        }
        return title == null && thumbnail == null ? NONE : new Branding(title, thumbnail);
    }

    /**
     * DeArrow marks words that must keep their case with a "&gt;": remove the marks.
     *
     * @param title the title from DeArrow
     * @return the title to show, or null if empty
     */
    @VisibleForTesting
    @Nullable
    static String clean(@Nullable final String title) {
        if (title == null) {
            return null;
        }
        final String t = title.replaceAll("(^|\\s)>(\\S)", "$1$2").trim();
        return t.isEmpty() ? null : t;
    }
}
