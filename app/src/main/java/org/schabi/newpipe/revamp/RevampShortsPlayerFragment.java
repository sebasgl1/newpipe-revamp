package org.schabi.newpipe.revamp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.core.graphics.ColorUtils;
import androidx.core.os.BundleCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.audio.AudioAttributes;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.ui.StyledPlayerView;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;

import org.schabi.newpipe.R;
import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.download.DownloadDialog;
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;
import org.schabi.newpipe.fragments.BackPressable;
import org.schabi.newpipe.fragments.MainFragment;
import org.schabi.newpipe.fragments.list.comments.CommentsFragment;
import org.schabi.newpipe.local.history.HistoryRecordManager;
import org.schabi.newpipe.player.helper.PlayerDataSource;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver;
import org.schabi.newpipe.settings.tabs.Tab;
import org.schabi.newpipe.settings.tabs.TabsManager;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.ListHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.PermissionHelper;
import org.schabi.newpipe.util.external_communication.ShareUtils;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: YouTube-style Shorts player, inside the app so the bottom navigation bar
 * stays on screen. One Short per page, swipe up for the next one, each Short loops.
 * <ul>
 *     <li>As the "Shorts" tab it plays the Shorts feed, with the real navigation bar below.</li>
 *     <li>Opened from another page (a channel, a search…) it plays that list of Shorts and
 *     shows a copy of the navigation bar, which takes you back to the chosen tab.</li>
 * </ul>
 * The next Short is downloaded while the current one plays (two players take turns), and
 * nothing plays unless this page is the one on screen: when you leave it both players are
 * stopped, so they free the video decoder and the network until you come back.
 * Every Short shown goes to the history, which teaches "Para ti" and keeps the feed from
 * repeating Shorts.
 */
public class RevampShortsPlayerFragment extends Fragment implements BackPressable {
    private static final String ARG_STANDALONE = "standalone";
    private static final String ARG_ITEMS = "items";
    private static final String ARG_INDEX = "index";
    /** At most this many Shorts are handed over (they are kept in the saved state). */
    private static final int MAX_ARG_ITEMS = 40;
    private static final String STATE_POS = "pos";

    private final List<StreamInfoItem> items = new ArrayList<>();
    private boolean standalone;
    private int startIndex;
    private boolean loadingMore;
    private boolean loadingFirst;
    /** Shorts in a row that failed: after a few (offline) stop going on to the next one. */
    private int failedInARow;
    private static final int MAX_AUTO_SKIPS = 3;

