package org.schabi.newpipe.revamp;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.database.subscription.SubscriptionEntity;
import org.schabi.newpipe.extractor.Image;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.channel.ChannelInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo;
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs;
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeChannelLinkHandlerFactory;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeChannelTabLinkHandlerFactory;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeStreamLinkHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.local.subscription.SubscriptionManager;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.image.ImageStrategy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: where the Shorts tab gets real Shorts from. YouTube's search does not list
 * Shorts as such, but every channel has a "Shorts" tab. So the feed is made of the Shorts tabs
 * of the channels you follow, a few channels at a time and in parallel, leaving out the Shorts
 * already watched and the ones marked "No me interesa", shuffled like the YouTube Shorts feed.
 * When those channels run out, more come from channels that post Shorts about the topics you
 * search for, so the feed keeps going.
 */
public final class RevampShortsSource {
    private static final int CHANNELS_PER_BATCH = 5;
    private static final int SHORTS_PER_CHANNEL = 6;
    private static final int MIN_CHANNELS = 12;
    private static final int MIN_BATCH_SHORTS = 10;
    private static final int MAX_ROUNDS = 4;
    /** How many times per feed new channels are looked for once the known ones run out. */
    private static final int MAX_EXPANSIONS = 15;
    private static final int MAX_TOPICS = 10;
    private static final String HASHTAG = "#shorts";

    private static final RevampShortsSource INSTANCE = new RevampShortsSource();

    /** Name and picture of a channel, known before its Shorts are downloaded. */
    private static final class Channel {
        final String url;
        @Nullable
        final String name;
        @NonNull
        final List<Image> avatars;

        Channel(final String url, @Nullable final String name,
                @Nullable final List<Image> avatars) {
            this.url = url;
            this.name = name;
            this.avatars = avatars == null ? Collections.emptyList() : avatars;
        }
    }

    private final List<Channel> channels = new ArrayList<>();
    private final Set<String> usedChannels = new HashSet<>();
    /** Video ids already watched (history) or already handed out in this feed. */
    private final Set<String> seen = new HashSet<>();
    private final List<String> topics = new ArrayList<>();
    private int topicCursor;
    @Nullable
    private Page hashtagNextPage;
    private int cursor;
    /** Asked by the UI; done by the next batch, which owns the lock while it downloads. */
    private volatile boolean resetAsked;
    /*
     * Read without locking by hasMore(), which the UI calls: the lock may be held for a few
     * seconds while channels are downloaded.
     */
    private volatile boolean prepared;
    private volatile boolean exhausted;
    private volatile int expansions;

    /** The last feed shown, so a Shorts tab created again starts where it was. */
    private volatile List<StreamInfoItem> lastFeed = Collections.emptyList();
    private volatile int lastPos;

    private RevampShortsSource() { }

    public static RevampShortsSource get() {
        return INSTANCE;
    }

    /** Starts over (first load / refresh). Never blocks. */
    public void reset() {
        resetAsked = true;
        lastFeed = Collections.emptyList();
        lastPos = 0;
    }

    /* Called with the lock held. */
    private void resetNow() {
        resetAsked = false;
        channels.clear();
        usedChannels.clear();
        seen.clear();
        topics.clear();
        topicCursor = 0;
        hashtagNextPage = null;
        cursor = 0;
        prepared = false;
        exhausted = false;
        expansions = 0;
    }

    /**
     * Whether more Shorts can come. Never blocks.
     *
     * @return false once no more channels can be found
     */
    public boolean hasMore() {
        return resetAsked || !prepared || !exhausted || expansions < MAX_EXPANSIONS;
    }

    /**
     * Remembers what the Shorts tab shows. Never blocks.
     *
     * @param feed     the Shorts in the tab
     * @param position the one on screen
     */
    public void remember(@NonNull final List<StreamInfoItem> feed,
                                      final int position) {
        lastFeed = new ArrayList<>(feed);
        lastPos = position;
    }

    @NonNull
    public List<StreamInfoItem> lastFeed() {
        return new ArrayList<>(lastFeed);
    }

