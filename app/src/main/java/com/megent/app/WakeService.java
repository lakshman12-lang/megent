package com.megent.app;

import android.app.*;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.speech.*;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Listens for "Hey Megent" while the app is not on screen, then opens Megent. */
public class WakeService extends Service {
    private static final Pattern WAKE = Pattern.compile(
        "\\b(hey|hi|hay|ay|a|hey,|he|hello|ok|okay)[\\s,]*(me ?gent|me ?gen|me ?jent|mi ?gent|megan|meghan|magent|ma ?gent|meg ?agent|mega ?nt|mega ?n|me ?kent|my ?gent|my ?jent|agent|magnet|mag ?net|megh ?ent|mejent|maygent|meygent)\\w*", Pattern.CASE_INSENSITIVE);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private boolean hearing;
    private long startedAt;
    private final Runnable loop = new Runnable() {
        @Override public void run() {
            if (MainActivity.visible || OverlayAssistant.active || sleepNow()) stopListening();
            else {
                // watchdog: if a round got stuck without any callback, throw it away and start fresh
                if (hearing && SystemClock.uptimeMillis() - startedAt > 12000) stopListening();
                listen();
            }
            handler.postDelayed(this, sleepNow() ? 4000 : 1000);
        }
    };

    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("quiet", "Megent is listening", NotificationManager.IMPORTANCE_LOW));
        nm.createNotificationChannel(new NotificationChannel("wake", "Megent wake-up", NotificationManager.IMPORTANCE_HIGH));
        Notification n = new Notification.Builder(this, "quiet").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Megent is listening for \"Hey Megent\"").setOngoing(true).build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        handler.removeCallbacks(loop);
        handler.post(loop);
        return START_STICKY;
    }

    /** Battery saver: when the screen is off and the phone is not charging, rest instead of listening. */
    private boolean sleepNow() {
        if (!getSharedPreferences("megent", MODE_PRIVATE).getBoolean("saver", true)) return false;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null || pm.isInteractive()) return false;
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int plugged = b == null ? 0 : b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        return plugged == 0;
    }

    private void stopListening() {
        hearing = false;
        if (recognizer != null) { recognizer.destroy(); recognizer = null; }
    }

    private void listen() {
        if (hearing || !SpeechRecognizer.isRecognitionAvailable(this)) return;
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onResults(Bundle r) {
                    hearing = false;
                    startedAt = 0;
                    ArrayList<String> w = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (w == null || w.isEmpty()) return;
                    for (String heard : w) { // far-away voices are often misheard, so check every guess
                        Matcher m = WAKE.matcher(heard);
                        if (m.find()) { open(heard.substring(m.end()).replaceFirst("^[\\s,.!?]+", "").trim()); break; }
                    }
                }
                @Override public void onError(int e) { stopListening(); }
                @Override public void onReadyForSpeech(Bundle b) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onPartialResults(Bundle b) {
                    ArrayList<String> w = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (w == null) return;
                    for (String heard : w) { // react as soon as the wake word is heard, without waiting for you to stop talking
                        Matcher m = WAKE.matcher(heard);
                        if (m.find() && heard.substring(m.end()).trim().isEmpty()) { stopListening(); open(""); return; }
                    }
                }
                @Override public void onEvent(int t, Bundle b) { }
            });
        }
        hearing = true;
        startedAt = SystemClock.uptimeMillis();
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L));
    }

    private void open(String command) {
        if (OverlayAssistant.canShow(this)) { OverlayAssistant.get(this).show(command); beep(); return; }
        beep();
        openApp(command);
    }

    private void beep() {
        try { // a short "I heard you" beep
            android.media.ToneGenerator tg = new android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 100);
            tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP2, 250);
            handler.postDelayed(tg::release, 600);
        } catch (Exception ignored) { }
    }

    private void openApp(String command) {
        Intent i = new Intent(this, MainActivity.class).putExtra("command", command)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, "wake").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Megent").setContentText("Yes? Tap to talk").setContentIntent(pi)
            .setFullScreenIntent(pi, true).setAutoCancel(true).build();
        getSystemService(NotificationManager.class).notify(2, n);
        try { startActivity(i); } catch (Exception ignored) { /* the notification opens it instead */ }
    }

    @Override public void onDestroy() { handler.removeCallbacks(loop); stopListening(); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
