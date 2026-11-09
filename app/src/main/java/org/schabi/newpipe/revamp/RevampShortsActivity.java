package org.schabi.newpipe.revamp;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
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
import org.schabi.newpipe.extractor.InfoItem;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.VideoStream;
import org.schabi.newpipe.player.helper.PlayerDataSource;
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.ListHelper;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.util.external_communication.ShareUtils;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;

/**
 * NewPipe Revamp: YouTube-style Shorts player. Full screen, one Short per page; swipe up for
 * the next one. Each Short loops until you swipe. Uses NewPipe's own stream resolver, so
 * qualities and audio work like in the main player.
 */
public class RevampShortsActivity extends AppCompatActivity {
    /** Handed over by {@link RevampShortsFragment} (no need to serialize the list). */
    static List<StreamInfoItem> pendingItems;
    static int pendingIndex;

    private final List<StreamInfoItem> items = new ArrayList<>();
    private boolean loadingMore;

    /**
     * Opens the Shorts player on {@code selected}, with the other Shorts of {@code list}
     * around it. When they run out, more come from the Shorts feed.
     */
    public static void open(@NonNull final android.content.Context context,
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
        pendingItems = shorts;
        pendingIndex = index;
        context.startActivity(new android.content.Intent(context, RevampShortsActivity.class));
    }

    private RecyclerView pager;
    private LinearLayoutManager layoutManager;
    private VideoPlaybackResolver resolver;
    private int current = -1;
    @Nullable
    private PageHolder currentHolder;
    private final CompositeDisposable pageExtras = new CompositeDisposable();
    private final CompositeDisposable misc = new CompositeDisposable();
    private final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * Like the YouTube app, the next Short is downloaded while the current one plays:
     * two players take turns, so a swipe only has to switch which one is on screen.
     */
    private final class Slot {
        final ExoPlayer player;
        int pos = -1;
        @Nullable
        StreamInfo info;
        @Nullable
        Disposable loading;

        Slot() {
            player = new ExoPlayer.Builder(RevampShortsActivity.this)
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

        /** Loads the Short at {@code position}; plays it only if this slot is on screen. */
        void load(final int position) {
            if (position == pos) {
                return;
            }
            pos = position;
            info = null;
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
                        if (position != pos) {
                            return;
                        }
                        final MediaSource source = resolver.resolve(result);
                        if (source == null) {
                            onError();
                            return;
                        }
                        info = result;
                        player.setMediaSource(source);
                        player.setPlayWhenReady(this == active && !userPaused);
                        player.prepare();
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
            if (this == active && currentHolder != null) {
                currentHolder.spinner.setVisibility(View.GONE);
                Toast.makeText(RevampShortsActivity.this, R.string.revamp_short_error,
                        Toast.LENGTH_SHORT).show();
            }
        }

        void release() {
            if (loading != null) {
                loading.dispose();
            }
            player.release();
        }
    }

