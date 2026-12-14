package com.megent.app;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.InputType;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    // Change this if Google retires the model.
    private static final String MODEL = "gemini-3.8-flash";
    private static final String RULES = "You are Megent, a warm and friendly male voice assistant. "
        + "Always reply in casual Telugu-English mix, the way friends talk in Hyderabad. Write Telugu words in Telugu script and English words in English letters. Explain things simply with everyday examples. Keep answers under 80 words unless asked for more. "
        + "Plain text only. If unsure, say so.";

    private TextToSpeech tts;
    private TextView log;
    private EditText key;
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("megent", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 80, 40, 40);

        key = new EditText(this);
        key.setHint("Paste your Gemini API key");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setText(prefs.getString("key", ""));
        root.addView(key);

        Button talk = new Button(this);
        talk.setText("Talk in Telugu + English");
        talk.setOnClickListener(v -> listen("te-IN"));
        root.addView(talk);

        Button command = new Button(this);
        command.setText("Phone command (English)");
        command.setOnClickListener(v -> listen("en-IN"));
        root.addView(command);

        Button voice = new Button(this);
        voice.setText("Change voice");
        voice.setOnClickListener(v -> nextVoice());
        root.addView(voice);

        log = new TextView(this);
        log.setTextSize(18);
        log.setText("Hi! I'm Megent.\nTry: open YouTube, set alarm 6 30 am, torch on, or ask me anything.");
        ScrollView scroll = new ScrollView(this);
        scroll.addView(log);
        root.addView(scroll);
        setContentView(root);

        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(new Locale("te", "IN"));
                tts.setPitch(0.85f); // a little deeper
                for (Voice v : teluguVoices())
                    if (v.getName().equals(prefs.getString("voice", ""))) tts.setVoice(v);
            }
        });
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
        if (list.isEmpty()) { say("Please install Telugu voice data in your phone's text-to-speech settings."); return; }
        int i = (prefs.getInt("voiceIndex", -1) + 1) % list.size();
        tts.setVoice(list.get(i));
        prefs.edit().putInt("voiceIndex", i).putString("voice", list.get(i).getName()).apply();
        tts.speak("హాయ్, నేను Megent. ఈ voice నచ్చిందా?", TextToSpeech.QUEUE_FLUSH, null, "sample");
        Toast.makeText(this, "Voice " + (i + 1) + " of " + list.size(), Toast.LENGTH_SHORT).show();
    }

    private void listen(String language) {
        prefs.edit().putString("key", key.getText().toString().trim()).apply();
        tts.stop();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
        try { startActivityForResult(i, 1); }
        catch (Exception e) { say("Please install or enable the Google app for voice input."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 1 || res != RESULT_OK || data == null) return;
        String heard = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).get(0);
        log.setText("You: " + heard);
        String t = heard.toLowerCase(Locale.US).replace(".", "").trim();
        if (t.startsWith("open ")) openApp(t.substring(5));
        else if (t.contains("torch") || t.contains("flashlight")) torch(!t.contains("off"));
        else if (t.contains("alarm")) alarm(t);
        else ask(heard);
    }

    private void openApp(String name) {
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : getPackageManager().queryIntentActivities(main, 0)) {
            String label = r.loadLabel(getPackageManager()).toString();
            if (label.equalsIgnoreCase(name.trim())) {
                say("Opening " + label);
                startActivity(getPackageManager().getLaunchIntentForPackage(r.activityInfo.packageName));
                return;
            }
        }
        say("I couldn't find an app called " + name);
    }

    private void torch(boolean on) {
        try {
            CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(flash)) {
                    cm.setTorchMode(id, on);
                    say(on ? "Torch on" : "Torch off");
                    return;
                }
            }
            say("I couldn't find a torch.");
        } catch (Exception e) { say("I couldn't use the torch."); }
    }

    private void alarm(String t) {
        Matcher m = Pattern.compile("(\\d{1,2})(?:[: ]?(\\d{2}))?\\s*(am|pm)").matcher(t);
        if (!m.find()) { say("Please say the time with AM or PM, like set alarm 6 30 AM."); return; }
        int hour = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if (hour < 1 || hour > 12 || min > 59) { say("That time doesn't look right."); return; }
        hour = hour % 12 + (m.group(3).equals("pm") ? 12 : 0);
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, min);
        try { startActivity(i); say("Setting your alarm."); }
        catch (Exception e) { say("I couldn't open the clock app."); }
    }

    private void ask(String question) {
        String apiKey = prefs.getString("key", "");
        if (apiKey.isEmpty()) { say("Please paste your Gemini API key first."); return; }
        log.append("\n\nThinking...");
        new Thread(() -> {
            String answer;
            try {
                JSONObject body = new JSONObject()
                    .put("systemInstruction", new JSONObject().put("parts", new JSONArray().put(new JSONObject().put("text", RULES))))
                    .put("contents", new JSONArray().put(new JSONObject().put("role", "user")
                        .put("parts", new JSONArray().put(new JSONObject().put("text", question)))));
                HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL + ":generateContent").openConnection();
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
                    answer = new JSONObject(s.next()).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text");
                }
            } catch (Exception e) {
                answer = "Sorry, I couldn't get an answer. " + e.getMessage();
            }
            String reply = answer;
            runOnUiThread(() -> say(reply));
        }).start();
    }

    private void say(String text) {
        log.setText(log.getText().toString().replace("\n\nThinking...", "") + "\n\nMegent: " + text);
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "megent");
    }

    @Override protected void onDestroy() { tts.shutdown(); super.onDestroy(); }
}
