package com.runorwalk.calc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java list of finished workouts stored in Memory, sorted newest-first.
 * Unlimited size, with a warning threshold above 10 exercises for fast app performance.
 */
public final class ExerciseHistory {
    public static final int PERFORMANCE_WARNING_THRESHOLD = 10;

    public record SavedExercise(long id, long updatedAtMs, String serializedState) {
    }

    private ExerciseHistory() {
    }

    /** Inserts or updates the exercise with {@code id}, sorted newest-first. */
    public static List<SavedExercise> upsert(
            List<SavedExercise> current,
            long id,
            long updatedAtMs,
            String serializedState
    ) {
        List<SavedExercise> next = new ArrayList<>();
        next.add(new SavedExercise(id, updatedAtMs, serializedState));
        for (SavedExercise item : current) {
            if (item.id() != id) {
                next.add(item);
            }
        }
        next.sort(Comparator.comparingLong(SavedExercise::updatedAtMs).reversed());
        return List.copyOf(next);
    }

    /** Returns a copy of {@code current} without the exercise matching {@code id}. */
    public static List<SavedExercise> delete(List<SavedExercise> current, long id) {
        List<SavedExercise> next = new ArrayList<>();
        for (SavedExercise item : current) {
            if (item.id() != id) {
                next.add(item);
            }
        }
        return List.copyOf(next);
    }

    /** True when the list has more than {@link #PERFORMANCE_WARNING_THRESHOLD} (10) exercises. */
    public static boolean shouldWarnTooMany(List<SavedExercise> items) {
        return items != null && items.size() > PERFORMANCE_WARNING_THRESHOLD;
    }

    /** Keeps only the newest {@link #PERFORMANCE_WARNING_THRESHOLD} (10) exercises. */
    public static List<SavedExercise> trimToNewestTen(List<SavedExercise> items) {
        if (items == null || items.size() <= PERFORMANCE_WARNING_THRESHOLD) {
            return items == null ? List.of() : List.copyOf(items);
        }
        List<SavedExercise> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparingLong(SavedExercise::updatedAtMs).reversed());
        return List.copyOf(sorted.subList(0, PERFORMANCE_WARNING_THRESHOLD));
    }

    public static String serializeList(List<SavedExercise> items) {
        StringBuilder sb = new StringBuilder();
        for (SavedExercise item : items) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(item.id()).append('|').append(item.updatedAtMs()).append('|').append(item.serializedState());
        }
        return sb.toString();
    }

    public static List<SavedExercise> deserializeList(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<SavedExercise> list = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] parts = line.split("\\|", 3);
            if (parts.length != 3) {
                continue;
            }
            try {
                list.add(new SavedExercise(Long.parseLong(parts[0]), Long.parseLong(parts[1]), parts[2]));
            } catch (NumberFormatException ignored) {
            }
        }
        list.sort(Comparator.comparingLong(SavedExercise::updatedAtMs).reversed());
        return List.copyOf(list);
    }
}
