package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.AbsSeekBar;
import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * NewPipe Revamp: root of the player. In the floating window it handles moving (one finger)
 * and resizing (two fingers) by itself, before any child sees the touch, so it works the same
 * wherever the finger lands: on the video, on a button, with the controls shown or hidden.
 * A plain tap still reaches the button or the player's gestures, and seek bars keep their
 * drags (they ask the parent not to take them).
 */
public class RevampPlayerRootLayout extends RelativeLayout {

    /** What the floating window does with the gestures. */
    public interface DragCallback {
        /** One finger started moving the window. */
        void onRevampDragStart();

        /**
         * The finger moved.
         *
         * @param ev the touch, in this view's coordinates
         * @param dx horizontal distance from where the finger first touched, in pixels
         * @param dy vertical distance from where the finger first touched, in pixels
         */
        void onRevampDragMove(@NonNull MotionEvent ev, float dx, float dy);

        /**
         * The finger was lifted (or the touch was taken by the system).
         *
         * @param ev        the last touch, in this view's coordinates
         * @param cancelled true if the system took the touch
         * @param velocityX horizontal speed when lifted, in pixels per second
         */
        void onRevampDragEnd(@NonNull MotionEvent ev, boolean cancelled, float velocityX);

        /** A second finger touched: resizing starts. */
        void onRevampResizeStart();

        /**
         * The fingers moved apart or together.
         *
         * @param factor new size divided by the previous one
         */
        void onRevampResize(float factor);

        /** Resizing ended. */
        void onRevampResizeEnd();
    }

    private static final int IDLE = 0;
    private static final int DRAG = 1;
    private static final int RESIZE = 2;
    /* resizing ended but a finger is still down: ignore it until it is lifted */
    private static final int DONE = 3;

    @Nullable
    private DragCallback callback;
    private final int touchSlop;
    private int state = IDLE;
    /* a child (a seek bar) asked to keep this touch */
    private boolean childClaimed;
    private float downRawX;
    private float downRawY;
    private float lastDx;
    private float lastDy;
    private double lastDistance;
    @Nullable
    private VelocityTracker velocityTracker;

    public RevampPlayerRootLayout(@NonNull final Context context) {
        this(context, null);
    }

