package org.schabi.newpipe.views;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * NewPipe Revamp: root of the player. In the floating window, a drag that starts on a button
 * (play, next, fullscreen…) still moves the window: once the finger has moved a little, or a
 * second finger touches for resizing, the touch is taken from the button and given to the
 * window's gestures. A plain tap still presses the button, and seek bars keep their drags
 * (they ask not to be interrupted).
 */
public class RevampPlayerRootLayout extends RelativeLayout {
    @Nullable
    private View.OnTouchListener dragListener;
    private final int touchSlop;
    private float downRawX;
    private float downRawY;

    public RevampPlayerRootLayout(@NonNull final Context context) {
        this(context, null);
    }

    public RevampPlayerRootLayout(@NonNull final Context context,
                                  @Nullable final AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /**
     * Turns the drag takeover on (floating window) or off (null).
     *
     * @param listener the window's gesture listener, or null
     */
    public void setRevampDragListener(@Nullable final View.OnTouchListener listener) {
        dragListener = listener;
    }

    @Override
    public boolean onInterceptTouchEvent(final MotionEvent ev) {
        if (dragListener == null) {
            return super.onInterceptTouchEvent(ev);
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                return takeOver(ev); // two fingers: resizing
            case MotionEvent.ACTION_MOVE:
                if (ev.getPointerCount() == 1
                        && Math.hypot(ev.getRawX() - downRawX, ev.getRawY() - downRawY)
                        > touchSlop) {
                    return takeOver(ev);
                }
                return false;
            default:
                return false;
        }
    }

    /* The gestures never saw this touch start (a button had it): tell them it starts now. */
    @SuppressLint("ClickableViewAccessibility")
    private boolean takeOver(final MotionEvent ev) {
        if (dragListener != null && ev.getPointerCount() == 1) {
            final MotionEvent down = MotionEvent.obtain(ev);
            down.setAction(MotionEvent.ACTION_DOWN);
            dragListener.onTouch(this, down);
            down.recycle();
        }
        return true;
    }
}
