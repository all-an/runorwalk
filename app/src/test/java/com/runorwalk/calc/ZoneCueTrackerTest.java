package com.runorwalk.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.runorwalk.calc.ZoneTwo.PaceBand;

import org.junit.Test;

public class ZoneCueTrackerTest {
    @Test
    public void classifiesPaceIntoBands() {
        ZoneTwo z = ZoneTwo.parse("6:00", "7:00");
        assertEquals(PaceBand.UNKNOWN, z.classify(Double.NaN));
        assertEquals(PaceBand.TOO_FAST, z.classify(350));
        assertEquals(PaceBand.IN_ZONE_2, z.classify(360));
        assertEquals(PaceBand.IN_ZONE_2, z.classify(420));
        assertEquals(PaceBand.TOO_SLOW, z.classify(430));
    }

    @Test
    public void announcesEnteringAndLeavingZone2WithStabilityCheck() {
        ZoneCueTracker tracker = new ZoneCueTracker(ZoneTwo.parse("6:00", "7:00"));

        // Unknown pace stays silent
        assertNull(tracker.onPace(Double.NaN, 1_000));

        // 1st sample in Zone 2 waits for confirmation
        assertNull(tracker.onPace(390, 2_000));
        assertEquals(ZoneCueTracker.CUE_IN_ZONE_2, tracker.onPace(390, 3_000));

        // Single fast spike is ignored
        assertNull(tracker.onPace(340, 20_000));
        assertNull(tracker.onPace(390, 21_000));

        // Sustained too fast announces slow down
        assertNull(tracker.onPace(340, 22_000));
        assertEquals(ZoneCueTracker.CUE_TOO_FAST, tracker.onPace(335, 23_000));

        // Sustained too slow after cooldown announces speed up
        assertNull(tracker.onPace(450, 40_000));
        assertEquals(ZoneCueTracker.CUE_TOO_SLOW, tracker.onPace(460, 41_000));

        // Returning to Zone 2 after cooldown announces In zone 2
        assertNull(tracker.onPace(395, 60_000));
        assertEquals(ZoneCueTracker.CUE_IN_ZONE_2, tracker.onPace(395, 61_000));
    }

    @Test
    public void enforcesCooldownBetweenCues() {
        ZoneCueTracker tracker = new ZoneCueTracker(ZoneTwo.parse("6:00", "7:00"));
        assertNull(tracker.onPace(390, 1_000));
        assertEquals(ZoneCueTracker.CUE_IN_ZONE_2, tracker.onPace(390, 2_000));

        // 5 seconds later (< 12s cooldown): suppressed even after 2 samples
        assertNull(tracker.onPace(340, 6_000));
        assertNull(tracker.onPace(340, 7_000));

        // Once cooldown passes (>= 12s from 2_000), it announces
        assertEquals(ZoneCueTracker.CUE_TOO_FAST, tracker.onPace(340, 14_000));
    }
}
