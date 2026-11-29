package org.schabi.newpipe.revamp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.util.image.CoilHelper;
import org.schabi.newpipe.util.image.ImageStrategy;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: "modo ambiente" of the YouTube app. A soft glow with the main colour of the
 * video's thumbnail spreads below the player (dark themes only).
 */
public final class RevampAmbient {
    private RevampAmbient() { }

    /**
     * Paints the glow for a video, or hides it.
     *
     * @param glow the view under the player
     * @param info the video
     * @return what to dispose when the screen goes away, or null
     */
    @Nullable
    public static Disposable apply(@NonNull final View glow, @NonNull final StreamInfo info) {
        final Context ctx = glow.getContext();
        if (ThemeHelper.isLightThemeSelected(ctx) || !PreferenceManager
                .getDefaultSharedPreferences(ctx)
                .getBoolean(ctx.getString(R.string.revamp_ambient_key), true)) {
            glow.setVisibility(View.GONE);
            return null;
        }
        final String url = ImageStrategy.choosePreferredImage(info.getThumbnails());
        if (url == null) {
            glow.setVisibility(View.GONE);
            return null;
        }
        final Context app = ctx.getApplicationContext();
        return Maybe.fromCallable(() -> averageColor(CoilHelper.INSTANCE
                        .loadBitmapBlocking(app, url, 0)))
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(color -> {
                    glow.setBackground(new GradientDrawable(
                            GradientDrawable.Orientation.TOP_BOTTOM,
                            new int[]{ColorUtils.setAlphaComponent(color, 0x70),
                                    ColorUtils.setAlphaComponent(color, 0x26),
                                    Color.TRANSPARENT}));
                    glow.setAlpha(0f);
                    glow.setVisibility(View.VISIBLE);
                    glow.animate().alpha(1f).setDuration(400).start();
                }, e -> glow.setVisibility(View.GONE));
    }

    /**
     * The main colour of a picture, made a bit more vivid so the glow is visible.
     *
     * @param source the picture (may be null)
     * @return the colour
     * @throws IllegalStateException if there is no picture
     */
    private static int averageColor(@Nullable final Bitmap source) {
        if (source == null) {
            throw new IllegalStateException("no thumbnail");
        }
        Bitmap bmp = source;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && bmp.getConfig() == Bitmap.Config.HARDWARE) {
            bmp = bmp.copy(Bitmap.Config.ARGB_8888, false);
        }
        final Bitmap small = Bitmap.createScaledBitmap(bmp, 8, 8, true);
        long r = 0;
        long g = 0;
        long b = 0;
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 8; y++) {
                final int c = small.getPixel(x, y);
                r += Color.red(c);
                g += Color.green(c);
                b += Color.blue(c);
            }
        }
        final float[] hsl = new float[3];
        ColorUtils.RGBToHSL((int) (r / 64), (int) (g / 64), (int) (b / 64), hsl);
        hsl[1] = Math.min(1f, hsl[1] * 1.4f + 0.1f); // more saturated
        hsl[2] = Math.max(0.35f, Math.min(0.6f, hsl[2])); // neither black nor white
        return ColorUtils.HSLToColor(hsl);
    }
}
