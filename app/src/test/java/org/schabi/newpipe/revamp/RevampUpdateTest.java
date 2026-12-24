package org.schabi.newpipe.revamp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.schabi.newpipe.util.ReleaseVersionUtil;

public class RevampUpdateTest {
    @Test
    public void readsTheBuildOfAVersion() {
        assertEquals(25, ReleaseVersionUtil.INSTANCE.buildOfVersion("0.29.3-revamp.25"));
        assertEquals(0, ReleaseVersionUtil.INSTANCE.buildOfVersion("0.29.3"));
    }

    @Test
    public void readsTheBuildOfATag() {
        assertEquals(Integer.valueOf(26), ReleaseVersionUtil.INSTANCE.buildOfTag("build-26"));
        assertNull(ReleaseVersionUtil.INSTANCE.buildOfTag("desktop-3"));
        assertNull(ReleaseVersionUtil.INSTANCE.buildOfTag(null));
    }
}
