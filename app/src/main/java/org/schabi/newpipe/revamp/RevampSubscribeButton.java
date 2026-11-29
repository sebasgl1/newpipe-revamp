package org.schabi.newpipe.revamp;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.subscription.SubscriptionEntity;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.local.subscription.SubscriptionManager;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.util.image.ImageStrategy;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: the YouTube app's "Suscribirse" button.
 * Not subscribed = solid pill (white on dark theme, black on light theme);
 * subscribed = grey pill with the normal text colour.
 */
public final class RevampSubscribeButton {
    private RevampSubscribeButton() { }

    /* Paints the button like the YouTube app. */
    public static void style(@NonNull final TextView button, final boolean subscribed) {
        style(button, subscribed, false);
    }

    /*
     * Paints the button; {@code onDark} is for buttons drawn over a video (Shorts), which
     * must stay white whatever the app theme is.
     */
    public static void style(@NonNull final TextView button, final boolean subscribed,
                             final boolean onDark) {
        final Context ctx = button.getContext();
        if (onDark) {
            button.setText(subscribed ? R.string.subscribed_button_title
                    : R.string.subscribe_button_title);
            ViewCompat.setBackgroundTintList(button, ColorStateList.valueOf(
                    subscribed ? 0x40FFFFFF : Color.WHITE));
            button.setTextColor(subscribed ? Color.WHITE : Color.BLACK);
            return;
        }
        final int strong = ThemeHelper.resolveColorFromAttr(ctx, R.attr.actionColor);
        final int bg = ThemeHelper.resolveColorFromAttr(ctx, android.R.attr.windowBackground);
        final int chip = ThemeHelper.resolveColorFromAttr(ctx, R.attr.revamp_chip_color);
        button.setText(subscribed ? R.string.subscribed_button_title
                : R.string.subscribe_button_title);
        ViewCompat.setBackgroundTintList(button,
                ColorStateList.valueOf(subscribed ? chip : strong));
        button.setTextColor(subscribed ? strong : bg);
    }

    /*
     * Shows the button for the uploader of {@code info} and keeps it in sync with the local
     * subscriptions database. Returns the subscription to dispose when the view goes away.
     */
    @Nullable
    public static Disposable bind(@Nullable final TextView button,
                                  @NonNull final StreamInfo info) {
        return bind(button, info, false);
    }

    /*
     * Same as above; {@code onDark} paints it for a dark background (Shorts).
     */
    @Nullable
    public static Disposable bind(@Nullable final TextView button,
                                  @NonNull final StreamInfo info, final boolean onDark) {
        if (button == null) {
            return null;
        }
        final String url = info.getUploaderUrl();
        if (TextUtils.isEmpty(url)) {
            button.setVisibility(View.GONE);
            return null;
        }
        final SubscriptionManager manager = new SubscriptionManager(button.getContext());
        button.setVisibility(View.VISIBLE);
        style(button, false, onDark);
        return manager.subscriptionTable()
                .getSubscriptionFlowable(info.getServiceId(), url)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(list -> {
                    final boolean subscribed = !list.isEmpty();
                    style(button, subscribed, onDark);
                    button.setOnClickListener(v -> {
                        if (subscribed) {
                            // like YouTube, ask before unsubscribing: the button is easy to
                            // tap by accident
                            final SubscriptionEntity existing = list.get(0);
                            new AlertDialog.Builder(v.getContext())
                                    .setMessage(v.getContext().getString(
                                            R.string.revamp_unsubscribe_question,
                                            info.getUploaderName()))
                                    .setNegativeButton(R.string.cancel, null)
                                    .setPositiveButton(R.string.unsubscribe, (d, w) ->
                                            run(Completable.fromAction(() ->
                                                    manager.deleteSubscription(existing))))
                                    .show();
                            return;
                        }
                        final SubscriptionEntity entity = new SubscriptionEntity();
                        entity.setServiceId(info.getServiceId());
                        entity.setUrl(url);
                        entity.setName(info.getUploaderName());
                        entity.setAvatarUrl(
                                ImageStrategy.imageListToDbUrl(info.getUploaderAvatars()));
                        if (info.getUploaderSubscriberCount() >= 0) {
                            entity.setSubscriberCount(info.getUploaderSubscriberCount());
                        }
                        final Completable action = Completable.fromAction(() ->
                                manager.insertSubscription(entity));
                        run(action);
                    });
                }, e -> button.setVisibility(View.GONE));
    }

    private static void run(final Completable action) {
        //noinspection ResultOfMethodCallIgnored
        action.subscribeOn(Schedulers.io()).subscribe(() -> { }, e -> { });
    }
}
