package com.runorwalk.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import com.runorwalk.R;
import com.runorwalk.calc.ExerciseHistory;
import com.runorwalk.calc.PaceFormat;
import com.runorwalk.calc.WorkoutSession;
import com.runorwalk.track.SessionHolder;
import com.runorwalk.track.SessionStore;
import com.runorwalk.track.TrackingService;

/** Single screen: distance, time, pace and Zone 2 amount. No map. */
public final class MainActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 1;
    private static final long REFRESH_MS = 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;

    private TextView distanceView;
    private TextView timeView;
    private TextView paceView;
    private TextView avgPaceView;
    private TextView zoneView;
    private TextView statusView;
    private Button testVoiceButton;
    private Button continueButton;
    private Button toggleButton;
    private String pendingAction;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        distanceView = findViewById(R.id.distance);
        timeView = findViewById(R.id.time);
        paceView = findViewById(R.id.pace);
        avgPaceView = findViewById(R.id.avgPace);
        zoneView = findViewById(R.id.zoneTwo);
        statusView = findViewById(R.id.status);
        testVoiceButton = findViewById(R.id.testVoiceButton);
        continueButton = findViewById(R.id.continueButton);
        toggleButton = findViewById(R.id.toggleButton);

        testVoiceButton.setOnClickListener(v -> startService(serviceIntent(TrackingService.ACTION_TEST_VOICE)));
        continueButton.setOnClickListener(v -> onContinue());
        toggleButton.setOnClickListener(v -> onToggle());
        findViewById(R.id.menuButton)
                .setOnClickListener(v -> startActivity(new Intent(this, MenuActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        SessionHolder.setListener(() -> handler.post(this::refresh));
        // The process may have been killed mid-workout: resume from the saved active state.
        if (!SessionHolder.isRunning() && SessionStore.exists(this) && hasLocationPermission()) {
            startForegroundService(serviceIntent(TrackingService.ACTION_RESUME));
        } else if (SessionHolder.session() == null) {
            // Restore a paused workout awaiting CONTINUE or FINISH across app restarts.
            WorkoutSession paused = SessionStore.loadPaused(this, ZoneSettings.load(this));
            if (paused != null) {
                SessionHolder.setPaused(paused);
            }
        }
        refresh();
    }

    @Override
    protected void onPause() {
        SessionHolder.setListener(null);
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    private void onToggle() {
        if (SessionHolder.isRunning()) {
            startService(serviceIntent(TrackingService.ACTION_STOP));
            handler.postDelayed(this::refresh, 100);
        } else if (SessionHolder.session() != null) {
            finishWorkout();
        } else {
            launchWithPermission(TrackingService.ACTION_START);
        }
    }

    private void finishWorkout() {
        WorkoutSession session = SessionHolder.session();
        if (session == null) {
            return;
        }
        if (!session.isPaused()) {
            session.pause(System.currentTimeMillis());
        }
        SessionStore.saveToHistory(this, session);
        SessionStore.clearPaused(this);
        SessionStore.clear(this);
        SessionHolder.clear();
        resetDisplay();
        statusView.setText(R.string.status_saved);
        var history = SessionStore.loadHistory(this);
        if (ExerciseHistory.shouldWarnTooMany(history)) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.memory_too_many_title)
                    .setMessage(getString(R.string.memory_too_many_message, history.size()))
                    .setPositiveButton(R.string.memory_open,
                            (d, w) -> startActivity(new Intent(this, MemoryActivity.class)))
                    .setNegativeButton(R.string.ok, null)
                    .show();
        }
    }

    private void resetDisplay() {
        distanceView.setText("0.00");
        timeView.setText("00:00");
        paceView.setText(PaceFormat.NO_PACE);
        avgPaceView.setText(PaceFormat.NO_PACE);
        zoneView.setText(getString(R.string.zone_two_value, "00:00", "0.00", 0));
    }

    private void onContinue() {
        if (!SessionHolder.isRunning() && SessionHolder.session() != null) {
            launchWithPermission(TrackingService.ACTION_CONTINUE);
        }
    }

    private void launchWithPermission(String action) {
        if (hasLocationPermission()) {
            startTracking(action);
        } else {
            pendingAction = action;
            requestPermissions(permissionsNeeded(), REQUEST_PERMISSIONS);
        }
    }

    private void startTracking(String action) {
        startForegroundService(serviceIntent(action));
        handler.postDelayed(this::refresh, 200);
        requestBatteryExemption();
    }

    /** Asks once per start for exemption from battery optimization so the system doesn't kill tracking. */
    private void requestBatteryExemption() {
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private Intent serviceIntent(String action) {
        return new Intent(this, TrackingService.class).setAction(action);
    }

    private boolean hasLocationPermission() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private String[] permissionsNeeded() {
        return Build.VERSION.SDK_INT >= 33
                ? new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}
                : new String[] {Manifest.permission.ACCESS_FINE_LOCATION};
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSIONS && hasLocationPermission()) {
            String action = pendingAction != null ? pendingAction : TrackingService.ACTION_START;
            pendingAction = null;
            startTracking(action);
        } else {
            pendingAction = null;
            statusView.setText(R.string.status_permission);
        }
    }

    private void refresh() {
        handler.removeCallbacks(refresh);
        WorkoutSession session = SessionHolder.session();
        boolean running = SessionHolder.isRunning();
        if (running) {
            toggleButton.setText(R.string.stop);
            continueButton.setVisibility(View.GONE);
            testVoiceButton.setVisibility(View.VISIBLE);
        } else if (session != null) {
            toggleButton.setText(R.string.finish);
            continueButton.setVisibility(View.VISIBLE);
            testVoiceButton.setVisibility(View.GONE);
        } else {
            toggleButton.setText(R.string.start);
            continueButton.setVisibility(View.GONE);
            testVoiceButton.setVisibility(View.GONE);
        }
        if (session != null) {
            render(session, running);
        } else {
            resetDisplay();
            statusView.setText(R.string.status_idle);
        }
        if (running) {
            handler.postDelayed(refresh, REFRESH_MS);
        }
    }

    private String statusText(WorkoutSession session, boolean running) {
        if (!running) {
            return getString(R.string.status_paused);
        }
        if (session.hasFix()) {
            return getString(R.string.status_tracking);
        }
        float accuracy = session.lastAccuracyM();
        return Float.isNaN(accuracy)
                ? getString(R.string.status_waiting_gps)
                : getString(R.string.status_weak_gps, Math.round(accuracy));
    }

    private void render(WorkoutSession session, boolean running) {
        long now = System.currentTimeMillis();
        distanceView.setText(PaceFormat.formatKm(session.distanceMeters()));
        timeView.setText(PaceFormat.formatDuration(session.elapsedMs(now)));
        paceView.setText(PaceFormat.formatPace(session.currentPaceSecPerKm()));
        avgPaceView.setText(PaceFormat.formatPace(session.averagePaceSecPerKm(now)));
        zoneView.setText(getString(R.string.zone_two_value,
                PaceFormat.formatDuration(session.zoneTwoMs()),
                PaceFormat.formatKm(session.zoneTwoMeters()),
                session.zoneTwoPercent(now)));
        statusView.setText(statusText(session, running));
    }
}
