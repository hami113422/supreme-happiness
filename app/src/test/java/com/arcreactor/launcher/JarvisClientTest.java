package com.arcreactor.launcher;

import static org.junit.Assert.*;
import java.io.IOException;
import java.net.ConnectException;
import java.util.*;
import org.json.*;
import org.junit.Test;

public class JarvisClientTest {
    @Test public void normaliseUrl() {
        assertEquals("http://192.168.1.5:8000", JarvisClient.normaliseUrl("192.168.1.5:8000/"));
        assertEquals("http://127.0.0.1:8000", JarvisClient.normaliseUrl("  http://127.0.0.1:8000///  "));
        assertEquals("https://x.y", JarvisClient.normaliseUrl("https://x.y"));
        assertEquals(JarvisClient.DEFAULT_URL, JarvisClient.normaliseUrl(""));
        assertEquals(JarvisClient.DEFAULT_URL, JarvisClient.normaliseUrl(null));
        assertEquals("http://pc:8000", JarvisClient.normaliseUrl("http://pc:8000/v1"));
    }

    @Test public void buildRequest() throws Exception {
        List<String[]> h = new ArrayList<>();
        h.add(new String[]{"user", "hi"});
        h.add(new String[]{"assistant", "hello"});
        JSONObject o = new JSONObject(JarvisClient.buildRequest("m1", "SYS", h));
        assertEquals("m1", o.getString("model"));
        JSONArray msgs = o.getJSONArray("messages");
        assertEquals(3, msgs.length());
        assertEquals("system", msgs.getJSONObject(0).getString("role"));
        assertEquals("SYS", msgs.getJSONObject(0).getString("content"));
        assertEquals("user", msgs.getJSONObject(1).getString("role"));
        assertEquals("hello", msgs.getJSONObject(2).getString("content"));
        assertFalse(o.optBoolean("stream", false));
    }

    @Test public void buildRequestOmitsBlankModel() throws Exception {
        JSONObject o = new JSONObject(JarvisClient.buildRequest("  ", "S", new ArrayList<>()));
        assertFalse(o.has("model"));
    }

    @Test public void parseReply() throws Exception {
        String body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"  Yes.  \"}}]}";
        assertEquals("Yes.", JarvisClient.parseReply(body));
    }

    @Test public void parseErrorBody() {
        try {
            JarvisClient.parseReply("{\"error\":{\"message\":\"model not found\"}}");
            fail();
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("model not found"));
        }
        try {
            JarvisClient.parseReply("<html>nope</html>");
            fail();
        } catch (IOException e) {
            assertTrue(e.getMessage().length() > 0);
        }
    }

    @Test public void errorMessageForConnectionRefused() {
        String msg = JarvisClient.errorMessage(new ConnectException("refused"), "http://127.0.0.1:8000");
        assertTrue(msg.contains("http://127.0.0.1:8000"));
        assertTrue(msg.contains("jarvis serve"));
    }
}
