package com.megent.app;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Scanner;

/** Free chat that needs no API key (a public free service, so it can be slower and sometimes busy). */
final class Keyless {
    private Keyless() { }

    static final String FAIL = "I couldn't reach the free AI service right now. It may be busy. Try again in a moment, or add a free Gemini key in Settings for faster answers.";

    /** Takes the same request body that Gemini would get and returns the answer text, or the FAIL message. */
    static String chat(JSONObject geminiBody) {
        String system = "";
        JSONArray messages = new JSONArray();
        String lastUser = "";
        try {
            JSONObject si = geminiBody.optJSONObject("systemInstruction");
            if (si != null) system = si.getJSONArray("parts").getJSONObject(0).optString("text");
            messages.put(new JSONObject().put("role", "system").put("content", system));
            JSONArray contents = geminiBody.optJSONArray("contents");
            int from = Math.max(0, contents == null ? 0 : contents.length() - 8);
            for (int i = from; contents != null && i < contents.length(); i++) {
                JSONObject c = contents.getJSONObject(i);
                StringBuilder t = new StringBuilder();
                JSONArray parts = c.optJSONArray("parts");
                for (int k = 0; parts != null && k < parts.length(); k++) t.append(parts.getJSONObject(k).optString("text"));
                String role = c.optString("role").equals("model") ? "assistant" : "user";
                if (role.equals("user")) lastUser = t.toString();
                messages.put(new JSONObject().put("role", role).put("content", t.toString()));
            }
        } catch (Exception e) { return FAIL; }
        try { return clean(post(messages)); } catch (Exception first) {
            try { return clean(get(system, lastUser)); } catch (Exception second) { return FAIL; }
        }
    }

    private static String read(HttpURLConnection c) throws Exception {
        int code = c.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        String raw = "";
        if (in != null) try (Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) { raw = s.hasNext() ? s.next() : ""; }
        if (code < 200 || code >= 300 || raw.trim().isEmpty()) throw new Exception("HTTP " + code);
        return raw;
    }

    private static String post(JSONArray messages) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://text.pollinations.ai/openai").openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(15000);
            c.setReadTimeout(40000);
            c.setRequestProperty("Content-Type", "application/json");
            c.setDoOutput(true);
            JSONObject body = new JSONObject().put("model", "openai").put("messages", messages).put("private", true);
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes("UTF-8")); }
            JSONObject json = new JSONObject(read(c));
            return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content");
        } finally { c.disconnect(); }
    }

    private static String get(String system, String user) throws Exception {
        String u = user.length() > 700 ? user.substring(user.length() - 700) : user;
        String s = system.length() > 900 ? system.substring(0, 900) : system;
        HttpURLConnection c = (HttpURLConnection) new URL("https://text.pollinations.ai/" + URLEncoder.encode(u, "UTF-8")
            + "?model=openai&private=true&system=" + URLEncoder.encode(s, "UTF-8")).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(40000);
            return read(c);
        } finally { c.disconnect(); }
    }

    /** Removes advertising lines the free service sometimes adds at the end. */
    private static String clean(String t) {
        String r = t.replaceAll("(?s)\\n+\\s*---+\\s*\\n.*(?i:pollinations).*$", "").trim();
        if (r.isEmpty()) throw new IllegalStateException("empty");
        return r;
    }
}
