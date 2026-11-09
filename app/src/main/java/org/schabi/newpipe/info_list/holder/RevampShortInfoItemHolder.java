package org.schabi.newpipe.info_list.holder;

import android.view.View;
import android.view.ViewGroup;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.info_list.InfoItemBuilder;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.Localization;

/**
 * NewPipe Revamp: vertical 9:16 card for the Shorts tab (title and views over the picture).
 */
public class RevampShortInfoItemHolder extends StreamMiniInfoItemHolder {

    public RevampShortInfoItemHolder(final InfoItemBuilder infoItemBuilder,
                                     final ViewGroup parent) {
        super(infoItemBuilder, R.layout.revamp_short_item, parent);
    }

    @Override
    public void updateFromItem(final InfoItem infoItem,
                               final HistoryRecordManager historyRecordManager) {
        super.updateFromItem(infoItem, historyRecordManager);
        if (!(infoItem instanceof StreamInfoItem)) {
            return;
        }
        final StreamInfoItem item = (StreamInfoItem) infoItem;
        itemDurationView.setVisibility(View.GONE);
        if (item.getViewCount() >= 0) {
            itemUploaderView.setText(
                    Localization.shortViewCount(itemBuilder.getContext(), item.getViewCount()));
        }
    }
}
