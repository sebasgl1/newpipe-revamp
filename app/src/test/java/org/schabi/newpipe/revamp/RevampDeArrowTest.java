package org.schabi.newpipe.revamp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RevampDeArrowTest {
    @Test
    public void communityTitleAndThumbnailAreUsed() throws Exception {
        final RevampDeArrow.Branding b = RevampDeArrow.parse("{\"abcdefghijk\":{"
                + "\"titles\":[{\"title\":\"How >iPhone chips are made\",\"original\":false,"
                + "\"votes\":3,\"locked\":false}],"
                + "\"thumbnails\":[{\"timestamp\":12.5,\"original\":false,\"votes\":1,"
                + "\"locked\":false}]}}", "abcdefghijk");
        assertEquals("How iPhone chips are made", b.title);
        assertTrue(b.thumbnail.contains("videoID=abcdefghijk"));
        assertTrue(b.thumbnail.contains("time=12.5"));
    }

    @Test
    public void originalOrDownvotedBrandingIsIgnored() throws Exception {
        final RevampDeArrow.Branding b = RevampDeArrow.parse("{\"abcdefghijk\":{"
                + "\"titles\":[{\"title\":\"Clickbait\",\"original\":true,\"votes\":5}],"
                + "\"thumbnails\":[{\"timestamp\":3,\"original\":false,\"votes\":-1,"
                + "\"locked\":false}]}}", "abcdefghijk");
        assertNull(b.title);
        assertNull(b.thumbnail);
    }

    @Test
    public void missingVideoGivesNothing() throws Exception {
        final RevampDeArrow.Branding b = RevampDeArrow.parse("{}", "abcdefghijk");
        assertNull(b.title);
        assertNull(b.thumbnail);
    }

    @Test
    public void cleanRemovesCaseMarks() {
        assertEquals("The GPU of the PS5", RevampDeArrow.clean(">The >GPU of the >PS5"));
        assertEquals("a > b", RevampDeArrow.clean("a > b"));
        assertNull(RevampDeArrow.clean("  "));
        assertNull(RevampDeArrow.clean(null));
    }
}
