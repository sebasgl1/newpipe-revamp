package org.schabi.newpipe.revamp;

import android.content.Context;

import androidx.annotation.NonNull;

import org.schabi.newpipe.NewPipeDatabase;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.database.stream.StreamStatisticsEntry;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ListExtractor;
import org.schabi.newpipe.extractor.Page;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.kiosk.KioskList;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.util.ExtractorHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: local "Para ti" recommendations, with no Google account.
 * <p>
 * Interests come from what is already stored on the phone: the latest searches and the
 * latest videos watched. Each batch mixes search results for a few of those topics with
 * videos related to something recently watched, leaves out what was already watched or
 * shown (or marked "No me interesa"), and shuffles the result. The topics of a batch are
 * downloaded at the same time. Nothing leaves the device except the normal searches.
 * </p>
 */
public final class RevampForYou {
    /** Marker used as "next page" while this feed has more to give. */
    public static final String PAGE = "revamp-for-you-next";

    private static final int MAX_SEARCH_TERMS = 15;
    private static final int MAX_WATCHED_SEEDS = 8;
    private static final int TASKS_PER_BATCH = 4;
    private static final int MIN_BATCH_ITEMS = 8;
    private static final int MAX_ROUNDS = 4;

    private static final RevampForYou INSTANCE = new RevampForYou();

    /** One source of videos: a searched topic, or a watched video (for its related ones). */
    private static final class Task {
        final String search;
        final String watchedUrl;
        /** How many videos to take: recent interests weigh more. */
        final int take;
        Page nextPage;

        Task(final String search, final String watchedUrl, final int take) {
            this.search = search;
            this.watchedUrl = watchedUrl;
            this.take = take;
        }
    }

    private final LinkedList<Task> tasks = new LinkedList<>();
    /** Videos (keys from {@link RevampNotInterested#videoKey}) not to recommend again. */
    private final Set<String> skip = Collections.synchronizedSet(new HashSet<>());
    private volatile boolean prepared;
    private int serviceId;

    private RevampForYou() { }

    public static RevampForYou get() {
        return INSTANCE;
    }

    /** Starts a fresh feed (first load or refresh). */
    public synchronized void reset() {
        tasks.clear();
        skip.clear();
        prepared = false;
    }

    public synchronized boolean hasMore() {
        return prepared && !tasks.isEmpty();
    }

    /**
     * Forgets a video right away (after "No me interesa"), so the next batch does not bring it.
     * Called by the UI: it must not wait for a batch being downloaded.
     *
     * @param url the video's url
     */
    public void skip(@NonNull final String url) {
        skip.add(RevampNotInterested.videoKey(url));
    }

    /* Next handful of recommendations. Does network and database work: call off the UI. */
    @NonNull
    public synchronized List<StreamInfoItem> nextBatch(@NonNull final Context context,
                                                       final int service) {
        if (!prepared || service != serviceId) {
            prepare(context.getApplicationContext(), service);
        }
        final RevampNotInterested.Filter hidden = RevampNotInterested.filter(context);
        final List<StreamInfoItem> out = new ArrayList<>();
        for (int round = 0; round < MAX_ROUNDS && out.size() < MIN_BATCH_ITEMS; round++) {
            final List<Task> batch = new ArrayList<>();
            for (int i = 0; i < TASKS_PER_BATCH && !tasks.isEmpty(); i++) {
                batch.add(tasks.poll());
            }
            if (batch.isEmpty()) {
                break;
            }
            // download the topics at the same time, then pick from them in order
            final List<List<InfoItem>> found = Observable.fromIterable(batch)
                    .concatMapEager(task -> Observable.fromCallable(() -> fetch(task))
                            .subscribeOn(Schedulers.io()))
                    .toList()
                    .blockingGet();
            for (int i = 0; i < batch.size(); i++) {
                final Task task = batch.get(i);
                out.addAll(pick(task, found.get(i), hidden));
                if (task.nextPage != null) {
                    tasks.add(task); // come back later for the following results
                }
            }
        }
        Collections.shuffle(out);
        return out;
    }

    /**
     * For someone without history yet: a mix of the service's topic lists (music, games,
     * podcasts…) instead of a single one. YouTube's default list is now only live streams.
     *
     * @param service the streaming service
     * @return up to 40 videos, or nothing if every list failed (offline)
     */
    @NonNull
    public List<StreamInfoItem> starterMix(final int service) {
        final List<String> ids = new ArrayList<>();
        final KioskList kiosks;
        try {
            kiosks = NewPipe.getService(service).getKioskList();
            ids.addAll(kiosks.getAvailableKiosks());
        } catch (final Exception e) {
            return Collections.emptyList();
        }
        ids.remove("Live"); // YouTube: only live streams, not a good first impression
        final List<List<StreamInfoItem>> lists = Observable.fromIterable(ids)
                .concatMapEager(id -> Observable.fromCallable(() -> {
                    final String url = kiosks.getListLinkHandlerFactoryByType(id)
                            .fromId(id).getUrl();
                    final List<StreamInfoItem> videos = new ArrayList<>();
                    for (final InfoItem i : ExtractorHelper.getKioskInfo(service, url, false)
                            .blockingGet().getRelatedItems()) {
                        if (i instanceof StreamInfoItem
                                && !((StreamInfoItem) i).isShortFormContent()
                                && !RevampPaidFilter.isPaid(i)) {
                            videos.add((StreamInfoItem) i);
                        }
                    }
                    Collections.shuffle(videos);
                    return videos;
                }).onErrorReturnItem(Collections.emptyList()).subscribeOn(Schedulers.io()))
                .toList()
                .blockingGet();
        // one from each list in turn
        final List<StreamInfoItem> out = new ArrayList<>();
        final Set<String> urls = new HashSet<>();
        for (int i = 0; out.size() < 40; i++) {
            boolean any = false;
            for (final List<StreamInfoItem> list : lists) {
                if (i < list.size()) {
                    any = true;
                    if (urls.add(list.get(i).getUrl())) {
                        out.add(list.get(i));
                    }
                }
            }
            if (!any) {
                break;
            }
        }
        return out;
    }

