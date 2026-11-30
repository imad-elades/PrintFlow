package com.printflow.assistant.llm;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Local fake of an LLM API: records every request (path, headers, body) and answers with a scripted response. */
public class FakeLlmServer implements AutoCloseable {
    public record Seen(String path, Map<String, String> headers, String body) {}
    public final List<Seen> seen = new CopyOnWriteArrayList<>();
    public volatile Function<Seen, int[]> statusScript = s -> new int[]{200};
    public volatile String responseBody = "{}";
    private final HttpServer server;

    public FakeLlmServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            Map<String, String> h = new HashMap<>();
            ex.getRequestHeaders().forEach((k, v) -> h.put(k.toLowerCase(), v.get(0)));
            Seen s = new Seen(ex.getRequestURI().getPath(), h, new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            seen.add(s);
            int status = statusScript.apply(s)[0];
            byte[] out = (status == 200 ? responseBody : "{\"error\":\"x\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders(status, out.length); ex.getResponseBody().write(out); ex.close();
        });
        server.start();
    }
    public String url() { return "http://127.0.0.1:" + server.getAddress().getPort(); }
    @Override public void close() { server.stop(0); }
}
