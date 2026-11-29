package org.schabi.newpipe.revamp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class RevampSponsorBlockTest {
    private static final String ANSWER = "["
            + "{\"videoID\":\"other123456\",\"segments\":[{\"segment\":[1,30],"
            + "\"category\":\"sponsor\",\"actionType\":\"skip\"}]},"
            + "{\"videoID\":\"dQw4w9WgXcQ\",\"segments\":["
            + "{\"segment\":[10.5,40.25],\"category\":\"sponsor\",\"actionType\":\"skip\"},"
            + "{\"segment\":[50,50.4],\"category\":\"intro\",\"actionType\":\"skip\"},"
            + "{\"segment\":[60,90],\"category\":\"selfpromo\",\"actionType\":\"mute\"},"
            + "{\"segment\":[100,120],\"category\":\"outro\",\"actionType\":\"skip\"}]}"
            + "]";

    @Test
    public void hashPrefixIsTheStartOfTheSha256() throws Exception {
        assertEquals("5f6b", RevampSponsorBlock.hashPrefix("dQw4w9WgXcQ"));
    }

    @Test
    public void parseKeepsOnlyTheVideoAndSkippableSegments() throws Exception {
        final List<RevampSponsorBlock.Segment> segments =
                RevampSponsorBlock.parse(ANSWER, "dQw4w9WgXcQ");
        // the other video, the 0.4 s segment and the "mute" one are left out
        assertEquals(2, segments.size());
        assertEquals(10500, segments.get(0).start);
        assertEquals(40250, segments.get(0).end);
        assertEquals("sponsor", segments.get(0).category);
        assertEquals("outro", segments.get(1).category);
    }

    @Test
    public void parseWithoutTheVideoGivesNothing() throws Exception {
        assertTrue(RevampSponsorBlock.parse(ANSWER, "notThere000").isEmpty());
        assertTrue(RevampSponsorBlock.parse("[]", "dQw4w9WgXcQ").isEmpty());
    }
}
