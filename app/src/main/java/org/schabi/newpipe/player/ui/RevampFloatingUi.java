package org.schabi.newpipe.player.ui;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.TextureView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.math.MathUtils;
import androidx.core.widget.ImageViewCompat;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.video.VideoSize;

import org.schabi.newpipe.MainActivity;
import org.schabi.newpipe.R;
import org.schabi.newpipe.player.Player;
import org.schabi.newpipe.player.notification.NotificationConstants;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.util.DeviceUtils;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.views.RevampFloatingView;

/**
 * NewPipe Revamp: the floating window, written from scratch. It is a single small window with
 * the video, a few buttons and simple gestures, and nothing else on screen (no full-screen
 * layer for closing, which on some phones blocked the touches). It can be made see-through,
 * and it can let touches go to the app behind it.
 */
public final class RevampFloatingUi extends PlayerUi implements RevampFloatingView.Listener {
    private static final String TAG = "RevampFloatingUi";
    private static final boolean DEBUG = MainActivity.DEBUG;

    private static final String KEY_WIDTH = "revamp_floating_width";
    private static final String KEY_X = "revamp_floating_x";
    private static final String KEY_Y = "revamp_floating_y";
    private static final String KEY_OPACITY = "revamp_popup_opacity";
    /* opacity steps of the transparency button, in percent */
    private static final int[] OPACITY_STEPS = {100, 85, 70, 55, 40, 25};
    private static final long CONTROLS_TIMEOUT = 3000;
    private static final float TOSS_VELOCITY = 1800f;
    /* Android lets touches go through a window up to 80 % opacity (phones may change it) */
    private static final float PASS_THROUGH_DEFAULT = 0.8f;
    private static final float PASS_THROUGH_MARGIN = 0.05f;
    /* height divided by width; 16:9 until the video says otherwise */
    private static final float DEFAULT_RATIO = 9f / 16f;

    @Nullable
    private final WindowManager windowManager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hideControls = this::hideControlsNow;

    @Nullable
    private RevampFloatingView root;
    @Nullable
    private WindowManager.LayoutParams params;
    private TextureView videoView;
    private View loading;
    private View controls;
    private ImageButton playButton;
    @Nullable
    private ImageView handle;
    @Nullable
    private ValueAnimator snapAnimator;

    private float ratio = DEFAULT_RATIO;
    private int screenWidth;
    private int screenHeight;
    private int dragStartX;
    private int dragStartY;
    private float resizeWidth;
    /* touches go to the app behind the window */
    private boolean touchThrough;

