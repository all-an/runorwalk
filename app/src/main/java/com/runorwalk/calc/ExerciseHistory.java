package com.runorwalk.calc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure-Java ring buffer of the last 5 executed workouts so a user can continue any recent
 * exercise even if the OS killed the app for low memory.
 */
public final class ExerciseHistory {
    public static final int MAX_EXERCISES = 5;

    public record SavedExercise(long id, long updatedAtMs, String serializedState) {
    }

    private ExerciseHistory() {
    }

    /** Inserts or updates the exercise with {@code id}, sorts newest-first, and keeps at most 5. */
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
        if (next.size() > MAX_EXERCISES) {
            return List.copyOf(next.subList(0, MAX_EXERCISES));
        }
        return List.copyOf(next);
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
        return list.size() > MAX_EXERCISES ? List.copyOf(list.subList(0, MAX_EXERCISES)) : List.copyOf(list);
    }
}
