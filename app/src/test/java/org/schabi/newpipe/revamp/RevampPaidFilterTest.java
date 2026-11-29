package org.schabi.newpipe.revamp;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.schabi.newpipe.extractor.channel.ChannelInfoItem;
import org.schabi.newpipe.extractor.stream.ContentAvailability;
import org.schabi.newpipe.extractor.stream.StreamInfoItem;
import org.schabi.newpipe.extractor.stream.StreamType;

public class RevampPaidFilterTest {
    private static StreamInfoItem video(final ContentAvailability availability) {
        final StreamInfoItem item = new StreamInfoItem(0,
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "Video", StreamType.VIDEO_STREAM);
        item.setContentAvailability(availability);
        return item;
    }

    @Test
    public void membersOnlyAndPaidVideosArePaid() {
        assertTrue(RevampPaidFilter.isPaid(video(ContentAvailability.MEMBERSHIP)));
        assertTrue(RevampPaidFilter.isPaid(video(ContentAvailability.PAID)));
    }

    @Test
    public void normalVideosAreNotPaid() {
        assertFalse(RevampPaidFilter.isPaid(video(ContentAvailability.AVAILABLE)));
        assertFalse(RevampPaidFilter.isPaid(video(ContentAvailability.UNKNOWN)));
        assertFalse(RevampPaidFilter.isPaid(video(ContentAvailability.UPCOMING)));
    }

    @Test
    public void otherItemsAreNotPaid() {
        assertFalse(RevampPaidFilter.isPaid(null));
        assertFalse(RevampPaidFilter.isPaid(new ChannelInfoItem(0,
                "https://www.youtube.com/@NewPipe", "Channel")));
    }
}
