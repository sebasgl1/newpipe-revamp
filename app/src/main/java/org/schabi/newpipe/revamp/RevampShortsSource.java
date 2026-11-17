package org.schabi.newpipe.revamp;

import android.content.Context;

import androidx.annotation.NonNull;

import org.schabi.newpipe.database.subscription.SubscriptionEntity;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.subscription.SubscriptionManager;
import org.schabi.newpipe.util.ExtractorHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Single;

/**
 * NewPipe Revamp: where the Shorts tab gets real Shorts from. YouTube's search does not list
 * Shorts as such, but every channel has a "Shorts" tab. So the feed is made of the Shorts tabs
 * of the channels you follow (or, without subscriptions, of channels that post Shorts),
 * a few channels at a time, shuffled like the YouTube Shorts feed.
 */
public final class RevampShortsSource {
    private static final int CHANNELS_PER_BATCH = 5;
    private static final int SHORTS_PER_CHANNEL = 6;
    private static final int MIN_CHANNELS = 12;

    private static final RevampShortsSource INSTANCE = new RevampShortsSource();

    private final List<String> channels = new ArrayList<>();
    private int cursor;
    private boolean prepared;

    private RevampShortsSource() { }

    public static RevampShortsSource get() {
        return INSTANCE;
    }

    /** Starts over (pull to refresh / first load). */
    public synchronized void reset() {
        channels.clear();
        cursor = 0;
        prepared = false;
    }

    public synchronized boolean hasMore() {
        return !prepared || cursor < channels.size();
    }

    /** Next handful of Shorts (runs the network calls; subscribe on a background thread). */
    @NonNull
    public Single<List<StreamInfoItem>> nextBatch(@NonNull final Context context) {
        final Context app = context.getApplicationContext();
        return Single.fromCallable(() -> {
            final List<StreamInfoItem> out = new ArrayList<>();
            // keep going until there is something to show (some channels have no Shorts)
            for (int round = 0; round < 4 && out.size() < 10; round++) {
                final List<String> batch;
                synchronized (this) {
                    if (!prepared) {
                        prepareChannels(app);
                    }
                    final int end = Math.min(channels.size(), cursor + CHANNELS_PER_BATCH);
                    batch = new ArrayList<>(channels.subList(cursor, end));
                    cursor = end;
                }
                if (batch.isEmpty()) {
                    break;
                }
                for (final String url : batch) {
                    out.addAll(shortsOf(url));
                }
            }
            Collections.shuffle(out);
            return out;
        });
    }

    private void prepareChannels(final Context context) {
        final int yt = ServiceList.YouTube.getServiceId();
        final Set<String> urls = new LinkedHashSet<>();
        try {
            for (final SubscriptionEntity s : new SubscriptionManager(context)
                    .subscriptionTable().getAll().blockingFirst()) {
                if (s.getServiceId() == yt && s.getUrl() != null) {
                    urls.add(s.getUrl());
                }
            }
        } catch (final Exception ignored) {
            // no subscriptions database yet
        }
        final List<String> mine = new ArrayList<>(urls);
        Collections.shuffle(mine);
        channels.addAll(mine);

        if (channels.size() < MIN_CHANNELS) {
            // not enough subscriptions: add channels that post Shorts
            try {
                final SearchInfo search = ExtractorHelper.searchFor(yt, "#shorts",
                        Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
                        .blockingGet();
                final List<String> found = new ArrayList<>();
                for (final InfoItem i : search.getRelatedItems()) {
                    if (i instanceof StreamInfoItem) {
                        final String u = ((StreamInfoItem) i).getUploaderUrl();
                        if (u != null && !urls.contains(u) && !found.contains(u)) {
                            found.add(u);
                        }
                    }
                }
                Collections.shuffle(found);
                channels.addAll(found);
            } catch (final Exception ignored) {
                // offline: whatever we have
            }
        }
        prepared = true;
    }

    private static List<StreamInfoItem> shortsOf(final String channelUrl) {
        final List<StreamInfoItem> out = new ArrayList<>();
        try {
            final int yt = ServiceList.YouTube.getServiceId();
            final ChannelInfo channel =
                    ExtractorHelper.getChannelInfo(yt, channelUrl, false).blockingGet();
            for (final ListLinkHandler tab : channel.getTabs()) {
                if (!tab.getContentFilters().contains(ChannelTabs.SHORTS)) {
                    continue;
                }
                final ChannelTabInfo info =
                        ExtractorHelper.getChannelTab(yt, tab, false).blockingGet();
                for (final InfoItem i : info.getRelatedItems()) {
                    if (i instanceof StreamInfoItem && out.size() < SHORTS_PER_CHANNEL
                            && !RevampPaidFilter.isPaid(i)) {
                        final StreamInfoItem s = (StreamInfoItem) i;
                        if (s.getUploaderName() == null || s.getUploaderName().isEmpty()) {
                            s.setUploaderName(channel.getName());
                        }
                        if (s.getUploaderUrl() == null || s.getUploaderUrl().isEmpty()) {
                            s.setUploaderUrl(channel.getUrl());
                        }
                        s.setShortFormContent(true);
                        out.add(s);
                    }
                }
                break;
            }
        } catch (final Exception ignored) {
            // channel unavailable: skip it
        }
        return out;
    }
}
