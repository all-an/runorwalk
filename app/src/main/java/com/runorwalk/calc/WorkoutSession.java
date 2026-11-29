package com.runorwalk.calc;

import java.util.ArrayDeque;

/**
 * Accumulates distance, pace and Zone 2 time from a stream of GPS fixes.
 * Supports pausing/continuing without counting paused duration. Pure Java: no Android dependencies.
 */
public final class WorkoutSession {
    static final float MAX_ACCURACY_M = 25f;
    static final double MIN_STEP_M = 3.0;
    static final double MAX_SPEED_MS = 12.0;
    static final long PACE_WINDOW_MS = 15_000;
    static final double MIN_WINDOW_M = 5.0;

    private final ZoneTwo zone;
    private final long createdMs;
    private final ArrayDeque<double[]> window = new ArrayDeque<>();

    private long accumulatedActiveMs;
    private long segmentStartMs;
    private TrackPoint last;
    private float lastAccuracyM = Float.NaN;
    private double distanceM;
    private long zoneTwoMs;
    private double zoneTwoM;

    public WorkoutSession(ZoneTwo zone, long startMs) {
        this.zone = zone;
        this.createdMs = startMs;
        this.segmentStartMs = startMs;
    }

    /** Feeds one GPS fix; returns true when it was accepted (not filtered as noise). */
    public boolean onPoint(TrackPoint p) {
        lastAccuracyM = p.accuracyM();
        if (p.accuracyM() > MAX_ACCURACY_M) {
            return false;
        }
        if (last == null) {
            last = p;
            window.add(new double[] {p.timeMs(), 0});
            return true;
        }
        long dt = p.timeMs() - last.timeMs();
        if (dt <= 0) {
            return false;
        }
        double step = Geo.distanceMeters(last, p);
        if (step < MIN_STEP_M || step / (dt / 1000.0) > MAX_SPEED_MS) {
            return false;
        }
        distanceM += step;
        last = p;
        window.add(new double[] {p.timeMs(), distanceM});
        trimWindow(p.timeMs());
        if (zone.contains(currentPaceSecPerKm())) {
            zoneTwoMs += dt;
            zoneTwoM += step;
        }
        return true;
    }

    /** Pauses the session at {@code nowMs}, banking active time and clearing the GPS anchor. */
    public void pause(long nowMs) {
        if (segmentStartMs >= 0) {
            accumulatedActiveMs += Math.max(0, nowMs - segmentStartMs);
            segmentStartMs = -1;
        }
        last = null;
        window.clear();
    }

    /** Resumes a paused session at {@code nowMs}. */
    public void resume(long nowMs) {
        if (segmentStartMs < 0) {
            segmentStartMs = nowMs;
            last = null;
            window.clear();
        }
    }

    public boolean isPaused() {
        return segmentStartMs < 0;
    }

    public long createdMs() {
        return createdMs;
    }

    /** Drops samples that are no longer needed: keeps the newest sample at or before the window start. */
    private void trimWindow(long nowMs) {
        long windowStart = nowMs - PACE_WINDOW_MS;
        while (window.size() > 2) {
            double[] second = window.stream().skip(1).findFirst().orElseThrow();
            if (second[0] > windowStart) {
                break;
            }
            window.removeFirst();
        }
    }

    /** Accuracy of the latest received fix (accepted or not) in meters, NaN if none yet. */
    public float lastAccuracyM() {
        return lastAccuracyM;
    }

    public boolean hasFix() {
        return last != null;
    }

    public double distanceMeters() {
        return distanceM;
    }

    public long elapsedMs(long nowMs) {
        if (segmentStartMs < 0) {
            return accumulatedActiveMs;
        }
        return accumulatedActiveMs + Math.max(0, nowMs - segmentStartMs);
    }

    /** Pace over the last ~15 seconds in sec/km, or NaN when not enough movement. */
    public double currentPaceSecPerKm() {
        double[] first = window.peekFirst();
        double[] end = window.peekLast();
        if (first == null || end == null) {
            return Double.NaN;
        }
        double meters = end[1] - first[1];
        if (meters < MIN_WINDOW_M) {
            return Double.NaN;
        }
        return ((end[0] - first[0]) / 1000.0) / (meters / 1000.0);
    }

