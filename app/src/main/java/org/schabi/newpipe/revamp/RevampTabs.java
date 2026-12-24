package org.schabi.newpipe.revamp;

import android.content.Context;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;

import org.schabi.newpipe.R;
import org.schabi.newpipe.settings.tabs.Tab;

/** NewPipe Revamp: short names and icons of the bottom navigation bar, like the YouTube app. */
public final class RevampTabs {
    private RevampTabs() { }

    @NonNull
    public static String label(@NonNull final Context context, @NonNull final Tab tab) {
        final int id = tab.getTabId();
        if (id == Tab.Type.DEFAULT_KIOSK.getTabId()) {
            return context.getString(R.string.revamp_tab_home);
        } else if (id == Tab.Type.FEED.getTabId()) {
            return context.getString(R.string.revamp_tab_subscriptions);
        } else if (id == Tab.Type.SUBSCRIPTIONS.getTabId()) {
            return context.getString(R.string.revamp_tab_channels);
        } else if (id == Tab.Type.BOOKMARKS.getTabId()) {
            return context.getString(R.string.revamp_tab_you);
        } else if (id == Tab.Type.HISTORY.getTabId()) {
            return context.getString(R.string.revamp_tab_history);
        } else if (id == Tab.Type.SHORTS.getTabId()) {
            return context.getString(R.string.revamp_tab_shorts);
        }
        return tab.getTabName(context);
    }

    /**
     * Narrows the letters of a long name ("Suscripciones") so it is not cut in the bar.
     *
     * @param label the view showing the name of a tab
     */
    public static void fit(@NonNull final TextView label) {
        final int length = label.getText().length();
        label.setTextScaleX(length > 11 ? 0.8f : length > 9 ? 0.9f : 1f);
    }

    @DrawableRes
    public static int icon(@NonNull final Context context, @NonNull final Tab tab) {
        final int id = tab.getTabId();
        if (id == Tab.Type.DEFAULT_KIOSK.getTabId()) {
            return R.drawable.ic_home;
        } else if (id == Tab.Type.BOOKMARKS.getTabId()) {
            return R.drawable.ic_person;
        }
        return tab.getTabIconRes(context);
    }
}