    private View content;
    private RecyclerView pager;
    private LinearLayoutManager layoutManager;
    private View loadingView;
    private View emptyView;
    private VideoPlaybackResolver resolver;
    private int current = -1;
    @Nullable
    private PageHolder currentHolder;
    private Slot active;
    private Slot spare;
    private boolean userPaused;
    private boolean seeking;
    private int recordedPos = -1;
    /** The Short on screen, kept when the view is destroyed (e.g. a channel was opened). */
    private int resumePos = -1;
    private View commentsPanel;
    private View commentsScrim;
    private final CompositeDisposable pageExtras = new CompositeDisposable();
    private final CompositeDisposable misc = new CompositeDisposable();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (currentHolder != null && active != null && !seeking
                    && active.player.getDuration() > 0) {
                currentHolder.progress.setProgress((int) (1000L
                        * active.player.getCurrentPosition() / active.player.getDuration()));
            }
            handler.postDelayed(this, 200);
        }
    };

    /* The Shorts tab of the main page. */
    @NonNull
    public static RevampShortsPlayerFragment newTab() {
        return new RevampShortsPlayerFragment();
    }

    /*
     * Opens the Shorts player on {@code selected}, with the other Shorts of {@code list}
     * around it. When they run out, more come from the Shorts feed.
     */
    public static void open(@NonNull final FragmentActivity activity,
                            @NonNull final List<? extends InfoItem> list,
                            @NonNull final StreamInfoItem selected) {
        final List<StreamInfoItem> shorts = new ArrayList<>();
        int index = 0;
        for (final InfoItem i : list) {
            if (i instanceof StreamInfoItem && ((StreamInfoItem) i).isShortFormContent()
                    || i == selected) {
                if (i == selected) {
                    index = shorts.size();
                }
                shorts.add((StreamInfoItem) i);
            }
        }
        // keep the list small: it travels in the fragment's saved state
        final int from = Math.max(0, Math.min(index - MAX_ARG_ITEMS / 4,
                shorts.size() - MAX_ARG_ITEMS));
        final int to = Math.min(shorts.size(), from + MAX_ARG_ITEMS);
        final RevampShortsPlayerFragment fragment = new RevampShortsPlayerFragment();
        final Bundle args = new Bundle();
        args.putBoolean(ARG_STANDALONE, true);
        args.putSerializable(ARG_ITEMS, new ArrayList<>(shorts.subList(from, to)));
        args.putInt(ARG_INDEX, index - from);
        fragment.setArguments(args);
        activity.getSupportFragmentManager().beginTransaction()
                .setCustomAnimations(R.animator.custom_fade_in, R.animator.custom_fade_out,
                        R.animator.custom_fade_in, R.animator.custom_fade_out)
                .replace(R.id.fragment_holder, fragment)
                .addToBackStack(null)
                .commit();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Two players that take turns
    //////////////////////////////////////////////////////////////////////////*/

    private final class Slot {
        final ExoPlayer player;
        int pos = -1;
        @Nullable
        StreamInfo info;
        @Nullable
        Disposable loading;
        /** Its Short could not be loaded. */
        boolean failed;

        Slot(final Context context) {
            player = new ExoPlayer.Builder(context)
                    .setLoadControl(new DefaultLoadControl.Builder()
                            // start after 0.5 s of video instead of 2.5 s
                            .setBufferDurationsMs(4000, 20000, 500, 1500)
                            .build())
                    .build();
            player.setRepeatMode(Player.REPEAT_MODE_ONE);
            player.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(final int state) {
                    if (Slot.this == active && currentHolder != null) {
                        currentHolder.spinner.setVisibility(
                                state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                    }
                }

                @Override
                public void onRenderedFirstFrame() {
                    if (Slot.this == active && currentHolder != null) {
                        currentHolder.thumb.setVisibility(View.INVISIBLE);
                    }
                }
            });
        }

        void load(final int position) {
            if (position == pos) {
                return;
            }
            pos = position;
            info = null;
            failed = false;
            if (loading != null) {
                loading.dispose();
            }
            player.stop();
            player.clearMediaItems();
            if (position < 0 || position >= items.size()) {
                return;
            }
            final StreamInfoItem item = items.get(position);
            loading = ExtractorHelper.getStreamInfo(item.getServiceId(), item.getUrl(), false)
                    .subscribeOn(Schedulers.io())
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(result -> {
                        if (position != pos || resolver == null) {
                            return;
                        }
                        final MediaSource source = resolver.resolve(result);
                        if (source == null) {
                            onError();
                            return;
                        }
                        info = result;
                        failedInARow = 0;
                        player.setMediaSource(source);
                        player.setPlayWhenReady(this == active && canPlay());
                        if (isResumed()) {
                            // otherwise onResume prepares it
                            player.prepare();
                        }
                        if (this == active) {
                            bindExtras(result);
                        }
                    }, e -> {
                        if (position == pos) {
                            onError();
                        }
                    });
        }

        private void onError() {
            failed = true;
            if (this == active && currentHolder != null && getContext() != null) {
                currentHolder.spinner.setVisibility(View.GONE);
                Toast.makeText(getContext(), R.string.revamp_short_error,
                        Toast.LENGTH_SHORT).show();
                failedInARow++;
                if (failedInARow > MAX_AUTO_SKIPS) {
                    return; // most likely offline: wait for the user
                }
                // private, age-restricted…: go on to the next one by itself
                final int failedPos = pos;
                handler.postDelayed(() -> {
                    if (pager != null && current == failedPos && failedPos + 1 < items.size()) {
                        pager.smoothScrollToPosition(failedPos + 1);
                    }
                }, 900);
            }
        }

        void release() {
            if (loading != null) {
                loading.dispose();
            }
            player.release();
        }
    }

    /* Plays only while this page is the one on screen and the user did not pause. */
    private boolean canPlay() {
        return isResumed() && !userPaused;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Lifecycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Bundle args = getArguments();
        standalone = args != null && args.getBoolean(ARG_STANDALONE);
        if (standalone) {
            final ArrayList<?> list = BundleCompat.getSerializable(args, ARG_ITEMS,
                    ArrayList.class);
            if (list != null) {
                for (final Object o : list) {
                    if (o instanceof StreamInfoItem) {
                        items.add((StreamInfoItem) o);
                    }
                }
            }
            startIndex = Math.max(0, Math.min(args.getInt(ARG_INDEX), items.size() - 1));
        } else {
            // the Shorts tab was created again (e.g. after opening a channel): same feed
            final RevampShortsSource source = RevampShortsSource.get();
            items.addAll(source.lastFeed());
            startIndex = source.lastPosition();
            recordedPos = startIndex; // already in the history, do not count it twice
        }
        if (savedInstanceState != null) {
            resumePos = savedInstanceState.getInt(STATE_POS, -1);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_POS, current >= 0 ? current : resumePos);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.revamp_shorts_fragment, container, false);
    }

    @Override
    public void onViewCreated(@NonNull final View view,
                              @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final Context ctx = requireContext();
        content = view.findViewById(R.id.revamp_shorts_content);
        loadingView = view.findViewById(R.id.revamp_shorts_loading);
        emptyView = view.findViewById(R.id.revamp_shorts_empty);
        view.findViewById(R.id.revamp_shorts_retry).setOnClickListener(v -> loadFirst());

        final View back = view.findViewById(R.id.revamp_shorts_back);
        back.setVisibility(standalone ? View.VISIBLE : View.GONE);
        back.setOnClickListener(v -> getParentFragmentManager().popBackStack());
        view.findViewById(R.id.revamp_shorts_search).setOnClickListener(v ->
                NavigationHelper.openSearchFragment(
                        requireActivity().getSupportFragmentManager(),
                        ServiceList.YouTube.getServiceId(), ""));
        if (standalone) {
            buildNavBar(view.findViewById(R.id.revamp_shorts_navbar));
        }
        commentsPanel = view.findViewById(R.id.revamp_shorts_comments_panel);
        commentsScrim = view.findViewById(R.id.revamp_shorts_comments_scrim);
        commentsScrim.setOnClickListener(v -> closeComments());
        view.findViewById(R.id.revamp_shorts_comments_close)
                .setOnClickListener(v -> closeComments());
        final View.OnTouchListener drag = new CommentsDrag();
        view.findViewById(R.id.revamp_shorts_comments_handle).setOnTouchListener(drag);
        view.findViewById(R.id.revamp_shorts_comments_header).setOnTouchListener(drag);

        resolver = new VideoPlaybackResolver(ctx,
                new PlayerDataSource(ctx, new DefaultBandwidthMeter.Builder(ctx).build()),
                new VideoPlaybackResolver.QualityResolver() {
                    @Override
                    public int getDefaultResolutionIndex(final List<VideoStream> sorted) {
                        return ListHelper.getDefaultResolutionIndex(ctx, sorted);
                    }

                    @Override
                    public int getOverrideResolutionIndex(final List<VideoStream> sorted,
                                                          final String quality) {
                        return ListHelper.getResolutionIndex(ctx, sorted, quality);
                    }
                });
        active = new Slot(ctx);
        spare = new Slot(ctx);
        current = -1;
        currentHolder = null;

        pager = view.findViewById(R.id.revamp_shorts_pager);
        layoutManager = new LinearLayoutManager(ctx, LinearLayoutManager.VERTICAL, false);
        pager.setLayoutManager(layoutManager);
        pager.setItemViewCacheSize(3);
        pager.setAdapter(new Adapter());
        final PagerSnapHelper snap = new PagerSnapHelper();
        snap.attachToRecyclerView(pager);
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull final RecyclerView rv, final int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    final View v = snap.findSnapView(layoutManager);
                    if (v != null) {
                        final int pos = layoutManager.getPosition(v);
                        if (pos != RecyclerView.NO_POSITION) {
                            select(pos);
                        }
                    }
                }
            }
        });

        if (items.isEmpty()) {
            // the feed is downloaded when the tab is first opened (see onResume), not while
            // the page is only prepared next to the visible one
            loadingView.setVisibility(View.VISIBLE);
        } else {
            final int start = Math.max(0, Math.min(resumePos >= 0 ? resumePos : startIndex,
                    items.size() - 1));
            layoutManager.scrollToPosition(start);
            pager.post(() -> select(start));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        RevampShortsChrome.enter(getActivity());
        if (items.isEmpty() && !loadingFirst && emptyView.getVisibility() != View.VISIBLE) {
            loadFirst();
        }
        if (standalone) {
            RevampMiniDock.setMainPage(getActivity(), content,
                    (int) (56 * getResources().getDisplayMetrics().density));
        }
        // the players were stopped when the page was left: get them going again
        for (final Slot slot : new Slot[]{active, spare}) {
            if (slot != null && slot.info != null
                    && slot.player.getPlaybackState() == Player.STATE_IDLE) {
                slot.player.prepare();
            }
        }
        if (active != null && currentHolder != null && !userPaused) {
            if (active.info != null) {
                active.player.play();
            }
            keepScreenOn(true);
        }
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
    }

    @Override
    public void onPause() {
        super.onPause();
        handler.removeCallbacks(progressTick);
        // free the decoders and stop downloading while another page is on screen; the
        // media and the position are kept, onResume prepares them again
        if (active != null) {
            active.player.pause();
            active.player.stop();
        }
        if (spare != null) {
            spare.player.stop();
        }
        if (currentHolder != null) {
            currentHolder.thumb.setVisibility(View.VISIBLE);
        }
        keepScreenOn(false);
        RevampShortsChrome.exit(getActivity());
        if (standalone) {
            RevampMiniDock.clearMainPage(getActivity(), content);
        }
    }

    @Override
    public void onDestroyView() {
        loadingFirst = false;
        loadingMore = false; // its request is cancelled below
        handler.removeCallbacksAndMessages(null);
        pageExtras.clear();
        misc.clear();
        if (active != null) {
            active.release();
            active = null;
        }
        if (spare != null) {
            spare.release();
            spare = null;
        }
        resolver = null;
        currentHolder = null;
        pager = null;
        commentsPanel = null;
        commentsScrim = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        pageExtras.dispose();
        misc.dispose();
        super.onDestroy();
    }

    private void keepScreenOn(final boolean on) {
        if (getActivity() == null) {
            return;
        }
        if (on) {
            getActivity().getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getActivity().getWindow()
                    .clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Copy of the navigation bar (Shorts opened from another page)
    //////////////////////////////////////////////////////////////////////////*/

    private void buildNavBar(final LinearLayout bar) {
        final Context ctx = bar.getContext();
        final List<Tab> tabs = TabsManager.getManager(ctx).getTabs();
        if (tabs.size() < 2) {
            return;
        }
        bar.setVisibility(View.VISIBLE);
        bar.removeAllViews();
        final float dp = getResources().getDisplayMetrics().density;
        for (int i = 0; i < tabs.size(); i++) {
            final Tab tab = tabs.get(i);
            final boolean selected = tab.getTabId() == Tab.Type.SHORTS.getTabId();
            final int color = selected ? Color.WHITE
                    : ColorUtils.setAlphaComponent(Color.WHITE, 150);
            final LinearLayout item = new LinearLayout(ctx);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            final TypedValue ripple = new TypedValue();
            ctx.getTheme().resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, ripple, true);
            item.setBackgroundResource(ripple.resourceId);
            item.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            final ImageView icon = new ImageView(ctx);
            icon.setImageResource(RevampTabs.icon(ctx, tab));
            icon.setColorFilter(color);
            item.addView(icon, new LinearLayout.LayoutParams((int) (24 * dp), (int) (24 * dp)));
            final TextView label = new TextView(ctx);
            label.setText(RevampTabs.label(ctx, tab));
            label.setTextColor(color);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            label.setSingleLine(true);
            RevampTabs.fit(label);
            label.setPadding(0, (int) (4 * dp), 0, 0);
            item.addView(label);
            item.setContentDescription(tab.getTabName(ctx));
            final int index = i;
            item.setOnClickListener(v -> {
                MainFragment.revampPendingTab = index;
                NavigationHelper.gotoMainFragment(
                        requireActivity().getSupportFragmentManager());
            });
            bar.addView(item);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Loading
    //////////////////////////////////////////////////////////////////////////*/

    private void loadFirst() {
        loadingFirst = true;
        loadingView.setVisibility(View.VISIBLE);
        emptyView.setVisibility(View.GONE);
        final RevampShortsSource source = RevampShortsSource.get();
        source.reset();
        misc.add(source.nextBatch(requireContext())
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(list -> {
                    loadingFirst = false;
                    if (pager == null) {
                        return;
                    }
                    loadingView.setVisibility(View.GONE);
                    if (list.isEmpty()) {
                        emptyView.setVisibility(View.VISIBLE);
                        return;
                    }
                    items.clear();
                    items.addAll(list);
                    // the players still hold Shorts of the old feed: they are known by their
                    // position, so without this the old video would play as the new one
                    active.load(-1);
                    spare.load(-1);
                    failedInARow = 0;
                    current = -1;
                    recordedPos = -1;
                    resumePos = -1;
                    rememberFeed();
                    if (pager.getAdapter() != null) {
                        pager.getAdapter().notifyDataSetChanged();
                    }
                    layoutManager.scrollToPosition(0);
                    pager.post(() -> select(0));
                }, e -> {
                    loadingFirst = false;
                    if (pager != null) {
                        loadingView.setVisibility(View.GONE);
                        emptyView.setVisibility(View.VISIBLE);
                    }
                }));
    }

    private void loadMore() {
        final RevampShortsSource source = RevampShortsSource.get();
        if (loadingMore || !source.hasMore()) {
            return;
        }
        loadingMore = true;
        misc.add(source.nextBatch(requireContext())
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(list -> {
                    loadingMore = false;
                    final int before = items.size();
                    // the same Short may come as /shorts/… and as watch?v=…: compare ids
                    final Set<String> have = new HashSet<>();
                    for (final StreamInfoItem old : items) {
                        final String id = RevampShortsSource.videoId(old.getUrl());
                        have.add(id != null ? id : old.getUrl());
                    }
                    for (final StreamInfoItem i : list) {
                        final String id = RevampShortsSource.videoId(i.getUrl());
                        if (have.add(id != null ? id : i.getUrl())) {
                            items.add(i);
                        }
                    }
                    if (pager != null && pager.getAdapter() != null && items.size() > before) {
                        pager.getAdapter().notifyItemRangeInserted(before,
                                items.size() - before);
                    }
                    rememberFeed();
                }, e -> loadingMore = false));
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Playback
    //////////////////////////////////////////////////////////////////////////*/

    /* Shows the Short at {@code pos} and starts preparing the one after it. */
    private void select(final int pos) {
        select(pos, 0);
    }

    private void select(final int pos, final int attempt) {
        if (pager == null || active == null || pos == current
                || pos < 0 || pos >= items.size()) {
            return;
        }
        final RecyclerView.ViewHolder vh = pager.findViewHolderForAdapterPosition(pos);
        if (!(vh instanceof PageHolder)) {
            // the page is not laid out yet: try again shortly, but not forever
            if (attempt < 30) {
                pager.postDelayed(() -> select(pos, attempt + 1), 50);
            }
            return;
        }
        final PageHolder old = currentHolder;
        closeComments();
        current = pos;
        resumePos = pos;
        rememberFeed();
        currentHolder = (PageHolder) vh;
        userPaused = false;
        pageExtras.clear();

        // the spare player may already have this Short ready: swap them. Going back,
        // swap too, so the Short we leave stays ready as "next".
        if (spare.pos == pos || active.pos == pos + 1) {
            final Slot t = active;
            active = spare;
            spare = t;
        }
        spare.player.pause();
        spare.player.setAudioAttributes(AudioAttributes.DEFAULT, false);
        // asking for audio focus also pauses a video playing in the mini player
        active.player.setAudioAttributes(AudioAttributes.DEFAULT, true);

        if (old != null) {
            old.video.setPlayer(null);
            old.thumb.setVisibility(View.VISIBLE);
            old.paused.setVisibility(View.GONE);
            old.progress.setProgress(0);
        }
        currentHolder.video.setPlayer(active.player);
        currentHolder.paused.setVisibility(View.GONE);

        if (active.pos == pos && active.info != null) {
            active.player.seekTo(0);
            active.player.setPlayWhenReady(canPlay());
            currentHolder.spinner.setVisibility(
                    active.player.getPlaybackState() == Player.STATE_BUFFERING
                            ? View.VISIBLE : View.GONE);
            bindExtras(active.info);
        } else if (active.pos == pos && !active.failed) {
            currentHolder.spinner.setVisibility(View.VISIBLE); // still loading
        } else {
            currentHolder.spinner.setVisibility(View.VISIBLE);
            if (active.pos == pos) {
                active.pos = -1; // it failed while waiting: try once more (then it is skipped)
            }
            active.load(pos);
        }
        keepScreenOn(canPlay());

        spare.load(pos + 1);
        if (pos + 2 < items.size()) {
            final StreamInfoItem later = items.get(pos + 2);
            // only while this Short is on screen (pageExtras is cleared on the next one)
            pageExtras.add(ExtractorHelper.getStreamInfo(later.getServiceId(), later.getUrl(),
                            false)
                    .subscribeOn(Schedulers.io())
                    .subscribe(i -> { }, e -> { }));
        }
        if (pos >= items.size() - 3) {
            loadMore();
        }
    }

    private void bindExtras(final StreamInfo info) {
        final PageHolder holder = currentHolder;
        if (holder == null || getContext() == null) {
            return;
        }
        final Context ctx = requireContext();
        recordView(info);
        if (info.getLikeCount() >= 0) {
            holder.likeCount.setText(Localization.shortCount(ctx, info.getLikeCount()));
        }
        final Disposable likes = RevampLikes.bind(holder.like, holder.likeIcon, info);
        if (likes != null) {
            pageExtras.add(likes);
        }
        final Disposable subscribe =
                RevampSubscribeButton.bind(holder.subscribe, info, true);
        if (subscribe != null) {
            pageExtras.add(subscribe);
        }
        if (info.getUploaderAvatars() != null && !info.getUploaderAvatars().isEmpty()) {
            CoilHelper.INSTANCE.loadAvatar(holder.avatar, info.getUploaderAvatars());
        }
        if (holder.channel.getText().length() == 0 && info.getUploaderName() != null) {
            holder.channel.setText("@" + info.getUploaderName());
        }
        holder.comments.setOnClickListener(v -> openComments(info));
        holder.more.setOnClickListener(v -> showMoreMenu(v, info));
        holder.share.setOnClickListener(v -> ShareUtils.shareText(ctx,
                info.getName(), info.getUrl(), info.getThumbnails()));
    }

    /* Puts the Short in the history, once each time it is shown. */
    private void recordView(final StreamInfo info) {
        if (recordedPos == current) {
            return;
        }
        recordedPos = current;
        final Context app = requireContext().getApplicationContext();
        RevampShortsHistory.add(app, info.getUrl());
        // a short database write: let it finish even if the user swipes on
        //noinspection ResultOfMethodCallIgnored
        new HistoryRecordManager(app).onViewed(info)
                .onErrorComplete()
                .subscribe(id -> { }, e -> { });
    }

    /* The Shorts tab remembers its feed, so it starts there again if it is created anew. */
    private void rememberFeed() {
        if (!standalone) {
            RevampShortsSource.get().remember(items, Math.max(0, current));
        }
    }

    /**
     * Shows a new Shorts feed (tapping the Shorts tab again).
     */
    public void refresh() {
        if (pager != null && !loadingFirst && !standalone) {
            closeComments();
            loadFirst();
        }
    }

    /* ⋮ menu of a Short. */
    private void showMoreMenu(final View anchor, final StreamInfo info) {
        if (current < 0 || current >= items.size() || getActivity() == null) {
            return;
        }
        final StreamInfoItem item = items.get(current);
        final int shown = current;
        final PopupMenu menu = new PopupMenu(
                new ContextThemeWrapper(requireContext(), R.style.DarkPopupMenu), anchor);
        final Menu m = menu.getMenu();
        m.add(0, 1, 0, R.string.download);
        m.add(0, 2, 1, R.string.revamp_watch_later_save);
        m.add(0, 3, 2, R.string.revamp_play_background);
        m.add(0, 4, 3, R.string.revamp_not_interested);
        m.add(0, 5, 4, R.string.revamp_dont_recommend_channel);
        menu.setOnMenuItemClickListener(menuItem -> {
            final Context ctx = requireContext();
            switch (menuItem.getItemId()) {
                case 1:
                    if (PermissionHelper.checkStoragePermissions(requireActivity(),
                            PermissionHelper.DOWNLOAD_DIALOG_REQUEST_CODE)) {
                        new DownloadDialog(ctx, info).show(
                                requireActivity().getSupportFragmentManager(),
                                "downloadDialog");
                    }
                    break;
                case 2:
                    RevampLocalList.WATCH_LATER.add(ctx, new StreamEntity(info));
                    break;
                case 3:
                    pauseByUser();
                    NavigationHelper.playOnBackgroundPlayer(ctx, new SinglePlayQueue(info),
                            false);
                    break;
                case 4:
                    RevampNotInterested.hideVideo(ctx, item);
                    skipFrom(shown);
                    break;
                case 5:
                    RevampNotInterested.hideChannel(ctx, item);
                    skipFrom(shown);
                    break;
                default:
                    return false;
            }
            return true;
        });
        menu.show();
    }

    /* After "No me interesa": thank the user and move on to the next Short. */
    private void skipFrom(final int position) {
        Toast.makeText(requireContext(), R.string.revamp_not_interested_done,
                Toast.LENGTH_SHORT).show();
        if (pager != null && current == position && position + 1 < items.size()) {
            pager.smoothScrollToPosition(position + 1);
        }
    }

    private void pauseByUser() {
        if (active != null && currentHolder != null) {
            userPaused = true;
            active.player.pause();
            currentHolder.paused.setVisibility(View.VISIBLE);
            keepScreenOn(false);
        }
    }

    /* Opens the uploader's channel. */
    private void openChannel(final StreamInfoItem item) {
        if (item.getUploaderUrl() == null || item.getUploaderUrl().isEmpty()) {
            return;
        }
        NavigationHelper.openChannelFragment(requireActivity().getSupportFragmentManager(),
                item.getServiceId(), item.getUploaderUrl(),
                item.getUploaderName() == null ? "" : item.getUploaderName());
    }

    /* Double tap: like the Short (never unlikes, like YouTube) with a big thumb. */
    private void doubleTapLike(final PageHolder holder) {
        if (holder != currentHolder || current < 0 || current >= items.size()) {
            return;
        }
        RevampLocalList.LIKED.add(requireContext(), new StreamEntity(items.get(current)));
        final View burst = holder.likeBurst;
        burst.animate().cancel();
        burst.setAlpha(0f);
        burst.setScaleX(0.5f);
        burst.setScaleY(0.5f);
        burst.animate().alpha(1f).scaleX(1.1f).scaleY(1.1f).setStartDelay(0).setDuration(160)
                .withEndAction(() -> burst.animate().alpha(0f).scaleX(1.3f).scaleY(1.3f)
                        .setStartDelay(250).setDuration(220))
                .start();
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Comments panel
    //////////////////////////////////////////////////////////////////////////*/

    private void openComments(final StreamInfo info) {
        if (commentsPanel == null || !isAdded()) {
            return;
        }
        // the Short keeps playing behind the panel, like in the YouTube app
        final ViewGroup.LayoutParams lp = commentsPanel.getLayoutParams();
        lp.height = (int) (content.getHeight() * 0.72f);
        commentsPanel.setLayoutParams(lp);
        getChildFragmentManager().beginTransaction()
                .replace(R.id.revamp_shorts_comments_holder, CommentsFragment.getInstance(
                        info.getServiceId(), info.getUrl(), info.getName()))
                .commitNow();
        commentsScrim.setAlpha(0f);
        commentsScrim.setVisibility(View.VISIBLE);
        commentsScrim.animate().alpha(1f).setDuration(200).start();
        commentsPanel.setVisibility(View.VISIBLE);
        commentsPanel.setTranslationY(lp.height);
        commentsPanel.animate().translationY(0).setDuration(220).start();
    }

    private boolean isCommentsOpen() {
        return commentsPanel != null && commentsPanel.getVisibility() == View.VISIBLE;
    }

    private void closeComments() {
        if (!isCommentsOpen()) {
            return;
        }
        final View panel = commentsPanel;
        final View scrim = commentsScrim;
        scrim.animate().alpha(0f).setDuration(180)
                .withEndAction(() -> scrim.setVisibility(View.GONE)).start();
        panel.animate().translationY(panel.getHeight()).setDuration(200)
                .withEndAction(() -> {
                    panel.setVisibility(View.GONE);
                    final Fragment f = isAdded() ? getChildFragmentManager()
                            .findFragmentById(R.id.revamp_shorts_comments_holder) : null;
                    if (f != null) {
                        getChildFragmentManager().beginTransaction().remove(f)
                                .commitAllowingStateLoss();
                    }
                }).start();
    }

    @Override
    public boolean onBackPressed() {
        if (isCommentsOpen()) {
            closeComments();
            return true;
        }
        return false;
    }

    /* Dragging the top of the comments panel down closes it, like in the YouTube app. */
    private final class CommentsDrag implements View.OnTouchListener {
        private float downY;
        private boolean dragging;

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(final View v, final MotionEvent e) {
            final View panel = commentsPanel;
            if (panel == null) {
                return false;
            }
            final float dy = Math.max(0f, e.getRawY() - downY);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = e.getRawY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging && dy > ViewConfiguration.get(v.getContext())
                            .getScaledTouchSlop()) {
                        dragging = true;
                    }
                    if (dragging) {
                        panel.setTranslationY(dy);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging && dy > panel.getHeight() * 0.25f) {
                        closeComments();
                    } else {
                        panel.animate().translationY(0).setDuration(150).start();
                    }
                    dragging = false;
                    return true;
                default:
                    return false;
            }
        }
    }

    private void togglePause(final PageHolder holder) {
        if (holder != currentHolder || active == null) {
            return;
        }
        if (active.player.getPlayWhenReady()) {
            pauseByUser();
        } else {
            userPaused = false;
            active.player.play();
            holder.paused.setVisibility(View.GONE);
            keepScreenOn(true);
        }
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Pages
    //////////////////////////////////////////////////////////////////////////*/

    private final class PageHolder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final StyledPlayerView video;
        final ProgressBar spinner;
        final ImageView paused;
        final View like;
        final ImageView likeIcon;
        final TextView likeCount;
        final View comments;
        final View share;
        final TextView channel;
        final TextView title;
        final SeekBar progress;
        final View channelRow;
        final ImageView avatar;
        final TextView subscribe;
        final View likeBurst;
        final View more;

        @SuppressLint("ClickableViewAccessibility")
        PageHolder(final View v) {
            super(v);
            thumb = v.findViewById(R.id.revamp_short_thumb);
            video = v.findViewById(R.id.revamp_short_video);
            spinner = v.findViewById(R.id.revamp_short_loading);
            paused = v.findViewById(R.id.revamp_short_paused);
            like = v.findViewById(R.id.revamp_short_like);
            likeIcon = v.findViewById(R.id.revamp_short_like_icon);
            likeCount = v.findViewById(R.id.revamp_short_like_count);
            comments = v.findViewById(R.id.revamp_short_comments);
            share = v.findViewById(R.id.revamp_short_share);
            channel = v.findViewById(R.id.revamp_short_channel);
            title = v.findViewById(R.id.revamp_short_title);
            progress = v.findViewById(R.id.revamp_short_progress);
            channelRow = v.findViewById(R.id.revamp_short_channel_row);
            avatar = v.findViewById(R.id.revamp_short_avatar);
            subscribe = v.findViewById(R.id.revamp_short_subscribe);
            likeBurst = v.findViewById(R.id.revamp_short_like_burst);
            more = v.findViewById(R.id.revamp_short_more);

            // one tap pauses, two taps like
            final GestureDetector taps = new GestureDetector(v.getContext(),
                    new GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onDown(@NonNull final MotionEvent e) {
                            return true;
                        }

                        @Override
                        public boolean onSingleTapConfirmed(@NonNull final MotionEvent e) {
                            togglePause(PageHolder.this);
                            return true;
                        }

                        @Override
                        public boolean onDoubleTap(@NonNull final MotionEvent e) {
                            doubleTapLike(PageHolder.this);
                            return true;
                        }
                    });
            v.setOnTouchListener((x, e) -> taps.onTouchEvent(e));
            v.setContentDescription(v.getContext().getString(R.string.revamp_short_tap_hint));
            v.setOnClickListener(x -> togglePause(this)); // for accessibility services

            progress.getThumb().mutate().setAlpha(0);
            progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(final SeekBar bar, final int value,
                                              final boolean fromUser) {
                }

                @Override
                public void onStartTrackingTouch(final SeekBar bar) {
                    seeking = true;
                    bar.getThumb().setAlpha(255);
                }

                @Override
                public void onStopTrackingTouch(final SeekBar bar) {
                    seeking = false;
                    bar.getThumb().setAlpha(0);
                    if (PageHolder.this == currentHolder && active != null
                            && active.player.getDuration() > 0) {
                        active.player.seekTo(active.player.getDuration()
                                * bar.getProgress() / 1000);
                    }
                }
            });
        }
    }

    private final class Adapter extends RecyclerView.Adapter<PageHolder> {
        @NonNull
        @Override
        public PageHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int type) {
            return new PageHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.revamp_shorts_page, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull final PageHolder h, final int position) {
            final StreamInfoItem item = items.get(position);
            h.thumb.setVisibility(View.VISIBLE);
            CoilHelper.INSTANCE.loadThumbnail(h.thumb, item.getThumbnails());
            h.channel.setText(item.getUploaderName() == null
                    ? "" : "@" + item.getUploaderName());
            CoilHelper.INSTANCE.loadAvatar(h.avatar, item.getUploaderAvatars());
            h.channelRow.setOnClickListener(v -> openChannel(item));
            h.subscribe.setVisibility(View.GONE);
            h.subscribe.setOnClickListener(null);
            h.likeBurst.animate().cancel();
            h.likeBurst.setAlpha(0f);
            h.title.setText(item.getName());
            h.likeCount.setText("");
            // buttons are bound to a Short only once it is on screen (see bindExtras)
            h.like.setOnClickListener(null);
            h.comments.setOnClickListener(null);
            h.share.setOnClickListener(null);
            h.more.setOnClickListener(null);
            h.likeIcon.clearColorFilter();
            h.paused.setVisibility(View.GONE);
            h.spinner.setVisibility(View.GONE);
            h.progress.setProgress(0);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }
}
