package org.schabi.newpipe.revamp;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;

import com.grack.nanojson.JsonArray;
import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;

import org.schabi.newpipe.DownloaderImpl;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: SponsorBlock (https://sponsor.ajay.app). Downloads the community-made
 * segments of a YouTube video and skips them while it plays.
 */
public final class RevampSponsorBlock {
    private static final String API = "https://sponsor.ajay.app/api/skipSegments?videoID=";
    private static final String CATEGORIES =
            "[\"sponsor\",\"selfpromo\",\"interaction\",\"intro\",\"outro\",\"music_offtopic\"]";

    /** A segment to skip, in milliseconds. */
    private static final class Segment {
        final long start;
        final long end;
        final String category;
        boolean skipped;

        Segment(final long start, final long end, final String category) {
            this.start = start;
            this.end = end;
            this.category = category;
        }
    }

    private List<Segment> segments = Collections.emptyList();
    private String videoId = "";
    private Disposable loading;

    public static boolean isEnabled(@NonNull final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.revamp_sponsorblock_key), true);
    }

    /** Called when a new video starts: fetches its segments. */
    public void load(@NonNull final Context context, @NonNull final StreamInfo info) {
        final String id = info.getId();
        if (id == null || id.equals(videoId)) {
            return;
        }
        videoId = id;
        segments = Collections.emptyList();
        if (loading != null) {
            loading.dispose();
        }
        if (!isEnabled(context)
                || !info.getUrl().contains("youtube.com") && !info.getUrl().contains("youtu.be")) {
            return;
        }
        loading = Single.fromCallable(() -> fetch(id))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(list -> {
                    if (id.equals(videoId)) {
                        segments = list;
                    }
                }, e -> segments = Collections.emptyList());
    }

    private static List<Segment> fetch(final String id) throws Exception {
        final String url = API + URLEncoder.encode(id, "UTF-8")
                + "&categories=" + URLEncoder.encode(CATEGORIES, "UTF-8");
        final Response response = DownloaderImpl.getInstance().get(url);
        if (response.responseCode() != 200) {
            return Collections.emptyList(); // 404 = this video has no segments
        }
        final JsonArray array = JsonParser.array().from(response.responseBody());
        final List<Segment> out = new ArrayList<>();
        for (int i = 0; i < array.size(); i++) {
            final JsonObject o = array.getObject(i);
            final String action = o.getString("actionType", "skip");
            if (!"skip".equals(action)) {
                continue;
            }
            final JsonArray seg = o.getArray("segment");
            if (seg == null || seg.size() < 2) {
                continue;
            }
            final long start = (long) (seg.getDouble(0) * 1000);
            final long end = (long) (seg.getDouble(1) * 1000);
            if (end - start >= 1000) {
                out.add(new Segment(start, end, o.getString("category", "sponsor")));
            }
        }
        return out;
    }

    /**
     * Called on every progress tick. Returns where to jump to (ms), or -1 to keep playing.
     */
    public long check(@NonNull final Context context, final long positionMs) {
        for (final Segment s : segments) {
            if (!s.skipped && positionMs >= s.start && positionMs < s.end - 500) {
                s.skipped = true;
                Toast.makeText(context, context.getString(R.string.revamp_sponsor_skipped,
                        label(context, s.category)), Toast.LENGTH_SHORT).show();
                return s.end;
            }
            if (positionMs < s.start) {
                s.skipped = false; // the user went back: skip it again next time
            }
        }
        return -1;
    }

    private static String label(final Context context, final String category) {
        switch (category) {
            case "selfpromo":
                return context.getString(R.string.revamp_sb_selfpromo);
            case "interaction":
                return context.getString(R.string.revamp_sb_interaction);
            case "intro":
                return context.getString(R.string.revamp_sb_intro);
            case "outro":
                return context.getString(R.string.revamp_sb_outro);
            case "music_offtopic":
                return context.getString(R.string.revamp_sb_music);
            default:
                return context.getString(R.string.revamp_sb_sponsor);
        }
    }

    public void release() {
        if (loading != null) {
            loading.dispose();
        }
        segments = Collections.emptyList();
        videoId = "";
    }
}
