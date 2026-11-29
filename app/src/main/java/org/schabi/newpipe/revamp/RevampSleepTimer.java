package org.schabi.newpipe.revamp;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.R;

/**
 * NewPipe Revamp: sleep timer of the player ("Temporizador"). Pauses after some minutes or
 * when the current video ends. There is only one player at a time, which registers itself
 * with {@link #attach(Runnable)}.
 */
public final class RevampSleepTimer {
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    @Nullable
    private static Runnable pause;
    private static long endsAt; // uptime millis, 0 = off
    private static boolean endOfVideo;

    private static final Runnable FIRE = () -> {
        endsAt = 0;
        if (pause != null) {
            pause.run();
        }
    };

    private RevampSleepTimer() { }

    /**
     * The player that the timer pauses.
     *
     * @param pauseAction pauses it
     */
    public static void attach(@NonNull final Runnable pauseAction) {
        pause = pauseAction;
    }

    /**
     * The player went away: the timer is cancelled.
     *
     * @param pauseAction the action given to {@link #attach(Runnable)}
     */
    public static void detach(@NonNull final Runnable pauseAction) {
        if (pause == pauseAction) {
            pause = null;
            cancel();
        }
    }

    /**
     * Pauses in {@code minutes} minutes.
     *
     * @param context for the confirmation message
     * @param minutes how long to wait
     */
    public static void start(@NonNull final Context context, final int minutes) {
        cancel();
        endsAt = SystemClock.uptimeMillis() + minutes * 60_000L;
        HANDLER.postAtTime(FIRE, endsAt);
        Toast.makeText(context, context.getString(R.string.revamp_sleep_set, minutes),
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Pauses when the current video ends.
     *
     * @param context for the confirmation message
     */
    public static void startEndOfVideo(@NonNull final Context context) {
        cancel();
        endOfVideo = true;
        Toast.makeText(context, R.string.revamp_sleep_set_end, Toast.LENGTH_SHORT).show();
    }

    public static void cancel() {
        HANDLER.removeCallbacks(FIRE);
        endsAt = 0;
        endOfVideo = false;
    }

    /**
     * Called by the player when a video ends and the next one starts.
     *
     * @return whether to pause now
     */
    public static boolean onVideoEnded() {
        if (endOfVideo) {
            endOfVideo = false;
            return true;
        }
        return false;
    }

    /**
     * What the menu shows next to "Temporizador".
     *
     * @param context any context
     * @return "Desactivado", "23 min" or "Al final del video"
     */
    @NonNull
    public static String status(@NonNull final Context context) {
        if (endOfVideo) {
            return context.getString(R.string.revamp_sleep_end);
        }
        if (endsAt > 0) {
            final long left = Math.max(1, (endsAt - SystemClock.uptimeMillis() + 59_999) / 60_000);
            return context.getString(R.string.revamp_sleep_left, left);
        }
        return context.getString(R.string.revamp_sleep_off);
    }

    public static boolean isOn() {
        return endOfVideo || endsAt > 0;
    }
}
