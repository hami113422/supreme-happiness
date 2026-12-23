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

    /** One-shot fake HTTP server: answers a single request with the given status and body. */
    private static final class FakeServer implements AutoCloseable {
        final java.net.ServerSocket socket;
        volatile String request = "";

        FakeServer(int status, String body) throws IOException {
            socket = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(() -> {
                try (java.net.Socket s = socket.accept()) {
                    java.io.InputStream in = s.getInputStream();
                    StringBuilder head = new StringBuilder();
                    while (!head.toString().endsWith("\r\n\r\n")) head.append((char) in.read());
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("(?i)content-length: *(\\d+)").matcher(head);
                    int len = m.find() ? Integer.parseInt(m.group(1)) : 0;
                    byte[] b = new byte[len];
                    int off = 0;
                    while (off < len) off += in.read(b, off, len - off);
                    request = head + new String(b, "UTF-8");
                    byte[] out = body.getBytes("UTF-8");
                    String resp = "HTTP/1.1 " + status + " X\r\nContent-Type: application/json\r\nContent-Length: "
                            + out.length + "\r\nConnection: close\r\n\r\n";
                    s.getOutputStream().write(resp.getBytes("UTF-8"));
                    s.getOutputStream().write(out);
                    s.getOutputStream().flush();
                } catch (IOException ignored) {
                }
            });
            t.setDaemon(true);
            t.start();
        }

        int port() { return socket.getLocalPort(); }

        @Override public void close() throws IOException { socket.close(); }
    }

    @Test public void sendTalksToOpenAiCompatibleServer() throws Exception {
        try (FakeServer server = new FakeServer(200,
                "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"They are not upset.\"}}]}")) {
            List<String[]> h = new ArrayList<>();
            h.add(new String[]{"user", "They said fine."});
            String reply = new JarvisClient("127.0.0.1:" + server.port() + "/v1/", "")
                    .send(JarvisClient.SOCIAL_PROMPT, h);
            assertEquals("They are not upset.", reply);
            assertTrue(server.request.startsWith("POST /v1/chat/completions"));
            assertTrue(server.request.contains("They said fine."));
        }
    }

    @Test public void sendReportsServerError() throws Exception {
        try (FakeServer server = new FakeServer(503, "{\"detail\":\"No engine available\"}")) {
            new JarvisClient("http://127.0.0.1:" + server.port(), "").send("s", new ArrayList<>());
            fail();
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("No engine available"));
        }
    }

    @Test public void errorMessageForConnectionRefused() {
        String msg = JarvisClient.errorMessage(new ConnectException("refused"), "http://127.0.0.1:8000");
        assertTrue(msg.contains("http://127.0.0.1:8000"));
        assertTrue(msg.contains("jarvis serve"));
    }
}
