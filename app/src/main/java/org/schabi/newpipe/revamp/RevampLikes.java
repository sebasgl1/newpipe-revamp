package org.schabi.newpipe.revamp;

import android.content.Context;
import android.graphics.PorterDuff;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.extractor.stream.StreamInfo;

import io.reactivex.rxjava3.disposables.Disposable;

/**
 * NewPipe Revamp: local "like". Tapping 👍 adds the video to the local playlist
 * "Videos que me gustan" (and removes it when tapped again); the thumb turns blue while the
 * video is in it. Nothing is sent to YouTube.
 */
public final class RevampLikes {
    private RevampLikes() { }

    @Nullable
    public static Disposable bind(@Nullable final View pill, @Nullable final ImageView thumb,
                                  @NonNull final StreamInfo info) {
        return bind(pill, thumb, info, null);
    }

    /**
     * Binds the like button of a video.
     *
     * @param pill     the button to tap
     * @param thumb    the thumb icon to paint
     * @param info     the video
     * @param listener also told whether the video is liked (may be null)
     * @return what to dispose when the view goes away, or null
     */
    @Nullable
    public static Disposable bind(@Nullable final View pill, @Nullable final ImageView thumb,
                                  @NonNull final StreamInfo info,
                                  @Nullable final RevampLocalList.StateListener listener) {
        if (pill == null || thumb == null) {
            return null;
        }
        final Context ctx = pill.getContext();
        pill.setOnClickListener(v -> RevampLocalList.LIKED.toggle(ctx, new StreamEntity(info)));
        return RevampLocalList.LIKED.observe(ctx, info.getUrl(), liked -> {
            if (liked) {
                thumb.setColorFilter(ContextCompat.getColor(ctx, R.color.yt_light_blue),
                        PorterDuff.Mode.SRC_IN);
            } else {
                thumb.clearColorFilter();
            }
            if (listener != null) {
                listener.onState(liked);
            }
        });
    }
}