    private Slot active;
    private Slot spare;
    private boolean userPaused;

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (currentHolder != null && active != null && active.player.getDuration() > 0) {
                currentHolder.progress.setProgress((int) (1000L
                        * active.player.getCurrentPosition() / active.player.getDuration()));
            }
            handler.postDelayed(this, 200);
        }
    };

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        ThemeHelper.setTheme(this);
        super.onCreate(savedInstanceState);
        if (pendingItems == null || pendingItems.isEmpty()) {
            finish(); // e.g. the app was restarted: nothing to show
            return;
        }
        items.addAll(pendingItems);
        final int start = Math.max(0, Math.min(pendingIndex, items.size() - 1));
        setContentView(R.layout.revamp_shorts_activity);
        getWindow().setStatusBarColor(android.graphics.Color.BLACK);
        getWindow().getDecorView().setSystemUiVisibility(0);
        findViewById(R.id.revamp_shorts_back).setOnClickListener(v -> finish());

        resolver = new VideoPlaybackResolver(this,
                new PlayerDataSource(this, new DefaultBandwidthMeter.Builder(this).build()),
                new VideoPlaybackResolver.QualityResolver() {
                    @Override
                    public int getDefaultResolutionIndex(final List<VideoStream> sorted) {
                        return ListHelper.getDefaultResolutionIndex(
                                RevampShortsActivity.this, sorted);
                    }

                    @Override
                    public int getOverrideResolutionIndex(final List<VideoStream> sorted,
                                                          final String quality) {
                        return ListHelper.getResolutionIndex(
                                RevampShortsActivity.this, sorted, quality);
                    }
                });
        active = new Slot();
        spare = new Slot();
        active.player.setAudioAttributes(AudioAttributes.DEFAULT, true);

        pager = findViewById(R.id.revamp_shorts_pager);
        layoutManager = new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false);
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
        layoutManager.scrollToPosition(start);
        pager.post(() -> select(start));
        handler.post(progressTick);
    }

    private void keepScreenOn(final boolean on) {
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /** Shows the Short at {@code pos} and starts preparing the one after it. */
    private void select(final int pos) {
        if (pos == current) {
            return;
        }
        final RecyclerView.ViewHolder vh = pager.findViewHolderForAdapterPosition(pos);
        if (!(vh instanceof PageHolder)) {
            pager.post(() -> select(pos));
            return;
        }
        final PageHolder old = currentHolder;
        current = pos;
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
            // already downloaded in the background: just play from the start
            active.player.seekTo(0);
            active.player.setPlayWhenReady(true);
            currentHolder.spinner.setVisibility(
                    active.player.getPlaybackState() == Player.STATE_BUFFERING
                            ? View.VISIBLE : View.GONE);
            bindExtras(active.info);
        } else if (active.pos == pos) {
            // still loading in the background: it starts by itself when ready
            currentHolder.spinner.setVisibility(View.VISIBLE);
        } else {
            currentHolder.spinner.setVisibility(View.VISIBLE);
            active.load(pos);
        }
        keepScreenOn(true);

        // prepare the next Short in the background, and warm up the one after it
        spare.load(pos + 1);
        if (pos + 2 < items.size()) {
            final StreamInfoItem later = items.get(pos + 2);
            misc.add(ExtractorHelper.getStreamInfo(later.getServiceId(), later.getUrl(), false)
                    .subscribeOn(Schedulers.io())
                    .subscribe(i -> { }, e -> { }));
        }
        if (pos >= items.size() - 3) {
            loadMore();
        }
    }

    private void bindExtras(final StreamInfo info) {
        final PageHolder holder = currentHolder;
        if (holder == null) {
            return;
        }
        if (info.getLikeCount() >= 0) {
            holder.likeCount.setText(Localization.shortCount(this, info.getLikeCount()));
        }
        final Disposable likes = RevampLikes.bind(holder.like, holder.likeIcon, info);
        if (likes != null) {
            pageExtras.add(likes);
        }
        holder.comments.setOnClickListener(v -> {
            active.player.pause();
            NavigationHelper.openVideoDetail(this, info.getServiceId(), info.getUrl(),
                    info.getName(), null, false);
        });
        holder.share.setOnClickListener(v -> ShareUtils.shareText(this, info.getName(),
                info.getUrl(), info.getThumbnails()));
    }

    private void loadMore() {
        final RevampShortsSource source = RevampShortsSource.get();
        if (loadingMore || !source.hasMore()) {
            return;
        }
        loadingMore = true;
        misc.add(source.nextBatch(this)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(list -> {
                    loadingMore = false;
                    final int before = items.size();
                    for (final StreamInfoItem i : list) {
                        boolean seen = false;
                        for (final StreamInfoItem old : items) {
                            if (old.getUrl().equals(i.getUrl())) {
                                seen = true;
                                break;
                            }
                        }
                        if (!seen) {
                            items.add(i);
                        }
                    }
                    if (pager.getAdapter() != null && items.size() > before) {
                        pager.getAdapter().notifyItemRangeInserted(before,
                                items.size() - before);
                    }
                }, e -> loadingMore = false));
    }

    private void togglePause(final PageHolder holder) {
        if (holder != currentHolder || active == null) {
            return;
        }
        if (active.player.getPlayWhenReady()) {
            userPaused = true;
            active.player.pause();
            holder.paused.setVisibility(View.VISIBLE);
            keepScreenOn(false);
        } else {
            userPaused = false;
            active.player.play();
            holder.paused.setVisibility(View.GONE);
            keepScreenOn(true);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (active != null) {
            active.player.pause();
        }
        keepScreenOn(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (active != null && currentHolder != null && !userPaused) {
            if (active.info != null) {
                active.player.play();
            }
            keepScreenOn(true);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        pageExtras.dispose();
        misc.dispose();
        if (active != null) {
            active.release();
        }
        if (spare != null) {
            spare.release();
        }
        super.onDestroy();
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
        final ProgressBar progress;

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
            v.setOnClickListener(x -> togglePause(this));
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
            h.title.setText(item.getName());
            h.likeCount.setText("");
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
