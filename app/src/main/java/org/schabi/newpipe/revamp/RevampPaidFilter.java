package org.schabi.newpipe.revamp;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.ContentAvailability;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;

import java.util.ArrayList;
import java.util.List;

/**
 * NewPipe Revamp: hides videos that cannot be played without paying (channel members-only
 * videos and paid / YouTube Premium content), when the setting is on.
 */
public final class RevampPaidFilter {
    private RevampPaidFilter() { }

    public static boolean isEnabled(@NonNull final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.revamp_hide_paid_key), true);
    }

    /** Whether the item is members-only or paid, whatever the setting says. */
    public static boolean isPaid(@Nullable final InfoItem item) {
        if (!(item instanceof StreamInfoItem)) {
            return false;
        }
        final ContentAvailability a = ((StreamInfoItem) item).getContentAvailability();
        return a == ContentAvailability.MEMBERSHIP || a == ContentAvailability.PAID;
    }

    /** Whether the item must not be shown (it is paid and the setting is on). */
    public static boolean isHidden(@NonNull final Context context,
                                   @Nullable final InfoItem item) {
        return isPaid(item) && isEnabled(context);
    }

    /** The same list without paid videos (or the list itself if there is nothing to hide). */
    @NonNull
    public static <T extends InfoItem> List<T> filter(@NonNull final Context context,
                                                      @NonNull final List<T> items) {
        if (!isEnabled(context)) {
            return items;
        }
        List<T> out = null;
        for (int i = 0; i < items.size(); i++) {
            if (isPaid(items.get(i))) {
                if (out == null) {
                    out = new ArrayList<>(items.subList(0, i));
                }
            } else if (out != null) {
                out.add(items.get(i));
            }
        }
        return out == null ? items : out;
    }
}
