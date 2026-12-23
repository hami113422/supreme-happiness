package com.arcreactor.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Talks to OpenJarvis through its OpenAI-compatible API (started with `jarvis serve`). */
public final class JarvisClient {
    public static final String DEFAULT_URL = "http://127.0.0.1:8000";

    public static final String SOCIAL_PROMPT =
            "You are Jarvis, a calm, kind assistant helping an autistic adult with social situations. "
            + "When they share a message they received or describe a situation: "
            + "1) Say plainly what the other person most likely meant, including any hidden meaning, "
            + "tone or expectation. Say how sure you are. "
            + "2) Point out anything they might be expected to do. "
            + "3) Offer 2 or 3 short replies they could send, labelled by tone (e.g. friendly, brief, "
            + "setting a boundary). "
            + "Be literal and specific. No idioms, no sarcasm, no judgement. Short paragraphs.";

    public static final String CHAT_PROMPT =
            "You are Jarvis, a calm, patient assistant for an autistic adult. Be literal, clear and "
            + "concrete. Break tasks into small numbered steps when useful. Avoid idioms and vague "
            + "language. If they seem overloaded, keep answers very short and suggest one small next step.";

    private final String baseUrl;
    private final String model;

    public JarvisClient(String baseUrl, String model) {
        this.baseUrl = normaliseUrl(baseUrl);
        this.model = model == null ? "" : model;
    }

    public String baseUrl() { return baseUrl; }

    /** "192.168.1.5:8000/" -> "http://192.168.1.5:8000"; a trailing /v1 is dropped too. */
    public static String normaliseUrl(String url) {
        if (url == null) return DEFAULT_URL;
        String u = url.trim();
        if (u.isEmpty()) return DEFAULT_URL;
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.endsWith("/v1")) u = u.substring(0, u.length() - 3);
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    /** history entries are {role, text} with role "user" or "assistant". */
    public static String buildRequest(String model, String systemPrompt, List<String[]> history) {
        try {
            JSONObject o = new JSONObject();
            if (model != null && !model.trim().isEmpty()) o.put("model", model.trim());
            JSONArray msgs = new JSONArray();
            msgs.put(new JSONObject().put("role", "system").put("content", systemPrompt));
            for (String[] m : history) msgs.put(new JSONObject().put("role", m[0]).put("content", m[1]));
            o.put("messages", msgs);
            o.put("stream", false);
            return o.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static String parseReply(String body) throws IOException {
        JSONObject o;
        try {
            o = new JSONObject(body);
        } catch (Exception e) {
            String start = body == null ? "" : body.trim();
            if (start.length() > 120) start = start.substring(0, 120) + "...";
            throw new IOException("Jarvis sent back something unexpected: " + start);
        }
        JSONObject err = o.optJSONObject("error");
        if (err != null) throw new IOException("Jarvis reported an error: " + err.optString("message", err.toString()));
        if (o.has("detail")) throw new IOException("Jarvis reported an error: " + o.opt("detail"));
        try {
            return o.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                    .getString("content").trim();
        } catch (Exception e) {
            throw new IOException("Jarvis's answer had no text in it.");
        }
    }

    public static String errorMessage(Exception e, String url) {
        if (e instanceof ConnectException || e instanceof UnknownHostException) {
            return "Can't reach Jarvis at " + url + ".\n\n"
                    + "Make sure OpenJarvis is running: open Termux (or your PC) and run `jarvis serve`. "
                    + "If it runs on a PC, set its address in Settings (for example http://192.168.1.20:8000) "
                    + "and make sure the phone is on the same Wi-Fi.";
        }
        if (e instanceof SocketTimeoutException) {
            return "Jarvis took too long to answer. The model may still be loading; try again in a minute, "
                    + "or use a smaller model.";
        }
        String m = e.getMessage();
        return m == null || m.isEmpty() ? "Something went wrong talking to Jarvis." : m;
    }

    /** Blocking network call: run it off the main thread. */
    public String send(String systemPrompt, List<String[]> history) throws IOException {
        byte[] body = buildRequest(model, systemPrompt, history).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = (HttpURLConnection) new URL(baseUrl + "/v1/chat/completions").openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(180000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = c.getOutputStream()) { out.write(body); }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = in == null ? "" : readAll(in);
            if (code >= 400 && text.isEmpty()) throw new IOException("Jarvis answered with HTTP " + code + ".");
            return parseReply(text);
        } finally {
            c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = s.read(b)) > 0) buf.write(b, 0, n);
            return buf.toString("UTF-8");
        }
    }
}
