package org.schabi.newpipe.revamp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * NewPipe Revamp: the coloured circle with an initial that the YouTube app shows for channels
 * without a picture. The colour depends on the name, so a channel always gets the same one.
 */
public final class RevampLetterAvatar extends Drawable {
    private static final int[] COLORS = {
            0xFF5C6BC0, 0xFF26A69A, 0xFFEF6C00, 0xFF8E24AA, 0xFF43A047,
            0xFFD81B60, 0xFF1E88E5, 0xFF6D4C41, 0xFF00897B, 0xFFF4511E,
    };

    private final Paint circle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String letter;
    private final Rect bounds = new Rect();

    /**
     * Makes the avatar for a channel.
     *
     * @param name the channel's name (may be empty)
     */
    public RevampLetterAvatar(@Nullable final String name) {
        final String n = name == null ? "" : name.replaceFirst("^[@\\s]+", "").trim();
        letter = n.isEmpty() ? "?" : n.substring(0, n.offsetByCodePoints(0, 1))
                .toUpperCase(Locale.getDefault());
        circle.setColor(COLORS[Math.abs(n.hashCode() % COLORS.length)]);
        text.setColor(Color.WHITE);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    public void draw(@NonNull final Canvas canvas) {
        final Rect b = getBounds();
        final float r = Math.min(b.width(), b.height()) / 2f;
        canvas.drawCircle(b.exactCenterX(), b.exactCenterY(), r, circle);
        text.setTextSize(r);
        text.getTextBounds(letter, 0, letter.length(), bounds);
        canvas.drawText(letter, b.exactCenterX(), b.exactCenterY() + bounds.height() / 2f,
                text);
    }

    @Override
    public void setAlpha(final int alpha) {
        circle.setAlpha(alpha);
        text.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(@Nullable final ColorFilter colorFilter) {
        circle.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
