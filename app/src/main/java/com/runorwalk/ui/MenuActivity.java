package com.runorwalk.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.runorwalk.R;

/** Simple menu screen housing Z2 pace settings and Memory (last 5 exercises). */
public final class MenuActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_menu);
        findViewById(R.id.z2ConfigButton)
                .setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.memoryButton)
                .setOnClickListener(v -> startActivity(new Intent(this, MemoryActivity.class)));
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
    }
}
