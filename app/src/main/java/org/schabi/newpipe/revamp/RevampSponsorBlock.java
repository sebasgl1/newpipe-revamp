package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;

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
import org.schabi.newpipe.extractor.downloader.Response;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongConsumer;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: SponsorBlock (https://sponsor.ajay.app). Downloads the community-made
 * segments of a YouTube video and skips them while it plays, by itself or with a
 * "Saltar" button, as chosen in the settings.
 * <p>
 * For privacy, only the first characters of a hash of the video id are sent: the server
 * answers with the segments of every video starting with that hash, and the right one is
 * picked here, so the server never learns which video is being watched.
 * </p>
 */
public final class RevampSponsorBlock {
    private static final String API = "https://sponsor.ajay.app/api/skipSegments/";
    private static final int HASH_PREFIX = 4;
    /** Categories used when the user has not chosen any. */
    public static final Set<String> DEFAULT_CATEGORIES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("sponsor", "selfpromo", "interaction", "intro",
                    "outro", "music_offtopic")));

    /** Shows and hides the "Saltar" button of the video player. */
    public interface SkipButton {
        /**
         * Shows the button.
         *
         * @param label what it says
         * @param skip  what it does
         */
        void show(@NonNull String label, @NonNull Runnable skip);

        /** Hides the button. */
        void hide();
    }

    /** A segment to skip, in milliseconds. */
    @VisibleForTesting
    static final class Segment {
        final long start;
        final long end;
        final String category;
        /** Skipped, or its button already offered and left alone. */
        boolean handled;

        Segment(final long start, final long end, final String category) {
            this.start = start;
            this.end = end;
            this.category = category;
        }
    }

    private List<Segment> segments = Collections.emptyList();
    private static final long[] NO_MARKS = new long[0];
    private static final int[] NO_COLORS = new int[0];
    /** The segments as start/end pairs, for drawing them on the seek bar. */
    private long[] marks = NO_MARKS;
    private int[] markColors = NO_COLORS;
    private String videoId = "";
    private Disposable loading;
    @Nullable
    private Segment offered;
    @Nullable
    private SkipButton shownOn;

    public static boolean isEnabled(@NonNull final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.revamp_sponsorblock_key), true);
    }

    private static boolean useButton(@NonNull final Context context) {
        return "button".equals(PreferenceManager.getDefaultSharedPreferences(context)
                .getString(context.getString(R.string.revamp_sponsorblock_mode_key), "auto"));
    }

    private void setSegments(@NonNull final List<Segment> list) {
        segments = list;
        if (list.isEmpty()) {
            marks = NO_MARKS;
            markColors = NO_COLORS;
            return;
        }
        final long[] m = new long[list.size() * 2];
        final int[] c = new int[list.size()];
        for (int i = 0; i < list.size(); i++) {
            m[i * 2] = list.get(i).start;
            m[i * 2 + 1] = list.get(i).end;
            c[i] = color(list.get(i).category);
        }
        marks = m;
        markColors = c;
    }

    /**
     * The segments, for drawing them on the seek bar.
     *
     * @return start/end pairs in milliseconds (the same array until the segments change)
     */
    @NonNull
    public long[] getMarks() {
        return marks;
    }

    /**
     * The colour of each segment.
     *
     * @return one colour per segment, matching {@link #getMarks()}
     */
    @NonNull
    public int[] getMarkColors() {
        return markColors;
    }

    /* The colours SponsorBlock uses for each kind of segment. */
    private static int color(final String category) {
        switch (category) {
            case "selfpromo":
                return 0xFFFFFF00;
            case "interaction":
                return 0xFFCC00FF;
            case "intro":
                return 0xFF00FFFF;
            case "outro":
                return 0xFF0202ED;
            case "preview":
                return 0xFF008FD6;
            case "music_offtopic":
                return 0xFFFF9900;
            case "filler":
                return 0xFF7300FF;
            default:
                return 0xFF00D400; // sponsor
        }
    }

    private static Set<String> categories(@NonNull final Context context) {
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        final Set<String> set = prefs.getStringSet(
                context.getString(R.string.revamp_sponsorblock_categories_key),
                DEFAULT_CATEGORIES);
        return set == null ? DEFAULT_CATEGORIES : set;
    }

    /* Called when a new video starts: fetches its segments. */
    public void load(@NonNull final Context context, @NonNull final StreamInfo info) {
        final String id = info.getId();
        if (id == null || id.equals(videoId)) {
            return;
        }
        videoId = id;
        setSegments(Collections.emptyList());
        hideButton();
        if (loading != null) {
            loading.dispose();
        }
        if (!isEnabled(context)
                || !info.getUrl().contains("youtube.com") && !info.getUrl().contains("youtu.be")) {
            videoId = ""; // look again if the setting is turned on
            return;
        }
        final Set<String> wanted = categories(context);
        if (wanted.isEmpty()) {
            return;
        }
        loading = Single.fromCallable(() -> fetch(id, wanted))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(list -> {
                    if (id.equals(videoId)) {
                        setSegments(list);
                    }
                }, e -> {
                    if (id.equals(videoId)) {
                        videoId = ""; // offline: try again when it is played again
                    }
                });
    }

    private static List<Segment> fetch(final String id, final Set<String> wanted)
            throws Exception {
        final StringBuilder cats = new StringBuilder("[");
        for (final String c : wanted) {
            if (cats.length() > 1) {
                cats.append(',');
            }
            cats.append('"').append(c).append('"');
        }
        cats.append(']');
        final String url = API + hashPrefix(id)
                + "?categories=" + URLEncoder.encode(cats.toString(), "UTF-8");
        final Response response = DownloaderImpl.getInstance().get(url);
        if (response.responseCode() != 200) {
            return Collections.emptyList(); // 404 = no video with this hash has segments
        }
        return parse(response.responseBody(), id);
    }

    /**
     * The first characters of the SHA-256 of the video id, in hex.
     *
     * @param id the YouTube id
     * @return the hash prefix
     * @throws Exception never on Android (SHA-256 is always there)
     */
    static String hashPrefix(@NonNull final String id) throws Exception {
        final byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(id.getBytes(StandardCharsets.UTF_8));
        final StringBuilder hex = new StringBuilder();
        for (final byte b : hash) {
            hex.append(String.format("%02x", b));
            if (hex.length() >= HASH_PREFIX) {
                break;
            }
        }
        return hex.substring(0, HASH_PREFIX);
    }

    /**
     * Reads the server's answer, keeping only the segments of the video {@code id}.
     *
     * @param body the JSON answer (one entry per video sharing the hash prefix)
     * @param id   the video being played
     * @return its segments to skip, at least one second long
     * @throws JsonParserException if the answer is not valid JSON
     */
    @VisibleForTesting
    static List<Segment> parse(@NonNull final String body, @NonNull final String id)
            throws JsonParserException {
        final JsonArray videos = JsonParser.array().from(body);
        final List<Segment> out = new ArrayList<>();
        for (int v = 0; v < videos.size(); v++) {
            final JsonObject video = videos.getObject(v);
            if (!id.equals(video.getString("videoID"))) {
                continue;
            }
            final JsonArray array = video.getArray("segments");
            for (int i = 0; array != null && i < array.size(); i++) {
                final JsonObject o = array.getObject(i);
                if (!"skip".equals(o.getString("actionType", "skip"))) {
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
        }
        return out;
    }

    /**
     * Called on every progress tick.
     *
     * @param context    any context
     * @param positionMs where the video is
     * @param button     the player's "Saltar" button, or null when no video is shown (then
     *                   segments are always skipped by themselves)
     * @param seek       jumps to a position (ms), used when the button is tapped
     * @return where to jump to (ms), or -1 to keep playing
     */
    public long check(@NonNull final Context context, final long positionMs,
                      @Nullable final SkipButton button, @NonNull final LongConsumer seek) {
        final boolean manual = button != null && useButton(context);
        Segment inside = null;
        for (final Segment s : segments) {
            if (positionMs < s.start) {
                s.handled = false; // the user went back: offer/skip it again next time
            } else if (positionMs < s.end - 500 && inside == null) {
                inside = s;
            }
        }
        if (inside == null || inside.handled && inside != offered) {
            hideButton();
            return -1;
        }
        if (!manual) {
            hideButton();
            inside.handled = true;
            Toast.makeText(context, context.getString(R.string.revamp_sponsor_skipped,
                    label(context, inside.category)), Toast.LENGTH_SHORT).show();
            return inside.end;
        }
        if (inside != offered) {
            hideButton();
            final Segment segment = inside;
            segment.handled = true;
            offered = segment;
            shownOn = button;
            button.show(context.getString(R.string.revamp_sponsor_skip,
                    label(context, segment.category)), () -> {
                hideButton();
                seek.accept(segment.end);
            });
        }
        return -1;
    }

    private void hideButton() {
        if (shownOn != null) {
            shownOn.hide();
        }
        shownOn = null;
        offered = null;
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
            case "preview":
                return context.getString(R.string.revamp_sb_preview);
            case "filler":
                return context.getString(R.string.revamp_sb_filler);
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
        hideButton();
        setSegments(Collections.emptyList());
        videoId = "";
    }
}
