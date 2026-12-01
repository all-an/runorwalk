package com.runorwalk.track;

import com.runorwalk.calc.WorkoutSession;

/** In-process holder of the active workout, shared by the service (writer) and the UI (reader). */
public final class SessionHolder {
    private static volatile WorkoutSession session;
    private static volatile boolean running;
    private static volatile Runnable listener;

    private SessionHolder() {
    }

    public static WorkoutSession session() {
        return session;
    }

    public static boolean isRunning() {
        return running;
    }

    public static void setListener(Runnable onChange) {
        listener = onChange;
    }

    public static void start(WorkoutSession newSession) {
        session = newSession;
        running = true;
        notifyListener();
    }

    public static void setPaused(WorkoutSession pausedSession) {
        session = pausedSession;
        running = false;
        notifyListener();
    }

    public static void stop() {
        running = false;
        notifyListener();
    }

    public static void clear() {
        session = null;
        running = false;
        notifyListener();
    }

    private static void notifyListener() {
        Runnable l = listener;
        if (l != null) {
            l.run();
        }
    }
}
