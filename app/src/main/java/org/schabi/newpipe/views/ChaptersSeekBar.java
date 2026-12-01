/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.schabi.newpipe.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.extractor.stream.StreamSegment;

import java.util.Collections;
import java.util.List;

/**
 * A {@link FocusAwareSeekBar} that renders narrow transparent gaps at chapter boundaries,
 * giving the seekbar a segmented "chopped" appearance.
 * Call {@link #setChapters(List, long)} whenever a new stream loads.
 */
public final class ChaptersSeekBar extends FocusAwareSeekBar {

    private static final float GAP_WIDTH_DP = 2f;

    private final Paint gapPaint = new Paint();

    @NonNull private List<StreamSegment> chapters = Collections.emptyList();
    private long durationSeconds = 0;

    // NewPipe Revamp: SponsorBlock segments, drawn as coloured stretches of the bar
    private static final float MARK_HEIGHT_DP = 3f;
    private final Paint markPaint = new Paint();
    @NonNull private long[] revampMarks = new long[0];
    @NonNull private int[] revampMarkColors = new int[0];

    public ChaptersSeekBar(@NonNull final Context context) {
        super(context);
        init();
    }

    public ChaptersSeekBar(@NonNull final Context context,
                           @Nullable final AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ChaptersSeekBar(@NonNull final Context context,
                           @Nullable final AttributeSet attrs,
                           final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        markPaint.setStyle(Paint.Style.FILL);
        gapPaint.setStyle(Paint.Style.FILL);
        gapPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
    }

    /**
     * Stores chapter data for rendering segment gaps.
     *
     * @param newChapters     list of {@link StreamSegment}s; may be empty but never null
     * @param newDurationSecs total duration in seconds; used to compute fractional positions
     */
    public void setChapters(@NonNull final List<StreamSegment> newChapters,
                            final long newDurationSecs) {
        chapters = newChapters;
        durationSeconds = newDurationSecs;
        invalidate();
    }

    /**
     * NewPipe Revamp: segments to show on the bar (SponsorBlock).
     *
     * @param marks  start and end of each segment, in the units of the bar (milliseconds)
     * @param colors one colour per segment
     */
    public void setRevampMarks(@NonNull final long[] marks, @NonNull final int[] colors) {
        if (marks != revampMarks) {
            revampMarks = marks;
            revampMarkColors = colors;
            invalidate();
        }
    }

    /* Draws the SponsorBlock segments over the track, under the thumb. */
    private void drawRevampMarks(@NonNull final Canvas canvas) {
        final int max = getMax();
        final float trackWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        if (max <= 0 || trackWidth <= 0) {
            return;
        }
        final float half = MARK_HEIGHT_DP * getResources().getDisplayMetrics().density / 2f;
        final float cy = getPaddingTop() + (getHeight() - getPaddingTop()
                - getPaddingBottom()) / 2f;
        for (int i = 0; i + 1 < revampMarks.length; i += 2) {
            final float x1 = getPaddingLeft() + trackWidth * Math.min(1f,
                    revampMarks[i] / (float) max);
            final float x2 = getPaddingLeft() + trackWidth * Math.min(1f,
                    revampMarks[i + 1] / (float) max);
            markPaint.setColor(i / 2 < revampMarkColors.length
                    ? revampMarkColors[i / 2] : 0xFF00D400);
            canvas.drawRect(x1, cy - half, x2, cy + half, markPaint);
        }
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        if (revampMarks.length > 0 && (chapters.isEmpty() || durationSeconds <= 0)) {
            super.onDraw(canvas);
            drawRevampMarks(canvas);
            redrawThumb(canvas);
            return;
        }
        if (chapters.isEmpty() || durationSeconds <= 0) {
            super.onDraw(canvas);
            return;
        }

        // Draw the seekbar into an offscreen layer so CLEAR mode can punch transparent gaps
        final int sc = canvas.saveLayer(null, null);
        super.onDraw(canvas);

        final float density = getResources().getDisplayMetrics().density;
        final float gapHalfWidth = (GAP_WIDTH_DP * density) / 2f;
        final int paddingLeft = getPaddingLeft();
        final float trackWidth = getWidth() - paddingLeft - getPaddingRight();

        if (trackWidth > 0) {
            for (final StreamSegment seg : chapters) {
                final int startSec = seg.getStartTimeSeconds();
                // Skip the very first position and anything at or past the end
                if (startSec <= 0 || startSec >= durationSeconds) {
                    continue;
                }
                final float x = paddingLeft + (startSec / (float) durationSeconds) * trackWidth;
                canvas.drawRect(x - gapHalfWidth, 0, x + gapHalfWidth, getHeight(), gapPaint);
            }
        }

        canvas.restoreToCount(sc);
        drawRevampMarks(canvas);

        // Redraw the thumb on top so it visually overlaps the gaps
        redrawThumb(canvas);
    }

    private void redrawThumb(@NonNull final Canvas canvas) {
        final Drawable thumb = getThumb();
        if (thumb != null) {
            final int thumbSave = canvas.save();
            canvas.translate(getPaddingLeft() - getThumbOffset(), getPaddingTop());
            thumb.draw(canvas);
            canvas.restoreToCount(thumbSave);
        }
    }
}
