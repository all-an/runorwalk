package com.runorwalk.track;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.IBinder;
import android.os.PowerManager;

import com.runorwalk.R;
import com.runorwalk.calc.TrackPoint;
import com.runorwalk.calc.WorkoutSession;
import com.runorwalk.calc.ZoneCueTracker;
import com.runorwalk.calc.ZoneTwo;
import com.runorwalk.ui.MainActivity;
import com.runorwalk.ui.ZoneSettings;

/**
 * Foreground service that keeps GPS running while the screen is off. The workout is saved on every
 * accepted fix (both active state and last-5 history) and the service is sticky.
 */
public final class TrackingService extends Service {
    public static final String ACTION_START = "com.runorwalk.START";
    public static final String ACTION_RESUME = "com.runorwalk.RESUME";
    public static final String ACTION_CONTINUE = "com.runorwalk.CONTINUE";
    public static final String ACTION_STOP = "com.runorwalk.STOP";
    public static final String ACTION_TEST_VOICE = "com.runorwalk.TEST_VOICE";
    public static final String EXTRA_SESSION_STATE = "session_state";
    private static final String CHANNEL_ID = "tracking";
    private static final int NOTIFICATION_ID = 1;

    private LocationManager locationManager;
    private PowerManager.WakeLock wakeLock;
    private VoiceCoach voiceCoach;
    private ZoneCueTracker cueTracker;
    private final LocationListener listener = this::onLocation;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopTracking();
            return START_NOT_STICKY;
        }
        if (ACTION_TEST_VOICE.equals(action)) {
            if (voiceCoach != null) {
                voiceCoach.speakTestSequence(
                        ZoneCueTracker.CUE_IN_ZONE_2,
                        ZoneCueTracker.CUE_TOO_FAST,
                        ZoneCueTracker.CUE_TOO_SLOW
                );
            }
            return SessionHolder.isRunning() ? START_STICKY : START_NOT_STICKY;
        }
        if (!startTracking(action, intent)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @SuppressWarnings("MissingPermission")
    private boolean startTracking(String action, Intent intent) {
        startForeground(NOTIFICATION_ID, buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        if (SessionHolder.isRunning()) {
            return true;
        }
        WorkoutSession session = resolveSession(action, intent);
        if (session == null) {
            return false;
        }
        SessionHolder.start(session);
        SessionStore.save(this, session);
        initVoice(session.zone());
        acquireWakeLock();
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
        try {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener);
        } catch (SecurityException e) {
            stopTracking();
            return false;
        }
        return true;
    }

    private WorkoutSession resolveSession(String action, Intent intent) {
        ZoneTwo zone = ZoneSettings.load(this);
        long now = System.currentTimeMillis();
        if (ACTION_START.equals(action)) {
            SessionStore.clear(this);
            return new WorkoutSession(zone, now);
        }
        if (ACTION_CONTINUE.equals(action)) {
            String extra = intent != null ? intent.getStringExtra(EXTRA_SESSION_STATE) : null;
            WorkoutSession session = extra != null
                    ? WorkoutSession.deserialize(extra, zone)
                    : SessionHolder.session();
            if (session == null) {
                session = SessionStore.load(this, zone);
            }
            if (session == null) {
                return null;
            }
            if (session.isPaused()) {
                session.resume(now);
            }
            return session;
        }
        // ACTION_RESUME or system restart (null intent)
        WorkoutSession active = SessionStore.load(this, zone);
        if (active != null && active.isPaused()) {
            active.resume(now);
        }
        return active;
    }

    private void initVoice(ZoneTwo zone) {
        shutdownVoice();
        if (ZoneSettings.isVoiceEnabled(this)) {
            cueTracker = new ZoneCueTracker(zone);
            voiceCoach = new VoiceCoach(this);
        }
    }

    private void shutdownVoice() {
        cueTracker = null;
        if (voiceCoach != null) {
            voiceCoach.shutdown();
            voiceCoach = null;
        }
    }

    private void onLocation(Location location) {
        WorkoutSession session = SessionHolder.session();
        long now = System.currentTimeMillis();
        if (session != null && SessionHolder.isRunning()
                && session.onPoint(new TrackPoint(now,
                        location.getLatitude(), location.getLongitude(), location.getAccuracy()))) {
            SessionStore.save(this, session);
            if (cueTracker != null && voiceCoach != null && ZoneSettings.isVoiceEnabled(this)) {
                String cue = cueTracker.onPace(session.currentPaceSecPerKm(), now);
                if (cue != null) {
                    voiceCoach.speak(cue);
                }
            }
        }
    }

    private void stopTracking() {
        if (locationManager != null) {
            locationManager.removeUpdates(listener);
        }
        shutdownVoice();
        releaseWakeLock();
        WorkoutSession session = SessionHolder.session();
        if (session != null) {
            session.pause(System.currentTimeMillis());
            SessionStore.savePaused(this, session);
        } else {
            SessionStore.clear(this);
        }
        SessionHolder.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void acquireWakeLock() {
        PowerManager pm = getSystemService(PowerManager.class);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "runorwalk:tracking");
        wakeLock.acquire(6 * 60 * 60 * 1000L);
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        wakeLock = null;
    }

    private Notification buildNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL_ID, getString(R.string.notification_channel), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_text))
                .setContentIntent(open)
                .setOngoing(true)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    @Override
    public void onDestroy() {
        if (locationManager != null) {
            locationManager.removeUpdates(listener);
        }
        shutdownVoice();
        releaseWakeLock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
