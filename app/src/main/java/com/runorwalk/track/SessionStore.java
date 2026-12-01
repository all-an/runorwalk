package com.runorwalk.track;

import android.content.Context;
import android.content.SharedPreferences;

import com.runorwalk.calc.ExerciseHistory;
import com.runorwalk.calc.ExerciseHistory.SavedExercise;
import com.runorwalk.calc.WorkoutSession;
import com.runorwalk.calc.ZoneTwo;

import java.util.List;

/**
 * Persists the active running workout (auto-resume after OS kill), a paused workout awaiting
 * CONTINUE or FINISH, and the Memory list of finished exercises.
 */
public final class SessionStore {
    private static final String PREFS = "session";
    private static final String KEY_ACTIVE = "state";
    private static final String KEY_PAUSED = "paused";
    private static final String KEY_HISTORY = "history";

    private SessionStore() {
    }

    public static void save(Context context, WorkoutSession session) {
        prefs(context).edit()
                .putString(KEY_ACTIVE, session.serialize())
                .remove(KEY_PAUSED)
                .apply();
    }

    public static boolean exists(Context context) {
        return prefs(context).contains(KEY_ACTIVE);
    }

    /** Returns the active saved session, or null when none exists or it is corrupt. */
    public static WorkoutSession load(Context context, ZoneTwo zone) {
        String text = prefs(context).getString(KEY_ACTIVE, null);
        if (text == null) {
            return null;
        }
        try {
            return WorkoutSession.deserialize(text, zone);
        } catch (IllegalArgumentException e) {
            clear(context);
            return null;
        }
    }

    public static void clear(Context context) {
        prefs(context).edit().remove(KEY_ACTIVE).apply();
    }

    public static void savePaused(Context context, WorkoutSession session) {
        prefs(context).edit()
                .putString(KEY_PAUSED, session.serialize())
                .remove(KEY_ACTIVE)
                .apply();
    }

    public static WorkoutSession loadPaused(Context context, ZoneTwo zone) {
        String text = prefs(context).getString(KEY_PAUSED, null);
        if (text == null) {
            return null;
        }
        try {
            return WorkoutSession.deserialize(text, zone);
        } catch (IllegalArgumentException e) {
            clearPaused(context);
            return null;
        }
    }

    public static void clearPaused(Context context) {
        prefs(context).edit().remove(KEY_PAUSED).apply();
    }

    /** Upserts this finished workout into the Memory list. */
    public static void saveToHistory(Context context, WorkoutSession session) {
        List<SavedExercise> updated = ExerciseHistory.upsert(
                loadHistory(context),
                session.createdMs(),
                System.currentTimeMillis(),
                session.serialize()
        );
        prefs(context).edit().putString(KEY_HISTORY, ExerciseHistory.serializeList(updated)).apply();
    }

    public static List<SavedExercise> loadHistory(Context context) {
        return ExerciseHistory.deserializeList(prefs(context).getString(KEY_HISTORY, null));
    }

    public static void deleteFromHistory(Context context, long id) {
        List<SavedExercise> updated = ExerciseHistory.delete(loadHistory(context), id);
        prefs(context).edit().putString(KEY_HISTORY, ExerciseHistory.serializeList(updated)).apply();
    }

    public static void trimHistoryToTen(Context context) {
        List<SavedExercise> trimmed = ExerciseHistory.trimToNewestTen(loadHistory(context));
        prefs(context).edit().putString(KEY_HISTORY, ExerciseHistory.serializeList(trimmed)).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
