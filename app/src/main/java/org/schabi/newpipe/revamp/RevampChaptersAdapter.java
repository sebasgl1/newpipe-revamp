package org.schabi.newpipe.revamp;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamSegment;
import org.schabi.newpipe.util.Localization;
import org.schabi.newpipe.util.image.CoilHelper;

import java.util.List;
import java.util.function.LongConsumer;

/**
 * NewPipe Revamp: the "Capítulos" row under a video. Only the chapters on screen are made, so
 * a video with a hundred chapters opens as fast as one with three.
 */
public final class RevampChaptersAdapter
        extends RecyclerView.Adapter<RevampChaptersAdapter.Holder> {
    private final StreamInfo info;
    private final List<StreamSegment> chapters;
    private final LongConsumer seek;
    private int current = -1;

    /** A chapter: picture, time and name. */
    static final class Holder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final TextView time;
        final TextView title;

        Holder(final View v) {
            super(v);
            thumb = v.findViewById(R.id.revamp_chapter_thumb);
            time = v.findViewById(R.id.revamp_chapter_time);
            title = v.findViewById(R.id.revamp_chapter_title);
        }
    }

    /**
     * Makes the row of a video.
     *
     * @param info the video
     * @param seek jumps to a position, in milliseconds
     */
    public RevampChaptersAdapter(@NonNull final StreamInfo info,
                                 @NonNull final LongConsumer seek) {
        this.info = info;
        this.chapters = info.getStreamSegments();
        this.seek = seek;
    }

    /**
     * Highlights the chapter being played.
     *
     * @param positionMs where the video is
     * @return the chapter to bring into view, or -1 if it is the same as before
     */
    public int highlight(final long positionMs) {
        int index = -1;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).getStartTimeSeconds() * 1000L <= positionMs) {
                index = i;
            }
        }
        if (index == current) {
            return -1;
        }
        current = index;
        notifyDataSetChanged();
        return index;
    }

    /**
     * The video of this row.
     *
     * @return the url
     */
    @NonNull
    public String getUrl() {
        return info.getUrl();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull final ViewGroup parent, final int type) {
        return new Holder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.revamp_chapter_item, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final Holder h, final int position) {
        final StreamSegment chapter = chapters.get(position);
        final String preview = chapter.getPreviewUrl();
        if (TextUtils.isEmpty(preview)) {
            CoilHelper.INSTANCE.loadThumbnail(h.thumb, info.getThumbnails());
        } else {
            CoilHelper.INSTANCE.loadThumbnail(h.thumb, preview);
        }
        h.time.setText(Localization.getDurationString(chapter.getStartTimeSeconds()));
        h.title.setText(chapter.getTitle());
        h.title.setTypeface(null, position == current ? Typeface.BOLD : Typeface.NORMAL);
        h.itemView.setAlpha(current < 0 || position == current ? 1f : 0.6f);
        h.itemView.setOnClickListener(v ->
                seek.accept(chapter.getStartTimeSeconds() * 1000L));
    }

    @Override
    public int getItemCount() {
        return chapters.size();
    }
}
