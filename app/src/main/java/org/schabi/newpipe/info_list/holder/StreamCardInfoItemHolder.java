package org.schabi.newpipe.info_list.holder;

import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.image.CoilHelper;

/**
 * Card layout for stream, styled like the YouTube app: rounded thumbnail,
 * channel avatar next to the title and a ⋮ button for the actions menu.
 */
public class StreamCardInfoItemHolder extends StreamInfoItemHolder {
    private final ImageView itemUploaderAvatarView;
    private final ImageView itemMoreButton;

    public StreamCardInfoItemHolder(final InfoItemBuilder infoItemBuilder, final ViewGroup parent) {
        super(infoItemBuilder, R.layout.list_stream_card_item, parent);
        itemUploaderAvatarView = itemView.findViewById(R.id.itemUploaderAvatarView);
        itemMoreButton = itemView.findViewById(R.id.itemMoreButton);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);
        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;

        if (itemUploaderAvatarView != null) {
            if (item.getUploaderAvatars() != null && !item.getUploaderAvatars().isEmpty()) {
                itemUploaderAvatarView.setVisibility(View.VISIBLE);
                CoilHelper.INSTANCE.loadAvatar(itemUploaderAvatarView, item.getUploaderAvatars());
                final String url = item.getUploaderUrl();
                if (url != null && !url.isEmpty()) {
                    itemUploaderAvatarView.setOnClickListener(v ->
                            NavigationHelper.openChannelFragmentUsingIntent(v.getContext(),
                                    item.getServiceId(), url,
                                    item.getUploaderName() == null ? "" : item.getUploaderName()));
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
}