    public RevampFloatingUi(@NonNull final Player player) {
        super(player);
        windowManager = ContextCompat.getSystemService(context, WindowManager.class);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Life cycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void setupAfterIntent() {
        super.setupAfterIntent();
        if (root == null) {
            createWindow();
        }
        attachVideo();
    }

    @Override
    public void initPlayer() {
        super.initPlayer();
        attachVideo(); // a new ExoPlayer was made
    }

    @Override
    public void initPlayback() {
        super.initPlayback();
        player.useVideoAndSubtitles(player.isScreenOn());
        attachVideo();
    }

    @Override
    public void destroyPlayer() {
        super.destroyPlayer();
        detachVideo();
    }

    @Override
    public void destroy() {
        super.destroy();
        handler.removeCallbacksAndMessages(null);
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        detachVideo();
        removeHandle();
        if (root != null) {
            root.setListener(null);
            try {
                if (windowManager != null && root.getParent() != null) {
                    windowManager.removeView(root);
                }
            } catch (final IllegalArgumentException e) {
                Log.w(TAG, "Could not remove the floating window", e);
            }
            root = null;
        }
    }

    @SuppressLint("InflateParams")
    private void createWindow() {
        if (windowManager == null) {
            return;
        }
        updateScreenSize();
        root = (RevampFloatingView) LayoutInflater.from(context)
                .inflate(R.layout.revamp_floating_window, null);
        videoView = root.findViewById(R.id.revampFloatingVideo);
        loading = root.findViewById(R.id.revampFloatingLoading);
        controls = root.findViewById(R.id.revampFloatingControls);
        playButton = root.findViewById(R.id.revampFloatingPlay);

        root.findViewById(R.id.revampFloatingClose).setOnClickListener(v -> close());
        root.findViewById(R.id.revampFloatingExpand).setOnClickListener(v -> openInApp());
        playButton.setOnClickListener(v -> {
            player.playPause();
            showControls();
        });
        root.findViewById(R.id.revampFloatingOpacity).setOnClickListener(v -> nextOpacity());
        root.findViewById(R.id.revampFloatingGhost).setOnClickListener(v ->
                setTouchThrough(true));

        // rounded corners, like Android's picture-in-picture window
        final float radius = DeviceUtils.dpToPx(12, context);
        root.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(final View view, final Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        root.setClipToOutline(true);
        root.setListener(this);
        // white icons (set here: the window is not inside an activity, so the layout's
        // compat attributes do not apply)
        final ColorStateList white = ColorStateList.valueOf(Color.WHITE);
        for (final int id : new int[]{R.id.revampFloatingClose, R.id.revampFloatingExpand,
                R.id.revampFloatingPlay, R.id.revampFloatingOpacity, R.id.revampFloatingGhost}) {
            ImageViewCompat.setImageTintList(root.findViewById(id), white);
        }

        final SharedPreferences prefs = player.getPrefs();
        final int defaultWidth = (int) (Math.min(screenWidth, screenHeight) * 0.6f);
        final int width = clampWidth(prefs.getInt(KEY_WIDTH, defaultWidth));
        params = new WindowManager.LayoutParams(width, heightFor(width), windowType(),
                baseFlags(), PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = prefs.getInt(KEY_X, screenWidth - width - DeviceUtils.dpToPx(8, context));
        params.y = prefs.getInt(KEY_Y, screenHeight / 2);
        params.alpha = opacity() / 100f;
        clampPosition();
        try {
            windowManager.addView(root, params);
            showDebugInfo();
        } catch (final RuntimeException e) {
            Log.e(TAG, "Could not show the floating window", e);
            root = null;
            params = null;
        }
        updatePlayButton();
    }

    private static int windowType() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    /* Never takes the keyboard, never blocks touches outside it. */
    private int baseFlags() {
        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                // temporary diagnosis: also tell us about touches outside the window
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        if (player.isPlaying()) {
            flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        }
        if (touchThrough) {
            flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        }
        return flags;
    }

    private void applyFlagsAndAlpha() {
        if (params == null) {
            return;
        }
        params.flags = baseFlags();
        final float alpha = opacity() / 100f;
        params.alpha = touchThrough ? Math.min(alpha, passThroughAlpha()) : alpha;
        updateLayout();
    }

    private void updateLayout() {
        if (root != null && params != null && windowManager != null
                && root.getParent() != null) {
            windowManager.updateViewLayout(root, params);
            showDebugInfo();
        }
    }

    /* Temporary diagnosis: the window's settings, under the touch counters. */
    private void showDebugInfo() {
        if (root == null || params == null) {
            return;
        }
        root.setDebug(root.findViewById(R.id.revampFloatingDebug), String.format(
                java.util.Locale.ROOT, "flags %x · alpha %.2f · max %.2f · %dx%d @%d,%d",
                params.flags, params.alpha, passThroughAlpha() + PASS_THROUGH_MARGIN,
                params.width, params.height, params.x, params.y));
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Video
    //////////////////////////////////////////////////////////////////////////*/

    private void attachVideo() {
        final ExoPlayer exo = player.getExoPlayer();
        if (exo != null && videoView != null) {
            exo.setVideoTextureView(videoView);
        }
    }

    private void detachVideo() {
        final ExoPlayer exo = player.getExoPlayer();
        if (exo != null && videoView != null) {
            exo.clearVideoTextureView(videoView);
        }
    }

    @Override
    public void onVideoSizeChanged(@NonNull final VideoSize videoSize) {
        super.onVideoSizeChanged(videoSize);
        if (videoSize.width <= 0 || videoSize.height <= 0) {
            return;
        }
        final float newRatio = videoSize.height
                / (videoSize.width * videoSize.pixelWidthHeightRatio);
        if (Math.abs(newRatio - ratio) < 0.01f) {
            return;
        }
        ratio = MathUtils.clamp(newRatio, 0.3f, 2f);
        if (params != null) {
            params.width = clampWidth(params.width);
            params.height = heightFor(params.width);
            clampPosition();
            updateLayout();
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Playback states
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onPlaying() {
        super.onPlaying();
        if (loading != null) {
            loading.setVisibility(View.GONE);
        }
        updatePlayButton();
        applyFlagsAndAlpha(); // keeps the screen on
    }

    @Override
    public void onBuffering() {
        super.onBuffering();
        if (loading != null) {
            loading.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onPaused() {
        super.onPaused();
        if (loading != null) {
            loading.setVisibility(View.GONE);
        }
        updatePlayButton();
        applyFlagsAndAlpha();
    }

    @Override
    public void onCompleted() {
        super.onCompleted();
        if (loading != null) {
            loading.setVisibility(View.GONE);
        }
        updatePlayButton();
        applyFlagsAndAlpha();
        if (!touchThrough) {
            showControlsKept(); // replay button
        }
    }

    private void updatePlayButton() {
        if (playButton == null) {
            return;
        }
        if (player.getCurrentState() == Player.STATE_COMPLETED) {
            playButton.setImageResource(R.drawable.ic_replay);
            playButton.setContentDescription(context.getString(R.string.play));
        } else if (player.isPlaying()) {
            playButton.setImageResource(R.drawable.ic_pause);
            playButton.setContentDescription(context.getString(R.string.pause));
        } else {
            playButton.setImageResource(R.drawable.ic_play_arrow);
            playButton.setContentDescription(context.getString(R.string.play));
        }
    }

    @Override
    public void onBroadcastReceived(final Intent intent) {
        super.onBroadcastReceived(intent);
        final String action = intent.getAction();
        if (NotificationConstants.ACTION_REVAMP_TOUCH.equals(action)) {
            setTouchThrough(!touchThrough);
        } else if (Intent.ACTION_CONFIGURATION_CHANGED.equals(action)) {
            updateScreenSize();
            if (params != null) {
                params.width = clampWidth(params.width);
                params.height = heightFor(params.width);
                clampPosition();
                updateLayout();
                placeHandle();
            }
        } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
            // no video while the screen is off: saves data and battery
            if (player.isPlaying() || player.isLoading()) {
                player.useVideoAndSubtitles(false);
            }
        } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
            if (player.isPlaying() || player.isLoading()) {
                player.useVideoAndSubtitles(true);
            }
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Buttons
    //////////////////////////////////////////////////////////////////////////*/

    private void close() {
        player.getService().destroyPlayerAndStopService();
    }

    private void openInApp() {
        final PlayQueue queue = player.getPlayQueue();
        if (queue == null) {
            return;
        }
        player.setRecovery();
        NavigationHelper.playOnMainPlayer(context, queue, true);
    }

    private int opacity() {
        return MathUtils.clamp(player.getPrefs().getInt(KEY_OPACITY, 100), 20, 100);
    }

    /* Each tap makes the window more see-through, then back to solid. */
    private void nextOpacity() {
        final int current = opacity();
        int next = OPACITY_STEPS[0];
        for (final int step : OPACITY_STEPS) {
            if (step < current) {
                next = step;
                break;
            }
        }
        player.getPrefs().edit().putInt(KEY_OPACITY, next).apply();
        applyFlagsAndAlpha();
        Toast.makeText(context, context.getString(R.string.revamp_floating_opacity) + ": "
                + next + " %", Toast.LENGTH_SHORT).show();
        showControls();
    }

    /*
     * The most opacity a window may have for touches to go through it, a little lower to be
     * safe. Android 12+ says it (phones may change it).
     */
    private float passThroughAlpha() {
        float max = PASS_THROUGH_DEFAULT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            final InputManager input = ContextCompat.getSystemService(context,
                    InputManager.class);
            if (input != null) {
                max = input.getMaximumObscuringOpacityForTouch();
            }
        }
        return MathUtils.clamp(max - PASS_THROUGH_MARGIN, 0.05f, 1f);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Touch through
    //////////////////////////////////////////////////////////////////////////*/

    /**
     * NewPipe Revamp: whether touches go through the window to the app behind.
     *
     * @return true while touches go through
     */
    public boolean isTouchThrough() {
        return touchThrough;
    }

    private void setTouchThrough(final boolean on) {
        if (root == null || touchThrough == on) {
            return;
        }
        touchThrough = on;
        hideControlsNow();
        applyFlagsAndAlpha();
        if (on) {
            addHandle();
            Toast.makeText(context, R.string.revamp_floating_ghost_on, Toast.LENGTH_LONG)
                    .show();
        } else {
            removeHandle();
        }
        // the notification's button shows the new mode
        context.sendBroadcast(new Intent(NotificationConstants.ACTION_RECREATE_NOTIFICATION)
                .setPackage(context.getPackageName()));
    }

    /* A small eye, in its own window next to the video, turns touch-through off. */
    private void addHandle() {
        if (handle != null || windowManager == null) {
            return;
        }
        final int size = DeviceUtils.dpToPx(36, context);
        final int pad = DeviceUtils.dpToPx(8, context);
        final ImageView eye = new ImageView(context);
        eye.setImageResource(R.drawable.ic_visibility_on);
        eye.setBackgroundResource(R.drawable.revamp_floating_handle_bg);
        eye.setPadding(pad, pad, pad, pad);
        eye.setContentDescription(context.getString(R.string.revamp_floating_ghost_off));
        eye.setOnClickListener(v -> setTouchThrough(false));
        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                windowType(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        try {
            windowManager.addView(eye, lp);
            handle = eye;
            placeHandle();
        } catch (final RuntimeException e) {
            Log.w(TAG, "Could not show the touch-through eye", e);
        }
    }

    /* The eye sits on the top corner of the window that faces the middle of the screen. */
    private void placeHandle() {
        if (handle == null || params == null || windowManager == null
                || handle.getParent() == null) {
            return;
        }
        final WindowManager.LayoutParams lp =
                (WindowManager.LayoutParams) handle.getLayoutParams();
        final boolean onLeft = params.x + params.width / 2 < screenWidth / 2;
        final int x = onLeft ? params.x + params.width - lp.width / 2
                : params.x - lp.width / 2;
        lp.x = MathUtils.clamp(x, 0, Math.max(0, screenWidth - lp.width));
        lp.y = MathUtils.clamp(params.y - lp.height / 2, 0,
                Math.max(0, screenHeight - lp.height));
        windowManager.updateViewLayout(handle, lp);
    }

    private void removeHandle() {
        if (handle != null) {
            try {
                if (windowManager != null && handle.getParent() != null) {
                    windowManager.removeView(handle);
                }
            } catch (final IllegalArgumentException e) {
                Log.w(TAG, "Could not remove the touch-through eye", e);
            }
            handle = null;
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Controls
    //////////////////////////////////////////////////////////////////////////*/

    private void showControls() {
        showControlsKept();
        handler.postDelayed(hideControls, CONTROLS_TIMEOUT);
    }

    private void showControlsKept() {
        if (controls == null) {
            return;
        }
        handler.removeCallbacks(hideControls);
        updatePlayButton();
        controls.setVisibility(View.VISIBLE);
    }

    private void hideControlsNow() {
        handler.removeCallbacks(hideControls);
        if (controls != null) {
            controls.setVisibility(View.GONE);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Gestures (RevampFloatingView.Listener)
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onFloatingTap() {
        if (controls != null && controls.getVisibility() == View.VISIBLE) {
            hideControlsNow();
        } else {
            showControls();
        }
    }

    @Override
    public void onFloatingDragStart() {
        if (params == null) {
            return;
        }
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        updateScreenSize();
        dragStartX = params.x;
        dragStartY = params.y;
    }

    @Override
    public void onFloatingDrag(final float dx, final float dy) {
        if (params == null) {
            return;
        }
        params.x = dragStartX + (int) dx;
        params.y = dragStartY + (int) dy;
        clampPosition();
        updateLayout();
    }

    @Override
    public void onFloatingDragEnd(final float velocityX) {
        if (params == null) {
            return;
        }
        if (Math.abs(velocityX) > TOSS_VELOCITY) {
            snapToSide(velocityX > 0);
        } else {
            snapToSide(params.x + params.width / 2 >= screenWidth / 2);
        }
    }

    @Override
    public void onFloatingResizeStart() {
        if (params == null) {
            return;
        }
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        hideControlsNow();
        updateScreenSize();
        resizeWidth = params.width;
    }

    @Override
    public void onFloatingResize(final float factor) {
        if (params == null) {
            return;
        }
        // unrounded width, so slow pinches still grow
        resizeWidth = MathUtils.clamp(resizeWidth * factor, minWidth(), maxWidth());
        // the center stays where it is
        final int oldWidth = params.width;
        final int oldHeight = params.height;
        params.width = clampWidth(Math.round(resizeWidth));
        params.height = heightFor(params.width);
        params.x += (oldWidth - params.width) / 2;
        params.y += (oldHeight - params.height) / 2;
        clampPosition();
        updateLayout();
    }

    @Override
    public void onFloatingResizeEnd() {
        savePosition();
    }

    /* The window glides to one side of the screen, like Android's picture-in-picture. */
    private void snapToSide(final boolean right) {
        if (params == null) {
            return;
        }
        final int margin = DeviceUtils.dpToPx(8, context);
        final int maxX = Math.max(0, screenWidth - params.width);
        final int target = maxX <= 2 * margin ? maxX / 2 : (right ? maxX - margin : margin);
        if (snapAnimator != null) {
            snapAnimator.cancel();
        }
        snapAnimator = ValueAnimator.ofInt(params.x, target);
        snapAnimator.setDuration(220);
        snapAnimator.setInterpolator(new DecelerateInterpolator());
        snapAnimator.addUpdateListener(animation -> {
            if (params != null) {
                params.x = (int) animation.getAnimatedValue();
                updateLayout();
            }
        });
        snapAnimator.start();
        params.x = target; // saved now, the animation only shows the way there
        savePosition();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Size and position
    //////////////////////////////////////////////////////////////////////////*/

    private int minWidth() {
        return DeviceUtils.dpToPx(140, context);
    }

    /* Not wider than the screen, not taller than 70 % of it. */
    private int maxWidth() {
        return Math.max(minWidth(), (int) Math.min(screenWidth, screenHeight * 0.7f / ratio));
    }

    private int clampWidth(final int width) {
        return MathUtils.clamp(width, minWidth(), maxWidth());
    }

    private int heightFor(final int width) {
        return Math.round(width * ratio);
    }

    private void clampPosition() {
        if (params == null) {
            return;
        }
        params.x = MathUtils.clamp(params.x, 0, Math.max(0, screenWidth - params.width));
        params.y = MathUtils.clamp(params.y, 0, Math.max(0, screenHeight - params.height));
    }

    private void savePosition() {
        if (params == null) {
            return;
        }
        player.getPrefs().edit()
                .putInt(KEY_WIDTH, params.width)
                .putInt(KEY_X, params.x)
                .putInt(KEY_Y, params.y)
                .apply();
        placeHandle();
    }

    /* The area the window may use: the screen without the navigation bar and the notch. */
    private void updateScreenSize() {
        if (windowManager == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            final Rect bounds = windowManager.getCurrentWindowMetrics().getBounds();
            final android.graphics.Insets insets = windowManager.getCurrentWindowMetrics()
                    .getWindowInsets().getInsetsIgnoringVisibility(
                            WindowInsets.Type.navigationBars()
                                    | WindowInsets.Type.displayCutout());
            screenWidth = bounds.width() - insets.left - insets.right;
            screenHeight = bounds.height() - insets.top - insets.bottom;
        } else {
            final DisplayMetrics metrics = new DisplayMetrics();
            windowManager.getDefaultDisplay().getMetrics(metrics);
            screenWidth = metrics.widthPixels;
            screenHeight = metrics.heightPixels;
        }
        if (DEBUG) {
            Log.d(TAG, "screen " + screenWidth + "x" + screenHeight);
        }
    }
}