    public RevampPlayerRootLayout(@NonNull final Context context,
                                  @Nullable final AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /**
     * Turns the window gestures on (floating window) or off (null).
     *
     * @param dragCallback what to do with the gestures, or null
     */
    public void setRevampDragCallback(@Nullable final DragCallback dragCallback) {
        callback = dragCallback;
        state = IDLE;
        releaseTracker();
    }

    @Override
    public void requestDisallowInterceptTouchEvent(final boolean disallow) {
        if (disallow) {
            childClaimed = true; // until the next touch starts
        }
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    public boolean dispatchTouchEvent(final MotionEvent ev) {
        if (callback == null) {
            return super.dispatchTouchEvent(ev);
        }
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            // every touch starts clean, whatever happened to the previous one
            state = IDLE;
            // a seek bar keeps its drags, whether or not it asks for them
            childClaimed = isOnSeekBar(this, ev.getX(), ev.getY());
            downRawX = ev.getRawX();
            downRawY = ev.getRawY();
            releaseTracker();
            velocityTracker = VelocityTracker.obtain();
        }
        trackVelocity(ev);

        switch (state) {
            case DRAG:
                handleDrag(ev, action);
                return true;
            case RESIZE:
                handleResize(ev, action);
                return true;
            case DONE:
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    state = IDLE;
                    releaseTracker();
                }
                return true;
            default:
                break;
        }

        if (!childClaimed) {
            if (action == MotionEvent.ACTION_POINTER_DOWN && ev.getPointerCount() == 2) {
                cancelChildren(ev);
                state = RESIZE;
                lastDistance = pointerDistance(ev);
                callback.onRevampResizeStart();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE && ev.getPointerCount() == 1
                    && Math.hypot(ev.getRawX() - downRawX, ev.getRawY() - downRawY)
                    > touchSlop) {
                cancelChildren(ev);
                state = DRAG;
                callback.onRevampDragStart();
                moveBy(ev, ev.getRawX() - downRawX, ev.getRawY() - downRawY);
                return true;
            }
        }
        final boolean handled = super.dispatchTouchEvent(ev);
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            releaseTracker();
        }
        return handled;
    }

    private void handleDrag(final MotionEvent ev, final int action) {
        if (callback == null) {
            return;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            moveBy(ev, ev.getRawX() - downRawX, ev.getRawY() - downRawY);
        } else if (action == MotionEvent.ACTION_POINTER_UP && ev.getActionIndex() == 0
                && ev.getPointerCount() > 1) {
            // the finger that was moving the window was lifted, another one stays: carry on
            // with that one from where the window is, without a jump
            final float offsetX = ev.getRawX() - ev.getX();
            final float offsetY = ev.getRawY() - ev.getY();
            downRawX = ev.getX(1) + offsetX - lastDx;
            downRawY = ev.getY(1) + offsetY - lastDy;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float velocityX = 0;
            if (velocityTracker != null) {
                velocityTracker.computeCurrentVelocity(1000);
                velocityX = velocityTracker.getXVelocity();
            }
            state = IDLE;
            releaseTracker();
            callback.onRevampDragEnd(ev, action == MotionEvent.ACTION_CANCEL, velocityX);
        }
    }

    private void handleResize(final MotionEvent ev, final int action) {
        if (callback == null) {
            return;
        }
        if (action == MotionEvent.ACTION_MOVE && ev.getPointerCount() >= 2) {
            final double distance = pointerDistance(ev);
            if (lastDistance > 0 && distance > 0) {
                callback.onRevampResize((float) (distance / lastDistance));
            }
            lastDistance = distance;
        } else if (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_CANCEL) {
            final boolean finished = action != MotionEvent.ACTION_POINTER_UP;
            state = finished ? IDLE : DONE;
            if (finished) {
                releaseTracker();
            }
            callback.onRevampResizeEnd();
        }
    }

    private void moveBy(final MotionEvent ev, final float dx, final float dy) {
        lastDx = dx;
        lastDy = dy;
        if (callback != null) {
            callback.onRevampDragMove(ev, dx, dy);
        }
    }

    /* Whether the point (in the group's coordinates) is on a visible, enabled seek bar. */
    private static boolean isOnSeekBar(final ViewGroup group, final float x, final float y) {
        for (int i = group.getChildCount() - 1; i >= 0; i--) {
            final View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0f) {
                continue;
            }
            final float localX = x + group.getScrollX() - child.getLeft()
                    - child.getTranslationX();
            final float localY = y + group.getScrollY() - child.getTop()
                    - child.getTranslationY();
            if (localX < 0 || localY < 0
                    || localX >= child.getWidth() || localY >= child.getHeight()) {
                continue;
            }
            if (child instanceof AbsSeekBar) {
                return child.isEnabled();
            }
            if (child instanceof ViewGroup && isOnSeekBar((ViewGroup) child, localX, localY)) {
                return true;
            }
        }
        return false;
    }

    /* Buttons and the player's tap gestures stop following this touch. */
    private void cancelChildren(final MotionEvent ev) {
        final MotionEvent cancel = MotionEvent.obtain(ev);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    /* Distance between the first two fingers (the same inside the window or on screen). */
    private static double pointerDistance(final MotionEvent ev) {
        if (ev.getPointerCount() < 2) {
            return -1;
        }
        return Math.hypot(ev.getX(0) - ev.getX(1), ev.getY(0) - ev.getY(1));
    }

    private void trackVelocity(final MotionEvent ev) {
        if (velocityTracker == null) {
            return;
        }
        // screen coordinates: the window moves under the finger
        final MotionEvent onScreen = MotionEvent.obtain(ev);
        onScreen.setLocation(ev.getRawX(), ev.getRawY());
        velocityTracker.addMovement(onScreen);
        onScreen.recycle();
    }

    private void releaseTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }
}
