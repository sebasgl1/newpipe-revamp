package org.schabi.newpipe.revamp;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.fragments.list.BaseListInfoFragment;
import org.schabi.newpipe.info_list.ItemViewMode;
import org.schabi.newpipe.util.ExtractorHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.reactivex.rxjava3.core.Single;

/**
 * NewPipe Revamp: "Shorts" tab. A grid of vertical cards with YouTube Shorts; tapping one
 * plays it with all the loaded Shorts queued after it, so "next" (or autoplay) goes on to the
 * following Short.
 */
public class RevampShortsFragment extends BaseListInfoFragment<InfoItem, SearchInfo> {
    static final String QUERY = "#shorts";
    static final List<String> FILTER =
            Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS);
    /** Shorts are at most 3 minutes long. */
    private static final long MAX_SHORT_SECONDS = 180;

    public RevampShortsFragment() {
        super(UserAction.SEARCHED);
        setInitialData(ServiceList.YouTube.getServiceId(),
                "https://www.youtube.com/results?search_query=%23shorts", "Shorts");
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_kiosk, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);
        infoListAdapter.setRevampShortsMode(true);
        infoListAdapter.notifyDataSetChanged();
    }

    @Override
    protected ItemViewMode getItemViewMode() {
        return ItemViewMode.GRID;
    }

    @Override
    protected RecyclerView.LayoutManager getGridLayoutManager() {
        final int span = Math.max(2,
                getResources().getDisplayMetrics().widthPixels
                        / (int) (180 * getResources().getDisplayMetrics().density));
        final GridLayoutManager lm = new GridLayoutManager(activity, span);
        lm.setSpanSizeLookup(infoListAdapter.getSpanSizeLookup(span));
        return lm;
    }

    private static boolean isShort(final InfoItem item) {
        if (!(item instanceof StreamInfoItem)) {
            return false;
        }
        final StreamInfoItem s = (StreamInfoItem) item;
        return s.isShortFormContent()
                || s.getDuration() > 0 && s.getDuration() <= MAX_SHORT_SECONDS;
    }

    static List<InfoItem> onlyShorts(final List<InfoItem> items) {
        final List<InfoItem> out = new ArrayList<>();
        for (final InfoItem i : items) {
            if (isShort(i)) {
                out.add(i);
            }
        }
        return out;
    }

    @Override
    protected Single<SearchInfo> loadResult(final boolean forceLoad) {
        return ExtractorHelper.searchFor(serviceId, QUERY, FILTER, "")
                .map(info -> {
                    info.setRelatedItems(onlyShorts(info.getRelatedItems()));
                    return info;
                });
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<InfoItem>> loadMoreItemsLogic() {
        return ExtractorHelper.getMoreSearchItems(serviceId, QUERY, FILTER, "", currentNextPage)
                .map(page -> new ListExtractor.InfoItemsPage<>(onlyShorts(page.getItems()),
                        page.getNextPage(), page.getErrors()));
    }

    @Override
    protected void onStreamSelected(final StreamInfoItem selectedItem) {
        // Revamp: open the full-screen Shorts player (swipe up for the next one)
        final List<StreamInfoItem> shorts = new ArrayList<>();
        int index = 0;
        for (final InfoItem i : infoListAdapter.getItemsList()) {
            if (i instanceof StreamInfoItem) {
                if (i == selectedItem) {
                    index = shorts.size();
                }
                shorts.add((StreamInfoItem) i);
            }
        }
        if (shorts.isEmpty()) {
            super.onStreamSelected(selectedItem);
            return;
        }
        RevampShortsActivity.pendingItems = shorts;
        RevampShortsActivity.pendingIndex = index;
        RevampShortsActivity.pendingNextPage = currentNextPage;
        startActivity(new Intent(requireContext(), RevampShortsActivity.class));
    }
}
