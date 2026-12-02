package org.schabi.newpipe.views;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * NewPipe Revamp: content of the floating window. It reads every touch itself, before its
 * children, so the window always answers the same way:
 * <ul>
 *     <li>one finger that moves: drags the window (even if it started on a button);</li>
 *     <li>two fingers: resize the window;</li>
 *     <li>a tap on a button: presses the button;</li>
 *     <li>a tap anywhere else: shows or hides the controls.</li>
 * </ul>
 */
public class RevampFloatingView extends FrameLayout {

    /** What the window does with the gestures. */
    public interface Listener {
        /** A tap that did not land on a button. */
        void onFloatingTap();

        /** The window starts being dragged. */
        void onFloatingDragStart();

        /**
         * The finger moved while dragging.
         *
         * @param dx horizontal distance on screen since the finger touched, in pixels
         * @param dy vertical distance on screen since the finger touched, in pixels
         */
        void onFloatingDrag(float dx, float dy);

        /**
         * The finger was lifted after a drag.
         *
         * @param velocityX horizontal speed when lifted, in pixels per second
         */
        void onFloatingDragEnd(float velocityX);

        /** Two fingers touched: resizing starts. */
        void onFloatingResizeStart();

        /**
         * The fingers moved apart or together.
         *
         * @param factor distance between the fingers divided by the previous one
         */
        void onFloatingResize(float factor);

        /** Resizing ended. */
        void onFloatingResizeEnd();
    }

    private static final int IDLE = 0;
    private static final int PRESSED = 1;
    private static final int DRAG = 2;
    private static final int RESIZE = 3;
    /* resizing ended but a finger is still down: ignore it until it is lifted */
    private static final int DONE = 4;

    @Nullable
    private Listener listener;
    private final int touchSlop;
    private int state = IDLE;
    /* whether a button took the first touch (then it gets the tap) */
    private boolean childHasTouch;
    private float downRawX;
    private float downRawY;
    private double lastDistance;
    @Nullable
    private VelocityTracker velocityTracker;

    /* temporary diagnosis: touches that reach the window, inside it and outside it */
    @Nullable
    private TextView debugView;
    @Nullable
    private String debugInfo;
    private int touchesInside;
    private int touchesOutside;
    private String lastAction = "-";

    public RevampFloatingView(@NonNull final Context context) {
        this(context, null);
    }

    public RevampFloatingView(@NonNull final Context context,
                              @Nullable final AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    /**
     * Sets what happens with the gestures.
     *
     * @param newListener the window, or null to ignore gestures
     */
    public void setListener(@Nullable final Listener newListener) {
        listener = newListener;
        state = IDLE;
        releaseTracker();
    }

    /**
     * Temporary diagnosis: shows how many touches reach the window.
     *
     * @param view the text to write in
     * @param info a second line with the window's settings
     */
    public void setDebug(@Nullable final TextView view, @Nullable final String info) {
        debugView = view;
        debugInfo = info;
        showDebug();
    }

    private void showDebug() {
        if (debugView != null) {
            debugView.setText("dentro " + touchesInside + " · fuera " + touchesOutside
                    + " · " + lastAction + (debugInfo == null ? "" : "\n" + debugInfo));
        }
    }

    @Override
    public boolean dispatchTouchEvent(final MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
            touchesOutside++;
            lastAction = "OUTSIDE";
            showDebug();
            return true;
        }
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchesInside++;
        }
        lastAction = MotionEvent.actionToString(ev.getActionMasked()).replace("ACTION_", "")
                + " " + state;
        showDebug();
        final Listener l = listener;
        if (l == null) {
            return super.dispatchTouchEvent(ev);
        }
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            // every touch starts clean, whatever happened to the previous one
            releaseTracker();
            velocityTracker = VelocityTracker.obtain();
            downRawX = ev.getRawX();
            downRawY = ev.getRawY();
            state = PRESSED;
            // this view itself is not clickable, so "true" means a button took it
            childHasTouch = super.dispatchTouchEvent(ev);
            trackVelocity(ev);
            return true;
        }
        trackVelocity(ev);

        switch (state) {
            case PRESSED:
                return onPressed(l, ev, action);
            case DRAG:
                onDragging(l, ev, action);
                return true;
            case RESIZE:
                onResizing(l, ev, action);
                return true;
            case DONE:
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    finish();
                }
                return true;
            default:
                return true;
        }
    }

    private boolean onPressed(final Listener l, final MotionEvent ev, final int action) {
        if (action == MotionEvent.ACTION_POINTER_DOWN && ev.getPointerCount() == 2) {
            cancelChildren(ev);
            state = RESIZE;
            lastDistance = pointerDistance(ev);
            l.onFloatingResizeStart();
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE
                && Math.hypot(ev.getRawX() - downRawX, ev.getRawY() - downRawY) > touchSlop) {
            cancelChildren(ev);
            state = DRAG;
            l.onFloatingDragStart();
            l.onFloatingDrag(ev.getRawX() - downRawX, ev.getRawY() - downRawY);
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            if (childHasTouch) {
                super.dispatchTouchEvent(ev); // the button gets its click
            } else {
                l.onFloatingTap();
            }
            finish();
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            if (childHasTouch) {
                super.dispatchTouchEvent(ev);
            }
            finish();
            return true;
        }
        if (childHasTouch) {
            super.dispatchTouchEvent(ev); // small moves keep the button pressed
        }
        return true;
    }

    private void onDragging(final Listener l, final MotionEvent ev, final int action) {
        if (action == MotionEvent.ACTION_MOVE) {
            l.onFloatingDrag(ev.getRawX() - downRawX, ev.getRawY() - downRawY);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float velocityX = 0;
            if (velocityTracker != null) {
                velocityTracker.computeCurrentVelocity(1000);
                velocityX = velocityTracker.getXVelocity();
            }
            finish();
            l.onFloatingDragEnd(velocityX);
        }
        // a second finger while dragging is ignored
    }

    private void onResizing(final Listener l, final MotionEvent ev, final int action) {
        if (action == MotionEvent.ACTION_MOVE && ev.getPointerCount() >= 2) {
            final double distance = pointerDistance(ev);
            if (lastDistance > 0 && distance > 0) {
                l.onFloatingResize((float) (distance / lastDistance));
            }
            lastDistance = distance;
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            state = DONE;
            l.onFloatingResizeEnd();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            finish();
            l.onFloatingResizeEnd();
        }
    }

    private void finish() {
        state = IDLE;
        childHasTouch = false;
        releaseTracker();
    }

    /* The button that had the touch lets it go (it will not be clicked). */
    private void cancelChildren(final MotionEvent ev) {
        if (!childHasTouch) {
            return;
        }
        childHasTouch = false;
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