    private void prepare(final Context context, final int service) {
        tasks.clear();
        skip.clear();
        serviceId = service;

        final List<Task> searches = new ArrayList<>();
        try {
            final List<String> terms = NewPipeDatabase.getInstance(context).searchHistoryDAO()
                    .getUniqueEntries(MAX_SEARCH_TERMS).blockingFirst();
            for (int i = 0; i < terms.size(); i++) {
                final String term = terms.get(i).trim();
                if (term.length() >= 2 && !term.startsWith("http")) {
                    searches.add(new Task(term, null, i < 3 ? 8 : i < 7 ? 6 : 4));
                }
            }
        } catch (final Exception ignored) {
            // no search history
        }

        final List<Task> related = new ArrayList<>();
        try {
            final List<StreamStatisticsEntry> watched = new ArrayList<>(
                    new HistoryRecordManager(context).getStreamStatistics().blockingFirst());
            Collections.sort(watched,
                    (a, b) -> b.getLatestAccessDate().compareTo(a.getLatestAccessDate()));
            for (final StreamStatisticsEntry e : watched) {
                final String url = e.getStreamEntity().getUrl();
                skip.add(RevampNotInterested.videoKey(url)); // watched: do not recommend
                // Shorts are left out as seeds: their related videos are mostly more Shorts,
                // and a few minutes of Shorts would push every normal video out
                if (e.getStreamEntity().getServiceId() == service
                        && related.size() < MAX_WATCHED_SEEDS
                        && !RevampShortsHistory.isShort(context, url)) {
                    related.add(new Task(null, url, related.size() < 3 ? 6 : 4));
                }
            }
        } catch (final Exception ignored) {
            // no watch history
        }

        // interleave: two searched topics, then one "because you watched", keeping the most
        // recent interests first but with some variety between refreshes
        shuffleKeepingRecentFirst(searches);
        shuffleKeepingRecentFirst(related);
        int s = 0;
        int r = 0;
        while (s < searches.size() || r < related.size()) {
            for (int i = 0; i < 2 && s < searches.size(); i++) {
                tasks.add(searches.get(s++));
            }
            if (r < related.size()) {
                tasks.add(related.get(r++));
            }
        }
        prepared = true;
    }

    /* Shuffles inside small windows so recent interests stay near the front. */
    private static void shuffleKeepingRecentFirst(final List<Task> list) {
        for (int from = 0; from < list.size(); from += 4) {
            Collections.shuffle(list.subList(from, Math.min(list.size(), from + 4)));
        }
    }

    /* Downloads the videos of a topic (network only: runs in parallel with other topics). */
    private List<InfoItem> fetch(final Task task) {
        final List<InfoItem> found = new ArrayList<>();
        try {
            if (task.search != null) {
                final List<String> filter = serviceId == ServiceList.YouTube.getServiceId()
                        ? Collections.singletonList(YoutubeSearchQueryHandlerFactory.VIDEOS)
                        : Collections.<String>emptyList();
                if (task.nextPage == null) {
                    final SearchInfo info = ExtractorHelper
                            .searchFor(serviceId, task.search, filter, "").blockingGet();
                    found.addAll(info.getRelatedItems());
                    task.nextPage = info.getNextPage();
                } else {
                    final ListExtractor.InfoItemsPage<InfoItem> page = ExtractorHelper
                            .getMoreSearchItems(serviceId, task.search, filter, "",
                                    task.nextPage).blockingGet();
                    found.addAll(page.getItems());
                    task.nextPage = page.hasNextPage() ? page.getNextPage() : null;
                }
            } else {
                found.addAll(ExtractorHelper.getStreamInfo(serviceId, task.watchedUrl, false)
                        .blockingGet().getRelatedItems());
            }
        } catch (final Exception e) {
            task.nextPage = null; // topic unavailable (or offline): drop it
        }
        return found;
    }

    /* A random handful of new videos from what a topic brought. */
    private List<StreamInfoItem> pick(final Task task, final List<InfoItem> found,
                                      final RevampNotInterested.Filter hidden) {
        final List<StreamInfoItem> fresh = new ArrayList<>();
        for (final InfoItem i : found) {
            if (i instanceof StreamInfoItem && !((StreamInfoItem) i).isShortFormContent()
                    && !RevampPaidFilter.isPaid(i)
                    && !skip.contains(RevampNotInterested.videoKey(i.getUrl()))
                    && !hidden.isHidden((StreamInfoItem) i)) {
                fresh.add((StreamInfoItem) i);
            }
        }
        // a random handful, so the same topic does not always bring the same videos
        Collections.shuffle(fresh);
        final List<StreamInfoItem> out =
                new ArrayList<>(fresh.subList(0, Math.min(task.take, fresh.size())));
        for (final StreamInfoItem i : out) {
            skip.add(RevampNotInterested.videoKey(i.getUrl()));
        }
        return out;
    }
}
