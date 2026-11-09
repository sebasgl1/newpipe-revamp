package org.schabi.newpipe.revamp;

import androidx.annotation.NonNull;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;

import org.schabi.newpipe.DownloaderImpl;
import org.schabi.newpipe.extractor.downloader.Response;

import java.net.URLEncoder;

import io.reactivex.rxjava3.core.Single;

/**
 * NewPipe Revamp: Return YouTube Dislike (https://returnyoutubedislike.com),
 * an estimate of the dislikes YouTube no longer shows.
 */
public final class RevampDislikes {
    private RevampDislikes() { }

    /** Emits the dislike count of a YouTube video, or -1 if unknown. */
    @NonNull
    public static Single<Long> fetch(@NonNull final String videoId) {
        return Single.fromCallable(() -> {
            final Response response = DownloaderImpl.getInstance().get(
                    "https://returnyoutubedislikeapi.com/votes?videoId="
                            + URLEncoder.encode(videoId, "UTF-8"));
            if (response.responseCode() != 200) {
                return -1L;
            }
            final JsonObject o = JsonParser.object().from(response.responseBody());
            return o.getLong("dislikes", -1L);
        });
    }
}
