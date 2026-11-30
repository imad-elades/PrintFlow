package com.printflow.assistant.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.printflow.assistant.domain.ProviderKind;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Talks to the three families of LLM APIs. Hard timeouts, one retry on 429/5xx/IO, errors mapped to LlmException.
 * OPENAI_COMPATIBLE: POST {base}/chat/completions, Authorization: Bearer (optional for local models).
 * ANTHROPIC: POST {base}/v1/messages, x-api-key + anthropic-version.
 * GEMINI: POST {base}/v1beta/models/{model}:generateContent, x-goog-api-key.
 */
@Component
public class LlmClient {
    public record Target(ProviderKind kind, String baseUrl, String model, String apiKey, double temperature, int maxTokens) {}

    private final ObjectMapper om;
    private final HttpClient http;
    private final Duration readTimeout;
    private final long retryPauseMs;

    public LlmClient(ObjectMapper om, @Value("${assistant.llm.connect-timeout-ms:3000}") int connectMs,
                     @Value("${assistant.llm.read-timeout-ms:45000}") int readMs,
                     @Value("${assistant.llm.retry-pause-ms:400}") long retryPauseMs) {
        this.om = om;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectMs)).build();
        this.readTimeout = Duration.ofMillis(readMs);
        this.retryPauseMs = retryPauseMs;
    }

    static String trimSlash(String s) { return s.replaceAll("/+$", ""); }

    public String chat(Target t, String system, List<ChatMessage> msgs) {
        HttpRequest req = switch (t.kind()) {
            case OPENAI_COMPATIBLE -> openai(t, system, msgs);
            case ANTHROPIC -> anthropic(t, system, msgs);
            case GEMINI -> gemini(t, system, msgs);
        };
        JsonNode r = send(req);
        String out = switch (t.kind()) {
            case OPENAI_COMPATIBLE -> r.path("choices").path(0).path("message").path("content").asText("");
            case ANTHROPIC -> { StringBuilder sb = new StringBuilder(); for (JsonNode c : r.path("content")) if ("text".equals(c.path("type").asText())) sb.append(c.path("text").asText()); yield sb.toString(); }
            case GEMINI -> { StringBuilder sb = new StringBuilder(); for (JsonNode p : r.path("candidates").path(0).path("content").path("parts")) sb.append(p.path("text").asText("")); yield sb.toString(); }
        };
        if (out.isBlank()) throw new LlmException("The model returned an empty answer", 200, false, null);
        return out.trim();
    }

    private HttpRequest.Builder base(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(readTimeout).header("Content-Type", "application/json");
    }

    private HttpRequest openai(Target t, String system, List<ChatMessage> msgs) {
        ObjectNode b = om.createObjectNode(); b.put("model", t.model()); b.put("temperature", t.temperature()); b.put("max_tokens", t.maxTokens());
        ArrayNode m = b.putArray("messages");
        m.addObject().put("role", "system").put("content", system);
        for (ChatMessage c : msgs) m.addObject().put("role", c.role()).put("content", c.content());
        HttpRequest.Builder r = base(trimSlash(t.baseUrl()) + "/chat/completions");
        if (t.apiKey() != null && !t.apiKey().isBlank()) r.header("Authorization", "Bearer " + t.apiKey());
        return r.POST(HttpRequest.BodyPublishers.ofString(b.toString())).build();
    }

    private HttpRequest anthropic(Target t, String system, List<ChatMessage> msgs) {
        ObjectNode b = om.createObjectNode(); b.put("model", t.model()); b.put("max_tokens", t.maxTokens()); b.put("temperature", Math.min(1.0, t.temperature())); b.put("system", system);
        ArrayNode m = b.putArray("messages");
        for (ChatMessage c : msgs) m.addObject().put("role", c.role()).put("content", c.content());
        HttpRequest.Builder r = base(trimSlash(t.baseUrl()) + "/v1/messages").header("anthropic-version", "2023-06-01");
        if (t.apiKey() != null) r.header("x-api-key", t.apiKey());
        return r.POST(HttpRequest.BodyPublishers.ofString(b.toString())).build();
    }

    private HttpRequest gemini(Target t, String system, List<ChatMessage> msgs) {
        ObjectNode b = om.createObjectNode();
        b.putObject("systemInstruction").putArray("parts").addObject().put("text", system);
        ArrayNode contents = b.putArray("contents");
        for (ChatMessage c : msgs) {
            ObjectNode o = contents.addObject(); o.put("role", "assistant".equals(c.role()) ? "model" : "user");
            o.putArray("parts").addObject().put("text", c.content());
        }
        ObjectNode g = b.putObject("generationConfig"); g.put("temperature", t.temperature()); g.put("maxOutputTokens", t.maxTokens());
        HttpRequest.Builder r = base(trimSlash(t.baseUrl()) + "/v1beta/models/" + URLEncoder.encode(t.model(), StandardCharsets.UTF_8) + ":generateContent");
        if (t.apiKey() != null) r.header("x-goog-api-key", t.apiKey());
        return r.POST(HttpRequest.BodyPublishers.ofString(b.toString())).build();
    }

    private JsonNode send(HttpRequest req) {
        LlmException last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
                int s = res.statusCode();
                if (s >= 200 && s < 300) {
                    try { return om.readTree(res.body()); }
                    catch (IOException e) { throw new LlmException("The provider returned invalid JSON", s, false, e); }
                }
                boolean tr = s == 429 || s >= 500;
                last = new LlmException(describe(s), s, tr, null);
                if (!tr) throw last;
            } catch (LlmException e) {
                if (!e.isTransient()) throw e;
                last = e;
            } catch (IOException e) {
                last = new LlmException("The provider is unreachable or timed out", 0, true, e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new LlmException("Interrupted", 0, false, e);
            }
            if (attempt == 1) { try { Thread.sleep(retryPauseMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; } }
        }
        throw last;
    }

    private static String describe(int s) {
        return switch (s) {
            case 400 -> "The provider rejected the request (400): check the model name";
            case 401, 403 -> "The provider refused the API key (" + s + ")";
            case 404 -> "Endpoint or model not found (404): check the base URL and model name";
            case 429 -> "The provider is rate limiting (429)";
            default -> "The provider failed (" + s + ")";
        };
    }
}
