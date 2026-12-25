package com.megent.app;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Scanner;
import java.util.regex.Pattern;

/** The small "Ask Megent" bar that appears over whatever app is open, with a glowing blue edge. */
public class OverlayAssistant {
    static volatile boolean active;
    private static OverlayAssistant instance;
    private static final Pattern COMMAND = Pattern.compile(
        "^(open|launch|call|dial|send|whatsapp|play|set|turn|navigate|directions|search|remind|alarm|timer|torch|flashlight|take|volume|next|previous|pause|stop|resume)\\b.*", Pattern.CASE_INSENSITIVE);
    private static final float[] SPEED_VALUES = {1.1f, 1.5f, 1.9f, 2.4f};

    private final Context ctx;
    private final SharedPreferences prefs;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final WindowManager wm;
    private WindowManager.LayoutParams lp;
    private FrameLayout root;
    private TextView answer;
    private EditText input;
    private View glow, glow2;
    private ObjectAnimator pulse;
    private SpeechRecognizer rec;
    private TextToSpeech tts;
    private boolean ttsReady;
    private String pendingImage, pendingText; // what was on the screen when "Ask from screen" was tapped
    private final Runnable autoClose = this::dismiss;

    private OverlayAssistant(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences("megent", Context.MODE_PRIVATE);
        wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    static synchronized OverlayAssistant get(Context c) {
        if (instance == null) instance = new OverlayAssistant(c);
        return instance;
    }

    static boolean canShow(Context c) { return Settings.canDrawOverlays(c); }

    static Intent permissionIntent(Context c) {
        return new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName()));
    }

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()); }

    private GradientDrawable shape(int color, int radius, boolean oval) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(oval ? GradientDrawable.OVAL : GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    private TextView label(String t, int sp) {
        TextView v = new TextView(ctx);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(0xFFFFFFFF);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    void show(String firstCommand) {
        h.post(() -> {
            try {
                if (!active) { build(); wm.addView(root, lp); active = true; startTts(); }
                if (firstCommand != null && !firstCommand.isEmpty()) { input.setText(firstCommand); ask(firstCommand); }
                else listen();
            } catch (Exception e) { active = false; }
        });
    }

    private void build() {
        root = new FrameLayout(ctx);
        root.setBackgroundColor(0x55000000);
        root.setOnClickListener(v -> dismiss());

        glow2 = new View(ctx);
        GradientDrawable g2 = new GradientDrawable();
        g2.setStroke(dp(16), 0x332FB4FF);
        g2.setCornerRadius(dp(36));
        glow2.setBackground(g2);
        root.addView(glow2, new FrameLayout.LayoutParams(-1, -1));
        glow = new View(ctx);
        GradientDrawable g1 = new GradientDrawable();
        g1.setStroke(dp(5), 0xFF2FB4FF);
        g1.setCornerRadius(dp(34));
        glow.setBackground(g1);
        root.addView(glow, new FrameLayout.LayoutParams(-1, -1));
        pulse = ObjectAnimator.ofFloat(glow, "alpha", 0.4f, 1f);
        pulse.setDuration(900);
        pulse.setRepeatCount(ObjectAnimator.INFINITE);
        pulse.setRepeatMode(ObjectAnimator.REVERSE);
        pulse.start();

        answer = label("", 17);
        answer.setGravity(Gravity.START);
        answer.setPadding(dp(18), dp(14), dp(18), dp(14));
        answer.setBackground(shape(0xEE141414, dp(22), false));
        answer.setMaxLines(12);
        answer.setVisibility(View.GONE);
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(-1, -2);
        alp.gravity = Gravity.BOTTOM;
        alp.setMargins(dp(16), 0, dp(16), dp(150));
        root.addView(answer, alp);

        TextView chip = label("\uD83D\uDCF7  Ask from screen", 15);
        chip.setPadding(dp(18), dp(10), dp(18), dp(10));
        chip.setBackground(shape(0xFF243B6B, dp(22), false));
        chip.setOnClickListener(v -> fromScreen(null));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-2, -2);
        clp.gravity = Gravity.BOTTOM | Gravity.START;
        clp.setMargins(dp(16), 0, 0, dp(96));
        root.addView(chip, clp);

        LinearLayout bar = new LinearLayout(ctx);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(shape(0xFF1B1B1B, dp(34), false));
        bar.setPadding(dp(14), dp(8), dp(8), dp(8));
        bar.setOnClickListener(v -> { });

        TextView plus = label("+", 28);
        plus.setPadding(dp(6), 0, dp(12), 0);
        plus.setOnClickListener(v -> openApp(""));
        bar.addView(plus);

        input = new EditText(ctx);
        input.setHint("Ask Megent");
        input.setHintTextColor(0xFF9AA4B2);
        input.setTextColor(0xFFFFFFFF);
        input.setBackground(null);
        input.setTextSize(18);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND);
        input.setOnTouchListener((v, e) -> { focusable(true); return false; });
        input.setOnEditorActionListener((v, a, e) -> { send(); return true; });
        bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));

        TextView mic = label("\uD83C\uDFA4", 22);
        mic.setPadding(dp(12), 0, dp(12), 0);
        mic.setOnClickListener(v -> listen());
        bar.addView(mic);

        TextView send = label("\u2191", 24);
        send.setBackground(shape(0xFF2255DD, 0, true));
        send.setOnClickListener(v -> send());
        bar.addView(send, new LinearLayout.LayoutParams(dp(48), dp(48)));

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2);
        blp.gravity = Gravity.BOTTOM;
        blp.setMargins(dp(14), 0, dp(14), dp(22));
        root.addView(bar, blp);

        lp = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
    }

    private void focusable(boolean on) {
        if (root == null || !active) return;
        if (on) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { }
    }

    private void startTts() {
        if (tts != null) return;
        tts = new TextToSpeech(ctx, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            ttsReady = true;
            tts.setPitch(1.4f);
            tts.setSpeechRate(SPEED_VALUES[Math.max(0, Math.min(SPEED_VALUES.length - 1, prefs.getInt("speed", 1)))]);
            int r = tts.setLanguage(new Locale("en", "IN"));
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.US);
        });
    }

    private void status(String t) {
        answer.setText(t);
        answer.setVisibility(View.VISIBLE);
        h.removeCallbacks(autoClose);
        h.postDelayed(autoClose, 45000);
    }

    private void listen() {
        if (!active) return;
        focusable(false);
        if (tts != null) tts.stop();
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            status("I need the microphone. Open Megent once and allow it.");
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { status("Voice typing isn't available on this phone."); return; }
        if (rec != null) { rec.destroy(); rec = null; }
        rec = SpeechRecognizer.createSpeechRecognizer(ctx);
        rec.setRecognitionListener(new RecognitionListener() {
            @Override public void onResults(Bundle r) {
                ArrayList<String> w = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (w == null || w.isEmpty()) { status("I didn't catch that. Tap the mic and try again."); return; }
                input.setText(w.get(0));
                ask(w.get(0));
            }
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> w = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (w != null && !w.isEmpty()) input.setText(w.get(0));
            }
            @Override public void onError(int e) { status("I didn't catch that. Tap the mic and try again."); }
            @Override public void onReadyForSpeech(Bundle b) { status("Listening..."); }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float v) { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, Bundle b) { }
        });
        int lang = Math.max(0, Math.min(MainActivity.LANGUAGE_CODES.length - 1, prefs.getInt("language", 0)));
        rec.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, MainActivity.LANGUAGE_CODES[lang]));
    }

    /** Takes a look at the screen (picture and text), then answers a question about it. */
    private void fromScreen(String thenAsk) {
        MegentAccessService svc = MegentAccessService.instance;
        if (svc == null) {
            status("To read your screen, turn on Megent in Accessibility settings. Opening it now.");
            try {
                ctx.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) { }
            return;
        }
        if (tts != null) tts.stop();
        focusable(false);
        root.setAlpha(0f); // hide Megent so it is not in the picture
        h.postDelayed(() -> {
            final String txt = svc.screenText();
            svc.shot(bmp -> h.post(() -> {
                if (root == null || !active) return;
                root.setAlpha(1f);
                pendingText = txt;
                pendingImage = bmp == null ? null : encode(bmp);
                if (pendingImage == null && txt.isEmpty()) { status("I couldn't read the screen. Try again."); return; }
                if (thenAsk != null) { input.setText(thenAsk); ask(thenAsk); }
                else { status("Got your screen. Ask your question."); listen(); }
            }));
        }, 400);
    }

    private static String encode(android.graphics.Bitmap b) {
        int max = 1280;
        float scale = Math.min(1f, (float) max / Math.max(b.getWidth(), b.getHeight()));
        android.graphics.Bitmap s = scale < 1f ? android.graphics.Bitmap.createScaledBitmap(b, Math.round(b.getWidth() * scale), Math.round(b.getHeight() * scale), true) : b;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        s.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, out);
        return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
    }

    private void send() {
        String t = input.getText().toString().trim();
        if (t.isEmpty()) { listen(); return; }
        focusable(false);
        ask(t);
    }

    private void openApp(String command) {
        Intent i = new Intent(ctx, MainActivity.class).putExtra("command", command)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try { ctx.startActivity(i); } catch (Exception ignored) { }
        dismiss();
    }

    private void ask(String text) {
        if (text.matches("(?is).*\\bnotifications?\\b.*")) {
            String a = MegentNotifService.answer(ctx);
            if (a == null) {
                status("To check notifications, allow Notification access for Megent. Opening it now.");
                try { ctx.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
            } else { status(a); speak(a); }
            return;
        }
        if (pendingImage == null && pendingText == null && text.matches("(?is).*\\b(my screen|the screen|this screen|on screen|screenshot|what am i looking at)\\b.*")) {
            fromScreen(text); // "what's on my screen" looks at the screen first
            return;
        }
        if (text.trim().matches("(?i)^(open|launch|start)\\b.*") && MegentNotifService.openFor(ctx, text.trim().replaceFirst("(?i)^(open|launch|start)\\s*", ""))) {
            dismiss(); // opened the app that has a waiting notification
            return;
        }
        boolean aboutScreen = pendingImage != null || pendingText != null;
        if (!aboutScreen && COMMAND.matcher(text.trim()).matches()) { openApp(text.trim()); return; } // phone actions are handled inside Megent
        String key = prefs.getString("key", "");
        status("Thinking...");
        new Thread(() -> {
            String out;
            try { out = key.isEmpty() ? keylessAnswer(text) : gemini(key, text); }
            catch (Exception e) { out = "Sorry, I couldn't answer. " + shortError(e); }
            String finalOut = out;
            h.post(() -> { if (!active) return; status(finalOut); speak(finalOut); });
        }).start();
    }

    private String keylessAnswer(String text) throws Exception {
        String rules = MainActivity.RULES + " Reply in under 40 words, like a quick spoken answer. Do not use mood tags. The time on the user's phone is " + new java.util.Date() + ".";
        JSONObject body = new JSONObject()
            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", rules))))
            .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", userParts(text))));
        return Keyless.chat(body);
    }

    private static String shortError(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.contains("API key")) return "Check your API key in Megent settings.";
        if (m.contains("503") || m.contains("429")) return "Google is busy. Try again in a minute.";
        return "Try again.";
    }

    private String gemini(String key, String text) throws Exception {
        int lang = Math.max(0, Math.min(MainActivity.LANGUAGE_RULES.length - 1, prefs.getInt("language", 0)));
        String rules = MainActivity.RULES + MainActivity.LANGUAGE_RULES[lang]
            + (pendingImage != null || pendingText != null ? " The user is asking about their phone screen. A screenshot and the text on it are given. Answer from what is on the screen in under 60 words." : " Reply in under 40 words, like a quick spoken answer.")
            + " Do not use mood tags. The time on the user's phone is " + new java.util.Date() + ".";
        String facts = prefs.getString("facts", "");
        if (!facts.isEmpty()) rules += " Things the user asked you to remember: " + facts;
        JSONObject body = new JSONObject()
            .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", rules))))
            .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", userParts(text))))
            .put("generationConfig", new JSONObject().put("maxOutputTokens", pendingImage != null || pendingText != null ? 400 : 200));
        Exception last = null;
        for (String model : new String[] {"gemini-3.1-flash-lite", "gemini-3.8-flash"}) {
            try { return once(model, key, body); } catch (Exception e) { last = e; }
        }
        throw last;
    }

    private JSONArray userParts(String text) throws Exception {
        String t = text;
        if (pendingText != null && !pendingText.isEmpty()) t += "\n\nText read from the screen:\n" + pendingText;
        JSONArray parts = new JSONArray().put(new JSONObject().put("text", t));
        if (pendingImage != null)
            parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", "image/jpeg").put("data", pendingImage)));
        return parts;
    }

    private String once(String model, String key, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("x-goog-api-key", key);
            c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            String raw = "";
            if (in != null) try (Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) { raw = s.hasNext() ? s.next() : ""; }
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code + ": " + raw);
            JSONArray cand = new JSONObject(raw).optJSONArray("candidates");
            if (cand == null || cand.length() == 0) throw new Exception("no answer");
            JSONObject content = cand.getJSONObject(0).optJSONObject("content");
            if (content == null || content.optJSONArray("parts") == null) throw new Exception("empty answer");
            StringBuilder sb = new StringBuilder();
            JSONArray parts = content.getJSONArray("parts");
            for (int i = 0; i < parts.length(); i++) sb.append(parts.getJSONObject(i).optString("text"));
            return sb.toString().replaceFirst("^\\s*\\[[a-z]+\\]\\s*", "").trim();
        } finally { c.disconnect(); }
    }

    private void speak(String text) {
        if (!ttsReady || tts == null) return;
        tts.speak(text.replaceAll("[\\p{So}\\p{Cs}]", ""), TextToSpeech.QUEUE_FLUSH, null, "overlay");
    }

    void dismiss() {
        h.post(() -> {
            h.removeCallbacks(autoClose);
            if (pulse != null) pulse.cancel();
            if (rec != null) { try { rec.destroy(); } catch (Exception ignored) { } rec = null; }
            if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { } tts = null; ttsReady = false; }
            if (root != null && active) { try { wm.removeView(root); } catch (Exception ignored) { } }
            root = null;
            pendingImage = null;
            pendingText = null;
            active = false;
        });
    }
}
