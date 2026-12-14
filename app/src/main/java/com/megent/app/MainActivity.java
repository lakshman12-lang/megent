package com.megent.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.InputType;
import android.util.Base64;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    // Change these if Google retires a model.
    private static final String CHAT_MODEL = "gemini-3.8-flash";
    private static final String VOICE_MODEL = "gemini-3.8-flash-lite-tts";
    private static final String BOY_VOICE = "Puck";
    private static final String RULES = "You are Megent, a warm and friendly male voice assistant. "
        + "Always reply in casual Telugu-English mix, the way friends talk in Hyderabad. "
        + "Write Telugu words in Telugu script and English words in English letters. "
        + "Explain things simply with everyday examples. Keep answers under 80 words unless asked for more. "
        + "Plain text only. If unsure, say so.";
    private static final int SPEAK = 1, PICK_APK = 2, KEEP = 20;

    private TextToSpeech tts;
    private MediaPlayer player;
    private TextView log;
    private ScrollView scroll;
    private SharedPreferences prefs;
    private JSONArray history = new JSONArray();
    private boolean inSettings, busy;
    private int speechId;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("megent", MODE_PRIVATE);
        try { history = new JSONArray(prefs.getString("history", "[]")); } catch (JSONException ignored) { }
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) return;
            tts.setLanguage(new Locale("te", "IN"));
            tts.setPitch(0.75f);
            for (Voice v : teluguVoices())
                if (v.getName().equals(prefs.getString("voice", ""))) tts.setVoice(v);
        });
        showChat();
    }

    // ---------- screens ----------

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(40, 80, 40, 40);
        return l;
    }

    private Button button(LinearLayout parent, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        parent.addView(btn);
        return btn;
    }

    private void showChat() {
        inSettings = false;
        LinearLayout root = column();
        button(root, "Settings", this::showSettings);

        log = new TextView(this);
        log.setTextSize(18);
        scroll = new ScrollView(this);
        scroll.addView(log);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        EditText input = new EditText(this);
        input.setHint("Type a message");
        root.addView(input);
        button(root, "Send", () -> {
            String text = input.getText().toString().trim();
            if (!text.isEmpty() && !busy) { input.setText(""); handle(text); }
        });
        button(root, "Talk in Telugu + English", () -> listen("te-IN"));
        button(root, "Phone command (English)", () -> listen("en-IN"));
        setContentView(root);
        render(null);
    }

    private void showSettings() {
        inSettings = true;
        LinearLayout root = column();

        label(root, "Gemini API key");
        EditText key = new EditText(this);
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(prefs.getString("key", ""));
        root.addView(key);

        Switch boy = toggle(root, "Natural boy voice (uses your API key)", "boyVoice");
        Switch memory = toggle(root, "Memory (remember our chats)", "memory");

        label(root, "What Megent remembers about you");
        EditText facts = new EditText(this);
        facts.setMinLines(3);
        facts.setHint("Example: My name is ... I am studying ...");
        facts.setText(prefs.getString("facts", ""));
        root.addView(facts);

        button(root, "Save", () -> {
            prefs.edit().putString("key", key.getText().toString().trim())
                .putBoolean("boyVoice", boy.isChecked())
                .putBoolean("memory", memory.isChecked())
                .putString("facts", facts.getText().toString().trim()).apply();
            showChat();
        });
        button(root, "Change phone voice", this::nextVoice);
        button(root, "Clear chat memory", () -> new AlertDialog.Builder(this)
            .setMessage("Delete the saved chat?")
            .setPositiveButton("Delete", (d, w) -> {
                history = new JSONArray();
                prefs.edit().remove("history").apply();
                toast("Chat deleted");
            })
            .setNegativeButton("Cancel", null).show());
        button(root, "Attach APK and install", () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/vnd.android.package-archive");
            startActivityForResult(i, PICK_APK);
        });

        ScrollView s = new ScrollView(this);
        s.addView(root);
        setContentView(s);
    }

    private void label(LinearLayout parent, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        parent.addView(t);
    }

    private Switch toggle(LinearLayout parent, String text, String pref) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setChecked(prefs.getBoolean(pref, true));
        parent.addView(s);
        return s;
    }

    @Override public void onBackPressed() {
        if (inSettings) showChat(); else super.onBackPressed();
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }

    private void render(String status) {
        StringBuilder s = new StringBuilder("Hi! I'm Megent. ఏం కావాలి?");
        for (int i = 0; i < history.length(); i++) {
            JSONObject m = history.optJSONObject(i);
            if (m == null) continue;
            s.append("\n\n").append(m.optString("role").equals("user") ? "You: " : "Megent: ").append(m.optString("text"));
        }
        if (status != null) s.append("\n\n").append(status);
        log.setText(s);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }

    private void remember(String role, String text) {
        try {
            history.put(new JSONObject().put("role", role).put("text", text));
            while (history.length() > KEEP) history.remove(0);
        } catch (JSONException ignored) { }
        if (prefs.getBoolean("memory", true)) prefs.edit().putString("history", history.toString()).apply();
    }

    // ---------- input ----------

    private void listen(String language) {
        if (busy) return;
        stopSpeaking();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        try { startActivityForResult(i, SPEAK); }
        catch (Exception e) { reply("Please install or enable the Google app for voice input."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == PICK_APK) { install(data.getData()); return; }
        ArrayList<String> words = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (req == SPEAK && words != null && !words.isEmpty()) handle(words.get(0));
    }

    private void install(Uri apk) {
        Intent i = new Intent(Intent.ACTION_VIEW)
            .setDataAndType(apk, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(i); }
        catch (Exception e) { toast("I couldn't open the installer."); }
    }

    private void handle(String heard) {
        stopSpeaking();
        remember("user", heard);
        render(null);
        String t = heard.toLowerCase(Locale.US).replace(".", "").trim();
        if (t.startsWith("remember ")) {
            String fact = heard.substring(heard.toLowerCase(Locale.US).indexOf("remember ") + 9);
            prefs.edit().putString("facts", (prefs.getString("facts", "") + "\n" + fact).trim()).apply();
            reply("సరే, గుర్తుంచుకుంటాను.");
        }
        else if (t.startsWith("open ")) openApp(t.substring(5));
        else if (t.startsWith("torch") || t.startsWith("flashlight") || t.startsWith("turn on torch") || t.startsWith("turn off torch"))
            torch(!t.contains("off"));
        else if (t.startsWith("set alarm") || t.startsWith("set an alarm")) alarm(t);
        else ask();
    }

    // ---------- phone actions ----------

    private void openApp(String name) {
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(main, 0)) {
            String label = r.loadLabel(getPackageManager()).toString();
            if (label.equalsIgnoreCase(name.trim())) {
                reply("Opening " + label);
                startActivity(getPackageManager().getLaunchIntentForPackage(r.activityInfo.packageName));
                return;
            }
        }
        reply("I couldn't find an app called " + name);
    }

    private void torch(boolean on) {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(flash)) {
                    cm.setTorchMode(id, on);
                    reply(on ? "Torch on" : "Torch off");
                    return;
                }
            }
            reply("I couldn't find a torch.");
        } catch (Exception e) { reply("I couldn't use the torch."); }
    }

    private void alarm(String t) {
        Matcher m = Pattern.compile("(\\d{1,2})(?:[: ]?(\\d{2}))?\\s*(am|pm)").matcher(t);
        if (!m.find()) { reply("Please say the time with AM or PM, like set alarm 6 30 AM."); return; }
        int hour = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (hour < 1 || hour > 12 || min > 59) { reply("That time doesn't look right."); return; }
        hour = hour % 12 + (m.group(3).equals("pm") ? 12 : 0);
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, min);
        try { startActivity(i); reply("Setting your alarm."); }
        catch (Exception e) { reply("I couldn't open the clock app."); }
    }

    // ---------- Gemini ----------

    private JSONObject turn(String role, String text) throws JSONException {
        return new JSONObject().put("role", role).put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }

    private void ask() {
        String apiKey = prefs.getString("key", "");
        if (apiKey.isEmpty()) { reply("Please add your Gemini API key in Settings."); return; }
        JSONObject body;
        try {
            JSONArray contents = new JSONArray();
            int first = prefs.getBoolean("memory", true) ? 0 : history.length() - 1;
            for (int i = first; i < history.length(); i++) {
                JSONObject m = history.getJSONObject(i);
                if (contents.length() == 0 && !m.getString("role").equals("user")) continue;
                contents.put(turn(m.getString("role"), m.getString("text")));
            }
            String facts = prefs.getString("facts", "");
            String rules = facts.isEmpty() ? RULES : RULES + " Things the user asked you to remember: " + facts;
            body = new JSONObject()
                .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", rules))))
                .put("contents", contents);
        } catch (JSONException e) { reply("Something went wrong."); return; }
        busy = true;
        render("Thinking...");
        new Thread(() -> {
            String answer;
            try {
                answer = post(CHAT_MODEL, apiKey, body).getString("text");
            } catch (Exception e) {
                answer = "Sorry, I couldn't get an answer. " + e.getMessage();
            }
            String result = answer;
            runOnUiThread(() -> { busy = false; reply(result); });
        }).start();
    }

    /** Returns the first part of the first answer. */
    private JSONObject post(String model, String apiKey, JSONObject body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(
            "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent").openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("x-goog-api-key", apiKey);
        c.setDoOutput(true);
        try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
        int code = c.getResponseCode();
        if (code != 200) throw new Exception("Error " + code);
        try (InputStream in = c.getInputStream(); Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) {
            return new JSONObject(s.next()).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0);
        }
    }

    // ---------- voice ----------

    private void reply(String text) {
        remember("model", text);
        if (!inSettings) render(null);
        speak(text);
    }

    private void stopSpeaking() {
        speechId++;
        if (tts != null) tts.stop();
        if (player != null) { player.release(); player = null; }
    }

    private void phoneSpeak(String text) {
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "megent");
    }

    private void speak(String text) {
        stopSpeaking();
        String apiKey = prefs.getString("key", "");
        if (apiKey.isEmpty() || !prefs.getBoolean("boyVoice", true)) { phoneSpeak(text); return; }
        int id = speechId;
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user").put("parts", new JSONArray()
                        .put(new JSONObject().put("text", text)
                            .put("speech_metadata", new JSONObject().put("style", "warm, friendly young man"))))))
                    .put("generationConfig", new JSONObject()
                        .put("responseModalities", new JSONArray().put("AUDIO"))
                        .put("speechConfig", new JSONObject().put("voiceConfig", new JSONObject().put("voice", BOY_VOICE))));
                byte[] audio = Base64.decode(post(VOICE_MODEL, apiKey, body).getJSONObject("inlineData").getString("data"), Base64.DEFAULT);
                File file = new File(getCacheDir(), "reply.wav");
                try (FileOutputStream out = new FileOutputStream(file)) { out.write(wav(audio)); }
                runOnUiThread(() -> {
                    if (id != speechId) return; // a newer reply or action replaced this one
                    try {
                        player = new MediaPlayer();
                        player.setDataSource(file.getPath());
                        player.prepare();
                        player.start();
                    } catch (Exception e) { phoneSpeak(text); }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (id != speechId) return;
                    toast("Using phone voice");
                    phoneSpeak(text);
                });
            }
        }).start();
    }

    /** Adds a WAV header if the audio came back as raw 24 kHz 16-bit mono. */
    private static byte[] wav(byte[] audio) throws Exception {
        if (audio.length > 4 && audio[0] == 'R' && audio[1] == 'I' && audio[2] == 'F' && audio[3] == 'F') return audio;
        ByteBuffer h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        h.put("RIFF".getBytes("US-ASCII")).putInt(36 + audio.length).put("WAVEfmt ".getBytes("US-ASCII"))
            .putInt(16).putShort((short) 1).putShort((short) 1).putInt(24000).putInt(48000)
            .putShort((short) 2).putShort((short) 16).put("data".getBytes("US-ASCII")).putInt(audio.length);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(h.array());
        out.write(audio);
        return out.toByteArray();
    }

    private List<Voice> teluguVoices() {
        List<Voice> list = new ArrayList<>();
        try {
            for (Voice v : tts.getVoices())
                if (v.getLocale().getLanguage().equals("te")
                        && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) list.add(v);
        } catch (Exception e) { /* voice list not ready */ }
        Collections.sort(list, (a, b) -> a.getName().compareTo(b.getName()));
        return list;
    }

    private void nextVoice() {
        List<Voice> list = teluguVoices();
        if (list.isEmpty()) { toast("Install Telugu voice data in your phone's text-to-speech settings."); return; }
        stopSpeaking();
        int i = (prefs.getInt("voiceIndex", -1) + 1) % list.size();
        tts.setVoice(list.get(i));
        prefs.edit().putInt("voiceIndex", i).putString("voice", list.get(i).getName()).apply();
        phoneSpeak("హాయ్, నేను Megent. ఈ voice నచ్చిందా?");
        toast("Voice " + (i + 1) + " of " + list.size());
    }

    @Override protected void onDestroy() { stopSpeaking(); tts.shutdown(); super.onDestroy(); }
}
