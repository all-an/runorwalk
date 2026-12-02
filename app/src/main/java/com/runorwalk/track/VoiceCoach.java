package com.runorwalk.track;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/**
 * Thin wrapper around Android's built-in TextToSpeech for Zone 2 voice cues.
 * Requests transient audio focus while speaking so music/podcast apps pause/silence and resume afterward.
 */
public final class VoiceCoach {
    private static final AudioAttributes SPEECH_ATTRS = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build();

    private final AudioManager audioManager;
    private final AudioFocusRequest focusRequest;
    private TextToSpeech tts;
    private volatile boolean ready;
    private volatile String finalUtteranceId;

    public VoiceCoach(Context context) {
        Context app = context.getApplicationContext();
        this.audioManager = app.getSystemService(AudioManager.class);
        this.focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(SPEECH_ATTRS)
                .setOnAudioFocusChangeListener(change -> { })
                .build();

        tts = new TextToSpeech(app, status -> {
            if (status == TextToSpeech.SUCCESS && tts != null) {
                tts.setAudioAttributes(SPEECH_ATTRS);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        if (utteranceId != null && utteranceId.equals(finalUtteranceId)) {
                            abandonFocus();
                        }
                    }

                    @Override
                    public void onError(String utteranceId) {
                        abandonFocus();
                    }

                    @Override
                    public void onStop(String utteranceId, boolean interrupted) {
                        if (!interrupted) {
                            abandonFocus();
                        }
                    }
                });
                int res = tts.setLanguage(Locale.US);
                ready = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });
    }

    public void speak(String message) {
        if (!ready || tts == null || message == null) {
            return;
        }
        requestFocus();
        finalUtteranceId = "zone2";
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, finalUtteranceId);
    }

    /** Temporary test helper: plays all 3 Zone 2 cues sequentially with short pauses. */
    public void speakTestSequence(String first, String second, String third) {
        if (!ready || tts == null) {
            return;
        }
        requestFocus();
        finalUtteranceId = "test3";
        tts.speak(first, TextToSpeech.QUEUE_FLUSH, null, "test1");
        tts.playSilentUtterance(450, TextToSpeech.QUEUE_ADD, "pause1");
        tts.speak(second, TextToSpeech.QUEUE_ADD, null, "test2");
        tts.playSilentUtterance(450, TextToSpeech.QUEUE_ADD, "pause2");
        tts.speak(third, TextToSpeech.QUEUE_ADD, null, finalUtteranceId);
    }

    public void shutdown() {
        ready = false;
        abandonFocus();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }

    private void requestFocus() {
        if (audioManager != null) {
            audioManager.requestAudioFocus(focusRequest);
        }
    }

    private void abandonFocus() {
        if (audioManager != null) {
            audioManager.abandonAudioFocusRequest(focusRequest);
        }
    }
}
