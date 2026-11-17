package org.schabi.newpipe.revamp;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * NewPipe Revamp: holds the player above the scrolling details. Its content is measured with
 * no height limit, exactly as the app bar used to do, so the player chooses its own height
 * (16:9, taller for vertical videos, the whole screen in fullscreen) instead of stretching
 * to fill the screen.
 */
public class RevampWrapHeightLayout extends FrameLayout {
    public RevampWrapHeightLayout(@NonNull final Context context) {
        super(context);
    }

    public RevampWrapHeightLayout(@NonNull final Context context,
                                  @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(final int widthMeasureSpec, final int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec,
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        // never taller than the space there is
        final int limit = MeasureSpec.getSize(heightMeasureSpec);
        if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED
                && getMeasuredHeight() > limit) {
            setMeasuredDimension(getMeasuredWidth(), limit);
        }
    }
}
