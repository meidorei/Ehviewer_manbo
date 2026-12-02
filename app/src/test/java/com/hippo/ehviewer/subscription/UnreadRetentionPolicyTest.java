package com.hippo.ehviewer.subscription;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UnreadRetentionPolicyTest {
    @Test public void followBadgeDropsBelowCapWhenOnlyTwentyRemain() {
        assertEquals("20+", new TagUpdateState("artist:a", 21, TagUpdateState.State.EXACT, 1).displayCount());
        assertEquals("20", new TagUpdateState("artist:a", 20, TagUpdateState.State.EXACT, 1).displayCount());
    }

    @Test public void bookmarkLowerBoundStillDisplaysTwentyPlus() {
        assertEquals("20+", new TagUpdateState("bookmark", 3, TagUpdateState.State.LOWER_BOUND, 1).displayCount());
    }
}
