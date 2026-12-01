package com.runorwalk.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WorkoutSessionTest {
    /** ~111.2 m per 0.001 degree of latitude. */
    private static final double DEG_PER_METER = 0.001 / 111.2;

    private static TrackPoint point(long seconds, double meters, float accuracy) {
        return new TrackPoint(seconds * 1000, 45.0 + meters * DEG_PER_METER, 10.0, accuracy);
    }

    @Test
    public void haversineMatchesKnownDistance() {
        double d = Geo.distanceMeters(new TrackPoint(0, 45.0, 10.0, 5), new TrackPoint(0, 45.001, 10.0, 5));
        assertEquals(111.2, d, 0.5);
    }

    @Test
    public void accumulatesDistanceAndPace() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 0);
        // 4 m/s => 250 sec/km
        for (int i = 0; i <= 10; i++) {
            assertTrue(s.onPoint(point(i, i * 4.0, 5)));
        }
        assertEquals(40.0, s.distanceMeters(), 0.5);
        assertEquals(250, s.currentPaceSecPerKm(), 5);
        assertEquals(250, s.averagePaceSecPerKm(10_000), 5);
        assertTrue(s.hasFix());
    }

    @Test
    public void rejectsInaccurateFixes() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 0);
        assertFalse(s.onPoint(point(0, 0, 50)));
        assertFalse(s.hasFix());
    }

    @Test
    public void remembersAccuracyOfRejectedFixes() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 0);
        assertTrue(Float.isNaN(s.lastAccuracyM()));
        s.onPoint(point(0, 0, 40));
        assertEquals(40f, s.lastAccuracyM(), 0.01f);
    }

    @Test
    public void ignoresJitterAndTeleports() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 0);
        s.onPoint(point(0, 0, 5));
        assertFalse("jitter under 3 m", s.onPoint(point(1, 1.5, 5)));
        assertFalse("500 m in 1 s", s.onPoint(point(2, 500, 5)));
        assertFalse("same timestamp", s.onPoint(point(0, 10, 5)));
        assertEquals(0.0, s.distanceMeters(), 0.001);
    }

    @Test
    public void countsOnlyZoneTwoTimeAndDistance() {
        // zone 6:00-7:00 => 2.38 to 2.78 m/s. Run at 2.5 m/s (400 s/km) for 20 s, then 4 m/s for 20 s.
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 0);
        s.onPoint(point(0, 0, 5));
        double meters = 0;
        for (int t = 1; t <= 20; t++) {
            meters += 2.5;
            s.onPoint(point(t, meters, 5));
        }
        long zoneMs = s.zoneTwoMs();
        assertTrue("zone time recorded while at 6:40", zoneMs > 10_000);
        for (int t = 21; t <= 40; t++) {
            meters += 4.0;
            s.onPoint(point(t, meters, 5));
        }
        assertTrue("fast part adds little zone time", s.zoneTwoMs() < 30_000);
        assertTrue(s.zoneTwoMeters() > 0 && s.zoneTwoMeters() < s.distanceMeters());
        assertTrue(s.zoneTwoPercent(40_000) > 0 && s.zoneTwoPercent(40_000) < 100);
    }

    @Test
    public void serializeRoundTripKeepsStateAndKeepsTracking() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 1000);
        s.onPoint(point(0, 0, 5));
        double meters = 0;
        for (int t = 1; t <= 12; t++) {
            meters += 2.5;
            s.onPoint(point(t, meters, 5));
        }
        WorkoutSession copy = WorkoutSession.deserialize(s.serialize(), ZoneTwo.DEFAULT);
        assertEquals(s.distanceMeters(), copy.distanceMeters(), 1e-9);
        assertEquals(s.zoneTwoMs(), copy.zoneTwoMs());
        assertEquals(s.zoneTwoMeters(), copy.zoneTwoMeters(), 1e-9);
        assertEquals(s.currentPaceSecPerKm(), copy.currentPaceSecPerKm(), 1e-9);
        assertEquals(s.elapsedMs(20_000), copy.elapsedMs(20_000));
        assertTrue(copy.hasFix());
        meters += 5.0;
        assertTrue(copy.onPoint(point(14, meters, 5)));
        assertTrue(copy.distanceMeters() > s.distanceMeters());
    }

    @Test
    public void serializeEmptySessionRoundTrips() {
        WorkoutSession copy = WorkoutSession.deserialize(
                new WorkoutSession(ZoneTwo.DEFAULT, 5).serialize(), ZoneTwo.DEFAULT);
        assertFalse(copy.hasFix());
        assertEquals(0.0, copy.distanceMeters(), 0.0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void deserializeRejectsGarbage() {
        WorkoutSession.deserialize("garbage", ZoneTwo.DEFAULT);
    }

    @Test
    public void pauseAndResumeExcludePausedDurationAndResetAnchor() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 1_000);
        s.onPoint(point(1, 0, 5));
        s.onPoint(point(11, 25, 5)); // 10s, 25m
        assertEquals(10_000, s.elapsedMs(11_000));

        s.pause(11_000);
        assertTrue(s.isPaused());
        assertEquals(10_000, s.elapsedMs(60_000)); // paused time not counted

        s.resume(60_000);
        assertFalse(s.isPaused());
        assertEquals(10_000, s.elapsedMs(60_000));
        assertEquals(15_000, s.elapsedMs(65_000));

        // First fix after resume is a fresh anchor (does not add distance moved while paused)
        assertTrue(s.onPoint(point(66, 200, 5)));
        assertEquals(25.0, s.distanceMeters(), 0.5);

        // Next fix adds only the new movement
        assertTrue(s.onPoint(point(76, 230, 5)));
        assertEquals(55.0, s.distanceMeters(), 0.5);

        // Serializes and restores paused state cleanly
        s.pause(76_000);
        WorkoutSession restored = WorkoutSession.deserialize(s.serialize(), ZoneTwo.DEFAULT);
        assertTrue(restored.isPaused());
        assertEquals(26_000, restored.elapsedMs(200_000));
        assertEquals(55.0, restored.distanceMeters(), 0.5);
    }

    @Test
    public void continuingKilledRunningSessionPreservesDistanceAndExcludesDowntime() {
        // Simulate an active workout saved at t=31s with 50m, then killed by OS and continued at t=120s
        WorkoutSession running = new WorkoutSession(ZoneTwo.DEFAULT, 1_000);
        running.onPoint(point(1, 0, 5));
        running.onPoint(point(16, 25, 5));
        running.onPoint(point(31, 50, 5));
        String savedWhileRunning = running.serialize();
        long lastUpdatedMs = 31_000;

        WorkoutSession loaded = WorkoutSession.deserialize(savedWhileRunning, ZoneTwo.DEFAULT);
        loaded.pause(lastUpdatedMs);
        loaded.resume(120_000);

        assertEquals(30_000, loaded.elapsedMs(120_000));
        assertEquals(40_000, loaded.elapsedMs(130_000));
        assertEquals(50.0, loaded.distanceMeters(), 0.5);
    }

    @Test
    public void unknownPaceBeforeMovement() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 0);
        assertTrue(Double.isNaN(s.currentPaceSecPerKm()));
        assertTrue(Double.isNaN(s.averagePaceSecPerKm(5000)));
        assertEquals(0, s.zoneTwoPercent(0));
    }
}



