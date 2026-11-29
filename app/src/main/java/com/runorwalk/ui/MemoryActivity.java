package com.runorwalk.ui;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.runorwalk.R;
import com.runorwalk.calc.ExerciseHistory.SavedExercise;
import com.runorwalk.calc.PaceFormat;
import com.runorwalk.calc.WorkoutSession;
import com.runorwalk.calc.ZoneTwo;
import com.runorwalk.track.SessionStore;
import com.runorwalk.track.TrackingService;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lists the last 5 executed exercises so the user can continue any of them after a stop or OS kill. */
public final class MemoryActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 2;

    private LinearLayout container;
    private String pendingSerialized;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_memory);
        container = findViewById(R.id.historyContainer);
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderHistory();
    }

    private void renderHistory() {
        container.removeAllViews();
        List<SavedExercise> items = SessionStore.loadHistory(this);
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.memory_empty);
            empty.setTextColor(0xFF888888);
            empty.setTextSize(16f);
            container.addView(empty);
            return;
        }

        ZoneTwo zone = ZoneSettings.load(this);
        SimpleDateFormat fmt = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US);
        for (SavedExercise item : items) {
            WorkoutSession session;
            try {
                session = WorkoutSession.deserialize(item.serializedState(), zone);
            } catch (IllegalArgumentException e) {
                continue;
            }
            addExerciseCard(item, session, fmt);
        }
    }

    private void addExerciseCard(SavedExercise item, WorkoutSession session, SimpleDateFormat fmt) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(0xFF1E1E1E);
        card.setPadding(32, 24, 32, 24);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 24;
        card.setLayoutParams(lp);

        long refMs = item.updatedAtMs();
        TextView header = new TextView(this);
        header.setText(fmt.format(new Date(item.id())));
        header.setTextColor(0xFF888888);
        header.setTextSize(13f);
        card.addView(header);

        TextView main = new TextView(this);
        main.setText(String.format(Locale.US, "%s km  ·  %s  ·  Avg %s /km",
                PaceFormat.formatKm(session.distanceMeters()),
                PaceFormat.formatDuration(session.elapsedMs(refMs)),
                PaceFormat.formatPace(session.averagePaceSecPerKm(refMs))));
        main.setTextColor(0xFFFFFFFF);
        main.setTextSize(18f);
        card.addView(main);

        TextView z2 = new TextView(this);
        z2.setText("Zone 2: " + getString(R.string.zone_two_value,
                PaceFormat.formatDuration(session.zoneTwoMs()),
                PaceFormat.formatKm(session.zoneTwoMeters()),
                session.zoneTwoPercent(refMs)));
        z2.setTextColor(0xFF4FC3F7);
        z2.setTextSize(14f);
        card.addView(z2);

        Button btn = new Button(this);
        btn.setText(R.string.memory_continue);
        btn.setOnClickListener(v -> continueExercise(item.serializedState()));
        card.addView(btn);

        container.addView(card);
    }

    private void continueExercise(String serializedState) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            launchContinue(serializedState);
        } else {
            pendingSerialized = serializedState;
            String[] perms = Build.VERSION.SDK_INT >= 33
                    ? new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}
                    : new String[] {Manifest.permission.ACCESS_FINE_LOCATION};
            requestPermissions(perms, REQUEST_PERMISSIONS);
        }
    }

    private void launchContinue(String serializedState) {
        Intent service = new Intent(this, TrackingService.class)
                .setAction(TrackingService.ACTION_CONTINUE)
                .putExtra(TrackingService.EXTRA_SESSION_STATE, serializedState);
        startForegroundService(service);

        Intent main = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(main);
        finish();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSIONS
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                && pendingSerialized != null) {
            String state = pendingSerialized;
            pendingSerialized = null;
            launchContinue(state);
        }
    }
}
