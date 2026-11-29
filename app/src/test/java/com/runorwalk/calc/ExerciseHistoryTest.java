package com.runorwalk.calc;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.runorwalk.calc.ExerciseHistory.SavedExercise;

import org.junit.Test;

import java.util.List;

public class ExerciseHistoryTest {
    @Test
    public void keepsAtMostFiveNewestExercises() {
        List<SavedExercise> list = List.of();
        for (int i = 1; i <= 7; i++) {
            list = ExerciseHistory.upsert(list, i * 100L, i * 1000L, "state-" + i);
        }
        assertEquals(5, list.size());
        assertEquals(700L, list.get(0).id());
        assertEquals(300L, list.get(4).id());
    }

    @Test
    public void updatingExistingExerciseMovesItToTopWithoutDuplicating() {
        List<SavedExercise> list = List.of();
        list = ExerciseHistory.upsert(list, 1L, 1000L, "s1");
        list = ExerciseHistory.upsert(list, 2L, 2000L, "s2");
        list = ExerciseHistory.upsert(list, 3L, 3000L, "s3");

        list = ExerciseHistory.upsert(list, 1L, 4000L, "s1-continued");
        assertEquals(3, list.size());
        assertEquals(1L, list.get(0).id());
        assertEquals("s1-continued", list.get(0).serializedState());
    }

    @Test
    public void roundTripsSerializedHistory() {
        WorkoutSession s = new WorkoutSession(ZoneTwo.DEFAULT, 12345L);
        List<SavedExercise> list = ExerciseHistory.upsert(List.of(), s.createdMs(), 20000L, s.serialize());
        List<SavedExercise> restored = ExerciseHistory.deserializeList(ExerciseHistory.serializeList(list));
        assertEquals(1, restored.size());
        assertEquals(12345L, restored.get(0).id());
        assertEquals(20000L, restored.get(0).updatedAtMs());
        WorkoutSession parsed = WorkoutSession.deserialize(restored.get(0).serializedState(), ZoneTwo.DEFAULT);
        assertEquals(12345L, parsed.createdMs());
    }

    @Test
    public void emptyOrMalformedHistoryReturnsEmpty() {
        assertTrue(ExerciseHistory.deserializeList(null).isEmpty());
        assertTrue(ExerciseHistory.deserializeList("").isEmpty());
        assertTrue(ExerciseHistory.deserializeList("bad|line").isEmpty());
    }
}
