package com.megent.app;

import android.content.Intent;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/** Required by Android for an assistant app. Megent listens with the phone's own recognizer, so this one does nothing. */
public class MegentRecognizer extends RecognitionService {
    @Override protected void onStartListening(Intent intent, Callback callback) {
        try { callback.error(SpeechRecognizer.ERROR_CLIENT); } catch (Exception ignored) { }
    }
    @Override protected void onCancel(Callback callback) { }
    @Override protected void onStopListening(Callback callback) { }
}
