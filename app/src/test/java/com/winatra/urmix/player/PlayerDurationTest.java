package com.winatra.urmix.player;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PlayerDurationTest {
    @Test
    public void durationMillisForUiHandlesUnknownAndOutOfRangeDurations() {
        assertEquals(0, Player.durationMillisForUi(-1));
        assertEquals(0, Player.durationMillisForUi(0));
        assertEquals(1234, Player.durationMillisForUi(1234));
        assertEquals(Integer.MAX_VALUE,
                Player.durationMillisForUi((long) Integer.MAX_VALUE + 1));
    }
}
