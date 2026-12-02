package com.runorwalk.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;

import com.runorwalk.R;

/** Simple menu screen housing Z2 pace settings, Memory, and Voice cues toggle. */
public final class MenuActivity extends Activity {
    private Button voiceToggleButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_menu);
        voiceToggleButton = findViewById(R.id.voiceToggleButton);

        findViewById(R.id.z2ConfigButton)
                .setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.memoryButton)
                .setOnClickListener(v -> startActivity(new Intent(this, MemoryActivity.class)));
        voiceToggleButton.setOnClickListener(v -> toggleVoice());
        findViewById(R.id.backButton).setOnClickListener(v -> finish());
        renderVoiceLabel();
    }

    private void toggleVoice() {
        ZoneSettings.setVoiceEnabled(this, !ZoneSettings.isVoiceEnabled(this));
        renderVoiceLabel();
    }

    private void renderVoiceLabel() {
        voiceToggleButton.setText(
                ZoneSettings.isVoiceEnabled(this) ? R.string.voice_cues_on : R.string.voice_cues_off
        );
    }
}
