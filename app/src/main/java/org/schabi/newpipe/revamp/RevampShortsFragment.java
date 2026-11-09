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
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.Page;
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
    private static final String NEXT_PAGE = "revamp-shorts-next";
    static final List<String> FILTER =
            Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS);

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

    @Override
    protected Single<SearchInfo> loadResult(final boolean forceLoad) {
        final android.content.Context ctx = requireContext().getApplicationContext();
        final RevampShortsSource source = RevampShortsSource.get();
        return Single.defer(() -> {
            source.reset();
            return source.nextBatch(ctx);
        }).map(list -> {
            final SearchInfo info = new SearchInfo(serviceId,
                    NewPipe.getService(serviceId).getSearchQHFactory()
                            .fromQuery(QUERY, FILTER, ""), QUERY);
            info.setRelatedItems(new ArrayList<InfoItem>(list));
            if (source.hasMore()) {
                info.setNextPage(new Page(NEXT_PAGE));
            }
            return info;
        });
    }

    @Override
    protected Single<ListExtractor.InfoItemsPage<InfoItem>> loadMoreItemsLogic() {
        final RevampShortsSource source = RevampShortsSource.get();
        return source.nextBatch(requireContext())
                .map(list -> new ListExtractor.InfoItemsPage<>(new ArrayList<InfoItem>(list),
                        source.hasMore() ? new Page(NEXT_PAGE) : null,
                        Collections.<Throwable>emptyList()));
    }

    @Override
    protected void onStreamSelected(final StreamInfoItem selectedItem) {
        // every item here is a real Short: open the full-screen Shorts player
        RevampShortsActivity.open(requireContext(), infoListAdapter.getItemsList(),
                selectedItem);
    }
}
