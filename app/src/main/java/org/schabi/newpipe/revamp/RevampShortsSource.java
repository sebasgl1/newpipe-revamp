package org.schabi.newpipe.revamp;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.subscription.SubscriptionEntity;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.local.subscription.SubscriptionManager;
import org.schabi.newpipe.util.ExtractorHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: where the Shorts tab gets real Shorts from. YouTube's search does not list
 * Shorts as such, but every channel has a "Shorts" tab. So the feed is made of the Shorts tabs
 * of the channels you follow (or, without subscriptions, of channels that post Shorts),
 * a few channels at a time and in parallel, leaving out the Shorts already watched and
 * shuffled like the YouTube Shorts feed.
 */
public final class RevampShortsSource {
    private static final int CHANNELS_PER_BATCH = 5;
    private static final int SHORTS_PER_CHANNEL = 6;
    private static final int MIN_CHANNELS = 12;
    private static final int MIN_BATCH_SHORTS = 10;
    private static final int MAX_ROUNDS = 4;

    private static final RevampShortsSource INSTANCE = new RevampShortsSource();

    private final List<String> channels = new ArrayList<>();
    /** Video ids already watched (history) or already handed out in this feed. */
    private final Set<String> seen = new HashSet<>();
    private int cursor;
    /*
     * Read without locking by hasMore(), which the UI calls: the lock may be held for a few
     * seconds while the channel list is downloaded.
     */
    private volatile boolean prepared;
    private volatile boolean exhausted;

    private RevampShortsSource() { }

    public static RevampShortsSource get() {
        return INSTANCE;
    }

    /** Starts over (first load / refresh). */
    public synchronized void reset() {
        channels.clear();
        seen.clear();
        cursor = 0;
        prepared = false;
        exhausted = false;
    }

    /**
     * Whether more Shorts can come. Never blocks.
     *
     * @return false once every channel has been used
     */
    public boolean hasMore() {
        return !prepared || !exhausted;
    }

    /* Next handful of Shorts (runs the network calls; subscribe on a background thread). */
    @NonNull
    public Single<List<StreamInfoItem>> nextBatch(@NonNull final Context context) {
        final Context app = context.getApplicationContext();
        return Single.fromCallable(() -> {
            final List<StreamInfoItem> out = new ArrayList<>();
            // keep going until there is something to show (some channels have no Shorts)
            for (int round = 0; round < MAX_ROUNDS && out.size() < MIN_BATCH_SHORTS; round++) {
                final List<String> batch;
                synchronized (this) {
                    if (!prepared) {
                        prepareChannels(app);
                    }
                    final int end = Math.min(channels.size(), cursor + CHANNELS_PER_BATCH);
                    batch = new ArrayList<>(channels.subList(cursor, end));
                    cursor = end;
                    exhausted = cursor >= channels.size();
                }
                if (batch.isEmpty()) {
                    break;
                }
                // all the channels of the batch at the same time
                final List<List<StreamInfoItem>> found = Observable.fromIterable(batch)
                        .concatMapEager(url -> Observable.fromCallable(() -> shortsOf(url))
                                .subscribeOn(Schedulers.io()))
                        .toList()
                        .blockingGet();
                synchronized (this) {
                    for (final List<StreamInfoItem> list : found) {
                        int taken = 0;
                        for (final StreamInfoItem s : list) {
                            if (taken >= SHORTS_PER_CHANNEL) {
                                break;
                            }
                            final String id = videoId(s.getUrl());
                            if (id == null || seen.add(id)) {
                                out.add(s);
                                taken++;
                            }
                        }
                    }
                }
            }
            Collections.shuffle(out);
            return out;
        });
    }

    /**
     * The YouTube id of a video url (watch?v=, /shorts/, youtu.be…).
     *
     * @param url the url
     * @return the id, or null if it is not a YouTube video url
     */
    @Nullable
    static String videoId(@Nullable final String url) {
        if (url == null) {
            return null;
        }
        try {
            return YoutubeStreamLinkHandlerFactory.getInstance().getId(url);
        } catch (final Exception e) {
            return null;
        }
    }

    private void prepareChannels(final Context context) {
        final int yt = ServiceList.YouTube.getServiceId();

        // Shorts already watched are left out (the Shorts player records them in the history)
        try {
            for (final StreamStatisticsEntry e
                    : new HistoryRecordManager(context).getStreamStatistics().blockingFirst()) {
                final String id = videoId(e.getStreamEntity().getUrl());
                if (id != null) {
                    seen.add(id);
                }
            }
        } catch (final Exception ignored) {
            // no history
        }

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
        exhausted = channels.isEmpty();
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
                    // a few more than needed, as some may have been watched already
                    if (i instanceof StreamInfoItem && out.size() < SHORTS_PER_CHANNEL * 2
                            && !RevampPaidFilter.isPaid(i)) {
                        final StreamInfoItem s = (StreamInfoItem) i;
                        if (s.getUploaderName() == null || s.getUploaderName().isEmpty()) {
                            s.setUploaderName(channel.getName());
                        }
                        if (s.getUploaderUrl() == null || s.getUploaderUrl().isEmpty()) {
                            s.setUploaderUrl(channel.getUrl());
                        }
                        if (s.getUploaderAvatars().isEmpty()) {
                            s.setUploaderAvatars(channel.getAvatars());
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