    /** Whole-workout average pace in sec/km, or NaN before any distance. */
    public double averagePaceSecPerKm(long nowMs) {
        if (distanceM <= 0) {
            return Double.NaN;
        }
        return (elapsedMs(nowMs) / 1000.0) / (distanceM / 1000.0);
    }

    public long zoneTwoMs() {
        return zoneTwoMs;
    }

    public double zoneTwoMeters() {
        return zoneTwoM;
    }

    /** Share of elapsed time spent inside Zone 2, 0..100. */
    public int zoneTwoPercent(long nowMs) {
        long elapsed = elapsedMs(nowMs);
        return elapsed <= 0 ? 0 : (int) Math.min(100, Math.round(zoneTwoMs * 100.0 / elapsed));
    }

    /**
     * Serializes the full state so a killed or stopped workout can be resumed.
     * Format: {@code v2;created;accumMs;segStart;distance;zoneMs;zoneM;lastAcc;lastPoint|-;t:d,t:d,...}
     */
    public String serialize() {
        StringBuilder samples = new StringBuilder();
        for (double[] s : window) {
            if (samples.length() > 0) {
                samples.append(',');
            }
            samples.append(s[0]).append(':').append(s[1]);
        }
        String lastText = last == null
                ? "-"
                : last.timeMs() + "," + last.latitude() + "," + last.longitude() + "," + last.accuracyM();
        return String.join(";", "v2", String.valueOf(createdMs), String.valueOf(accumulatedActiveMs),
                String.valueOf(segmentStartMs), String.valueOf(distanceM),
                String.valueOf(zoneTwoMs), String.valueOf(zoneTwoM), String.valueOf(lastAccuracyM),
                lastText, samples.toString());
    }

    /** Restores a session produced by {@link #serialize()} (supports v1 and v2). */
    public static WorkoutSession deserialize(String text, ZoneTwo zone) {
        try {
            String[] f = text.split(";", -1);
            if (f.length == 8 && "v1".equals(f[0])) {
                return deserializeV1(f, zone);
            }
            if (f.length != 10 || !"v2".equals(f[0])) {
                throw new IllegalArgumentException("Unknown session format");
            }
            WorkoutSession s = new WorkoutSession(zone, Long.parseLong(f[1]));
            s.accumulatedActiveMs = Long.parseLong(f[2]);
            s.segmentStartMs = Long.parseLong(f[3]);
            s.distanceM = Double.parseDouble(f[4]);
            s.zoneTwoMs = Long.parseLong(f[5]);
            s.zoneTwoM = Double.parseDouble(f[6]);
            s.lastAccuracyM = Float.parseFloat(f[7]);
            parseLastAndWindow(s, f[8], f[9]);
            return s;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Corrupt saved session", e);
        }
    }

    private static WorkoutSession deserializeV1(String[] f, ZoneTwo zone) {
        WorkoutSession s = new WorkoutSession(zone, Long.parseLong(f[1]));
        s.distanceM = Double.parseDouble(f[2]);
        s.zoneTwoMs = Long.parseLong(f[3]);
        s.zoneTwoM = Double.parseDouble(f[4]);
        s.lastAccuracyM = Float.parseFloat(f[5]);
        parseLastAndWindow(s, f[6], f[7]);
        return s;
    }

    private static void parseLastAndWindow(WorkoutSession s, String lastField, String windowField) {
        if (!"-".equals(lastField)) {
            String[] p = lastField.split(",");
            s.last = new TrackPoint(Long.parseLong(p[0]), Double.parseDouble(p[1]),
                    Double.parseDouble(p[2]), Float.parseFloat(p[3]));
        }
        if (!windowField.isEmpty()) {
            for (String sample : windowField.split(",")) {
                String[] td = sample.split(":");
                s.window.add(new double[] {Double.parseDouble(td[0]), Double.parseDouble(td[1])});
            }
        }
    }

    public ZoneTwo zone() {
        return zone;
    }
}
