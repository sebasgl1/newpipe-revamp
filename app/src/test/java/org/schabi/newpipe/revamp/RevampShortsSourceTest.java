package org.schabi.newpipe.revamp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class RevampShortsSourceTest {
    @Test
    public void shortsAndWatchUrlsGiveTheSameId() {
        assertEquals("dQw4w9WgXcQ",
                RevampShortsSource.videoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"));
        assertEquals("dQw4w9WgXcQ",
                RevampShortsSource.videoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"));
        assertEquals("dQw4w9WgXcQ", RevampShortsSource.videoId("https://youtu.be/dQw4w9WgXcQ"));
    }

    @Test
    public void otherUrlsGiveNoId() {
        assertNull(RevampShortsSource.videoId(null));
        assertNull(RevampShortsSource.videoId("https://example.com/video"));
    }
}
