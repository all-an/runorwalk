package com.runorwalk.calc;

import com.runorwalk.calc.ZoneTwo.PaceBand;

/**
 * Pure-Java state machine that decides when to announce Zone 2 voice cues.
 * Requires 2 consecutive fixes in a new band and enforces a 12s cooldown so GPS jitter
 * near a boundary never spams the runner.
 */
public final class ZoneCueTracker {
    public static final String CUE_IN_ZONE_2 = "In zone 2";
    public static final String CUE_TOO_FAST = "Out of zone 2, slow down";
    public static final String CUE_TOO_SLOW = "Out of zone 2, speed up";

    static final int REQUIRED_STABLE_SAMPLES = 2;
    static final long COOLDOWN_MS = 12_000L;

    private final ZoneTwo zone;
    private PaceBand announcedBand = PaceBand.UNKNOWN;
    private PaceBand candidateBand = PaceBand.UNKNOWN;
    private int candidateCount = 0;
    private long lastCueMs = Long.MIN_VALUE;

    public ZoneCueTracker(ZoneTwo zone) {
        this.zone = zone;
    }

    /**
     * Evaluates the current pace at {@code nowMs}. Returns a spoken cue string when a stable
     * transition occurs and the cooldown has elapsed, or {@code null} when silent.
     */
    public String onPace(double secPerKm, long nowMs) {
        PaceBand band = zone.classify(secPerKm);
        if (band == PaceBand.UNKNOWN) {
            candidateBand = PaceBand.UNKNOWN;
            candidateCount = 0;
            return null;
        }
        if (band == announcedBand) {
            candidateBand = band;
            candidateCount = 0;
            return null;
        }
        if (band != candidateBand) {
            candidateBand = band;
            candidateCount = 1;
            return null;
        }
        candidateCount++;
        if (candidateCount < REQUIRED_STABLE_SAMPLES) {
            return null;
        }
        if (lastCueMs != Long.MIN_VALUE && (nowMs - lastCueMs) < COOLDOWN_MS) {
            return null;
        }
        announcedBand = band;
        candidateCount = 0;
        lastCueMs = nowMs;
        return cueFor(band);
    }

    private static String cueFor(PaceBand band) {
        return switch (band) {
            case IN_ZONE_2 -> CUE_IN_ZONE_2;
            case TOO_FAST -> CUE_TOO_FAST;
            case TOO_SLOW -> CUE_TOO_SLOW;
            case UNKNOWN -> null;
        };
    }
}
