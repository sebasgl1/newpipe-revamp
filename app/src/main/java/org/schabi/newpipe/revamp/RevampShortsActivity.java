package org.schabi.newpipe.revamp;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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
    private ExoPlayer player;
    private VideoPlaybackResolver resolver;
    private int current = -1;
    @Nullable
    private PageHolder currentHolder;
    @Nullable
    private Disposable loading;
    private final CompositeDisposable pageExtras = new CompositeDisposable();
    private final CompositeDisposable misc = new CompositeDisposable();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (currentHolder != null && player != null && player.getDuration() > 0) {
                currentHolder.progress.setProgress(
                        (int) (1000L * player.getCurrentPosition() / player.getDuration()));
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

        player = new ExoPlayer.Builder(this).build();
        player.setRepeatMode(Player.REPEAT_MODE_ONE);
        player.setAudioAttributes(AudioAttributes.DEFAULT, true);
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(final int state) {
                if (currentHolder != null) {
                    currentHolder.spinner.setVisibility(
                            state == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void onRenderedFirstFrame() {
                if (currentHolder != null) {
                    currentHolder.thumb.setVisibility(View.INVISIBLE);
                }
            }
        });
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

        pager = findViewById(R.id.revamp_shorts_pager);
        layoutManager = new LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false);
        pager.setLayoutManager(layoutManager);
        pager.setAdapter(new Adapter());
        new PagerSnapHelper().attachToRecyclerView(pager);
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull final RecyclerView rv, final int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    final int pos = layoutManager.findFirstCompletelyVisibleItemPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        select(pos);
                    }
                }
            }
        });
        layoutManager.scrollToPosition(start);
        pager.post(() -> select(start));
        handler.post(progressTick);
    }

    /** Starts playing the Short at {@code pos}. */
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
        StyledPlayerView.switchTargetView(player, old == null ? null : old.video,
                currentHolder.video);
        if (old != null) {
            old.thumb.setVisibility(View.VISIBLE);
            old.paused.setVisibility(View.GONE);
            old.progress.setProgress(0);
        }
        player.stop();
        player.clearMediaItems();
        pageExtras.clear();
        if (loading != null) {
            loading.dispose();
        }
        final StreamInfoItem item = items.get(pos);
        final PageHolder holder = currentHolder;
        holder.spinner.setVisibility(View.VISIBLE);
        loading = ExtractorHelper.getStreamInfo(item.getServiceId(), item.getUrl(), false)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(info -> play(holder, pos, info), e -> {
                    holder.spinner.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.revamp_short_error, Toast.LENGTH_SHORT).show();
                });
        // warm up the next Short so the swipe feels instant
        if (pos + 1 < items.size()) {
            final StreamInfoItem next = items.get(pos + 1);
            misc.add(ExtractorHelper.getStreamInfo(next.getServiceId(), next.getUrl(), false)
                    .subscribeOn(Schedulers.io())
                    .subscribe(i -> { }, e -> { }));
        }
        if (pos >= items.size() - 3) {
            loadMore();
        }
    }

    private void play(final PageHolder holder, final int pos, final StreamInfo info) {
        if (pos != current) {
            return;
        }
        final MediaSource source = resolver.resolve(info);
        if (source == null) {
            holder.spinner.setVisibility(View.GONE);
            Toast.makeText(this, R.string.revamp_short_error, Toast.LENGTH_SHORT).show();
            return;
        }
        player.setMediaSource(source);
        player.prepare();
        player.setPlayWhenReady(true);

        if (info.getLikeCount() >= 0) {
            holder.likeCount.setText(Localization.shortCount(this, info.getLikeCount()));
        }
        final Disposable likes = RevampLikes.bind(holder.like, holder.likeIcon, info);
        if (likes != null) {
            pageExtras.add(likes);
        }
        holder.comments.setOnClickListener(v -> {
            player.pause();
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
        if (holder != currentHolder) {
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            holder.paused.setVisibility(View.VISIBLE);
        } else {
            player.play();
            holder.paused.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) {
            player.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (player != null && currentHolder != null
                && currentHolder.paused.getVisibility() != View.VISIBLE) {
            player.play();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (loading != null) {
            loading.dispose();
        }
        pageExtras.dispose();
        misc.dispose();
        if (player != null) {
            player.release();
            player = null;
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