    public int lastPosition() {
        return lastPos;
    }

    /* Next handful of Shorts (runs the network calls; subscribe on a background thread). */
    @NonNull
    public Single<List<StreamInfoItem>> nextBatch(@NonNull final Context context) {
        final Context app = context.getApplicationContext();
        return Single.fromCallable(() -> {
            final RevampNotInterested.Filter hidden = RevampNotInterested.filter(app);
            final List<StreamInfoItem> out = new ArrayList<>();
            // keep going until there is something to show (some channels have no Shorts)
            for (int round = 0; round < MAX_ROUNDS && out.size() < MIN_BATCH_SHORTS; round++) {
                final List<Channel> batch;
                synchronized (this) {
                    if (resetAsked) {
                        resetNow();
                    }
                    if (!prepared) {
                        prepareChannels(app);
                    }
                    if (cursor >= channels.size() && !findMoreChannels()) {
                        break;
                    }
                    final int end = Math.min(channels.size(), cursor + CHANNELS_PER_BATCH);
                    batch = new ArrayList<>(channels.subList(cursor, end));
                    cursor = end;
                    exhausted = cursor >= channels.size();
                }
                if (batch.isEmpty()) {
                    continue;
                }
                // all the channels of the batch at the same time
                final List<List<StreamInfoItem>> found = Observable.fromIterable(batch)
                        .concatMapEager(channel -> Observable.fromCallable(() -> shortsOf(channel))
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
                            if (hidden.isHidden(s)) {
                                continue;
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

    private boolean addChannel(@Nullable final String url, @Nullable final String name,
                               @Nullable final List<Image> avatars) {
        if (url == null || url.isEmpty() || !usedChannels.add(url)) {
            return false;
        }
        channels.add(new Channel(url, name, avatars));
        return true;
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

        // topics the user searched for, to find more channels later
        try {
            for (final String term : NewPipeDatabase.getInstance(context).searchHistoryDAO()
                    .getUniqueEntries(MAX_TOPICS).blockingFirst()) {
                final String t = term.trim();
                if (t.length() >= 2 && !t.startsWith("http")) {
                    topics.add(t);
                }
            }
        } catch (final Exception ignored) {
            // no search history
        }

        final List<SubscriptionEntity> mine = new ArrayList<>();
        try {
            for (final SubscriptionEntity s : new SubscriptionManager(context)
                    .subscriptionTable().getAll().blockingFirst()) {
                if (s.getServiceId() == yt && s.getUrl() != null) {
                    mine.add(s);
                }
            }
        } catch (final Exception ignored) {
            // no subscriptions database yet
        }
        Collections.shuffle(mine);
        for (final SubscriptionEntity s : mine) {
            addChannel(s.getUrl(), s.getName(), ImageStrategy.dbUrlToImageList(s.getAvatarUrl()));
        }

        if (channels.size() < MIN_CHANNELS) {
            // not enough subscriptions: add channels that post Shorts
            try {
                final SearchInfo search = ExtractorHelper.searchFor(yt, HASHTAG,
                        Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
                        .blockingGet();
                hashtagNextPage = search.getNextPage();
                addUploaders(search.getRelatedItems());
            } catch (final Exception ignored) {
                // offline: whatever we have
            }
        }
        prepared = true;
        exhausted = channels.isEmpty();
    }

    /* Adds the uploaders of some search results, in random order. */
    private int addUploaders(final List<InfoItem> results) {
        final List<StreamInfoItem> videos = new ArrayList<>();
        for (final InfoItem i : results) {
            if (i instanceof StreamInfoItem) {
                videos.add((StreamInfoItem) i);
            }
        }
        Collections.shuffle(videos);
        int added = 0;
        for (final StreamInfoItem v : videos) {
            if (addChannel(v.getUploaderUrl(), v.getUploaderName(), v.getUploaderAvatars())) {
                added++;
            }
        }
        return added;
    }

    /*
     * The known channels ran out: look for others, from the searched topics first and then
     * from more "#shorts" results. Called with the lock held.
     *
     * @return whether new channels were added
     */
    private boolean findMoreChannels() {
        final int yt = ServiceList.YouTube.getServiceId();
        final List<String> videosOnly =
                Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS);
        while (expansions < MAX_EXPANSIONS) {
            expansions++;
            try {
                final int added;
                if (topicCursor < topics.size()) {
                    final String query = topics.get(topicCursor++) + " " + HASHTAG;
                    added = addUploaders(ExtractorHelper.searchFor(yt, query, videosOnly, "")
                            .blockingGet().getRelatedItems());
                } else if (hashtagNextPage != null) {
                    final ListExtractor.InfoItemsPage<InfoItem> page = ExtractorHelper
                            .getMoreSearchItems(yt, HASHTAG, videosOnly, "", hashtagNextPage)
                            .blockingGet();
                    hashtagNextPage = page.hasNextPage() ? page.getNextPage() : null;
                    added = addUploaders(page.getItems());
                } else if (expansions == 1 || channels.isEmpty()) {
                    final SearchInfo search = ExtractorHelper.searchFor(yt, HASHTAG,
                            videosOnly, "").blockingGet();
                    hashtagNextPage = search.getNextPage();
                    added = addUploaders(search.getRelatedItems());
                } else {
                    expansions = MAX_EXPANSIONS; // nothing left to look in
                    return false;
                }
                if (added > 0) {
                    exhausted = false;
                    return true;
                }
            } catch (final Exception ignored) {
                // this search failed: try the next one
            }
        }
        return false;
    }

    private static List<StreamInfoItem> shortsOf(final Channel channel) {
        final int yt = ServiceList.YouTube.getServiceId();
        try {
            // straight to the channel's Shorts tab: one request less than opening the channel
            final String id = YoutubeChannelLinkHandlerFactory.getInstance().getId(channel.url);
            final ListLinkHandler tab = YoutubeChannelTabLinkHandlerFactory.getInstance()
                    .fromQuery(id, Collections.singletonList(ChannelTabs.SHORTS), "");
            final ChannelTabInfo info = ExtractorHelper.getChannelTab(yt, tab, false)
                    .blockingGet();
            return collect(info.getRelatedItems(), channel.url, channel.name, channel.avatars);
        } catch (final Exception ignored) {
            // some channel addresses cannot be turned into a tab address: open the channel
        }
        try {
            final ChannelInfo info =
                    ExtractorHelper.getChannelInfo(yt, channel.url, false).blockingGet();
            for (final ListLinkHandler tab : info.getTabs()) {
                if (tab.getContentFilters().contains(ChannelTabs.SHORTS)) {
                    return collect(ExtractorHelper.getChannelTab(yt, tab, false).blockingGet()
                            .getRelatedItems(), info.getUrl(), info.getName(), info.getAvatars());
                }
            }
        } catch (final Exception ignored) {
            // channel unavailable: skip it
        }
        return Collections.emptyList();
    }

    private static List<StreamInfoItem> collect(final List<InfoItem> items, final String url,
                                                @Nullable final String name,
                                                @NonNull final List<Image> avatars) {
        final List<StreamInfoItem> out = new ArrayList<>();
        for (final InfoItem i : items) {
            // a few more than needed, as some may have been watched already
            if (i instanceof StreamInfoItem && out.size() < SHORTS_PER_CHANNEL * 2
                    && !RevampPaidFilter.isPaid(i)) {
                final StreamInfoItem s = (StreamInfoItem) i;
                if ((s.getUploaderName() == null || s.getUploaderName().isEmpty())
                        && name != null) {
                    s.setUploaderName(name);
                }
                if (s.getUploaderUrl() == null || s.getUploaderUrl().isEmpty()) {
                    s.setUploaderUrl(url);
                }
                if (s.getUploaderAvatars().isEmpty()) {
                    s.setUploaderAvatars(avatars);
                }
                s.setShortFormContent(true);
                out.add(s);
            }
        }
        return out;
    }
}
