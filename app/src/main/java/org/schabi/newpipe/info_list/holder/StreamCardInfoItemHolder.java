package org.schabi.newpipe.info_list.holder;

import android.content.Context;
import android.content.ContextWrapper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.revamp.RevampLetterAvatar;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.image.CoilHelper;

/**
 * Card layout for stream, styled like the YouTube app: rounded thumbnail,
 * channel avatar next to the title and a ⋮ button for the actions menu.
 */
public class StreamCardInfoItemHolder extends StreamInfoItemHolder {
    private final ImageView itemUploaderAvatarView;
    private final ImageView itemMoreButton;
    @Nullable
    private final View itemDetailsDot;

    public StreamCardInfoItemHolder(final InfoItemBuilder infoItemBuilder, final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_stream_card_item, parent);
        itemUploaderAvatarView = itemView.findViewById(R.id.itemUploaderAvatarView);
        itemMoreButton = itemView.findViewById(R.id.itemMoreButton);
        itemDetailsDot = itemView.findViewById(R.id.itemDetailsDot);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);
        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;

        if (itemDetailsDot != null) {
            itemDetailsDot.setVisibility(!TextUtils.isEmpty(itemUploaderView.getText())
                    && !TextUtils.isEmpty(itemAdditionalDetails.getText())
                    ? View.VISIBLE : View.GONE);
        }

        if (itemUploaderAvatarView != null) {
            final boolean hasAvatar =
                    item.getUploaderAvatars() != null && !item.getUploaderAvatars().isEmpty();
            if (hasAvatar || !TextUtils.isEmpty(item.getUploaderName())) {
                itemUploaderAvatarView.setVisibility(View.VISIBLE);
                if (hasAvatar) {
                    CoilHelper.INSTANCE.loadAvatar(itemUploaderAvatarView,
                            item.getUploaderAvatars());
                } else {
                    // no picture (feed, history…): a coloured initial, like YouTube
                    CoilHelper.INSTANCE.cancel(itemUploaderAvatarView);
                    itemUploaderAvatarView.setImageDrawable(
                            new RevampLetterAvatar(item.getUploaderName()));
                }
                final String url = item.getUploaderUrl();
                if (url != null && !url.isEmpty()) {
                    itemUploaderAvatarView.setOnClickListener(v -> openChannel(v, item, url));
                } else {
                    itemUploaderAvatarView.setOnClickListener(null);
                }
            } else {
                itemUploaderAvatarView.setVisibility(View.GONE);
            }
        }

        if (itemMoreButton != null) {
            itemMoreButton.setVisibility(View.VISIBLE);
            itemMoreButton.setOnClickListener(v -> {
                if (itemBuilder.getOnStreamSelectedListener() != null) {
                    itemBuilder.getOnStreamSelectedListener().held(item);
                }
            });
        }
    }

    /* Opens the channel inside the app (the player minimizes itself). */
    private static void openChannel(final View v, final StreamInfoItem item, final String url) {
        final String name = item.getUploaderName() == null ? "" : item.getUploaderName();
        Context ctx = v.getContext();
        while (ctx instanceof ContextWrapper && !(ctx instanceof FragmentActivity)) {
            ctx = ((ContextWrapper) ctx).getBaseContext();
        }
        if (ctx instanceof FragmentActivity) {
            NavigationHelper.openChannelFragment(
                    ((FragmentActivity) ctx).getSupportFragmentManager(),
                    item.getServiceId(), url, name);
        } else {
            NavigationHelper.openChannelFragmentUsingIntent(v.getContext(),
                    item.getServiceId(), url, name);
        }
    }
}
