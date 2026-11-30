package com.printflow.assistant.llm;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.assistant.domain.ProviderKind;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;

class LlmClientTest {
    static FakeLlmServer fake; static final ObjectMapper om = new ObjectMapper();
    LlmClient client = new LlmClient(om, 1000, 1500, 10);
    List<ChatMessage> msgs = List.of(new ChatMessage("user", "Hello"), new ChatMessage("assistant", "Hi"), new ChatMessage("user", "Stock?"));

    @BeforeAll static void up() throws Exception { fake = new FakeLlmServer(); }
    @AfterAll static void down() { fake.close(); }
    @BeforeEach void reset() { fake.seen.clear(); fake.statusScript = s -> new int[]{200}; }

    @Test void openAiCompatibleSendsExactRequestAndParsesAnswer() throws Exception {
        fake.responseBody = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\" Bonjour \"}}]}";
        String a = client.chat(new LlmClient.Target(ProviderKind.OPENAI_COMPATIBLE, fake.url() + "/v1/", "gpt-x", "sk-test", 0.3, 100), "SYS", msgs);
        assertThat(a).isEqualTo("Bonjour");
        var s = fake.seen.get(0);
        assertThat(s.path()).isEqualTo("/v1/chat/completions");
        assertThat(s.headers().get("authorization")).isEqualTo("Bearer sk-test");
        JsonNode b = om.readTree(s.body());
        assertThat(b.get("model").asText()).isEqualTo("gpt-x"); assertThat(b.get("max_tokens").asInt()).isEqualTo(100);
        assertThat(b.get("messages").get(0).get("role").asText()).isEqualTo("system"); assertThat(b.get("messages").get(0).get("content").asText()).isEqualTo("SYS");
        assertThat(b.get("messages")).hasSize(4);
        assertThat(b.get("messages").get(3).get("content").asText()).isEqualTo("Stock?");
    }

    @Test void localModelWithoutKeySendsNoAuthorizationHeader() {
        fake.responseBody = "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}";
        client.chat(new LlmClient.Target(ProviderKind.OPENAI_COMPATIBLE, fake.url() + "/v1", "llama3", null, 0.2, 50), "S", msgs);
        assertThat(fake.seen.get(0).headers()).doesNotContainKey("authorization");
    }

    @Test void anthropicUsesMessagesEndpointKeyHeaderVersionAndSystemField() throws Exception {
        fake.responseBody = "{\"content\":[{\"type\":\"text\",\"text\":\"Salut\"},{\"type\":\"text\",\"text\":\" !\"}]}";
        String a = client.chat(new LlmClient.Target(ProviderKind.ANTHROPIC, fake.url(), "claude-x", "ak-1", 0.5, 80), "SYS", msgs);
        assertThat(a).isEqualTo("Salut !");
        var s = fake.seen.get(0);
        assertThat(s.path()).isEqualTo("/v1/messages");
        assertThat(s.headers().get("x-api-key")).isEqualTo("ak-1"); assertThat(s.headers().get("anthropic-version")).isNotBlank();
        assertThat(s.headers()).doesNotContainKey("authorization");
        JsonNode b = om.readTree(s.body());
        assertThat(b.get("system").asText()).isEqualTo("SYS"); assertThat(b.get("messages")).hasSize(3); assertThat(b.get("max_tokens").asInt()).isEqualTo(80);
    }

    @Test void geminiUsesGenerateContentKeyHeaderAndModelRole() throws Exception {
        fake.responseBody = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Marhba\"}]}}]}";
        String a = client.chat(new LlmClient.Target(ProviderKind.GEMINI, fake.url(), "gemini-x", "gk-1", 0.1, 60), "SYS", msgs);
        assertThat(a).isEqualTo("Marhba");
        var s = fake.seen.get(0);
        assertThat(s.path()).isEqualTo("/v1beta/models/gemini-x:generateContent");
        assertThat(s.headers().get("x-goog-api-key")).isEqualTo("gk-1");
        JsonNode b = om.readTree(s.body());
        assertThat(b.get("contents").get(1).get("role").asText()).isEqualTo("model");
        assertThat(b.get("systemInstruction").get("parts").get(0).get("text").asText()).isEqualTo("SYS");
        assertThat(b.get("generationConfig").get("maxOutputTokens").asInt()).isEqualTo(60);
    }

    @Test void unauthorizedIsMappedAndNotRetried() {
        fake.statusScript = s -> new int[]{401};
        assertThatThrownBy(() -> client.chat(open(), "S", msgs)).isInstanceOf(LlmException.class).hasMessageContaining("API key").satisfies(e -> assertThat(((LlmException) e).isTransient()).isFalse());
        assertThat(fake.seen).hasSize(1);
    }

    @Test void notFoundSuggestsModelOrUrl() {
        fake.statusScript = s -> new int[]{404};
        assertThatThrownBy(() -> client.chat(open(), "S", msgs)).hasMessageContaining("model name");
    }

    @Test void serverErrorIsRetriedOnceThenSucceeds() {
        AtomicInteger n = new AtomicInteger();
        fake.statusScript = s -> new int[]{n.getAndIncrement() == 0 ? 503 : 200};
        fake.responseBody = "{\"choices\":[{\"message\":{\"content\":\"after retry\"}}]}";
        assertThat(client.chat(open(), "S", msgs)).isEqualTo("after retry");
        assertThat(fake.seen).hasSize(2);
    }

    @Test void persistentRateLimitFailsAfterTwoAttempts() {
        fake.statusScript = s -> new int[]{429};
        assertThatThrownBy(() -> client.chat(open(), "S", msgs)).hasMessageContaining("rate limiting");
        assertThat(fake.seen).hasSize(2);
    }

    @Test void emptyAnswerIsAnError() {
        fake.responseBody = "{\"choices\":[{\"message\":{\"content\":\"  \"}}]}";
        assertThatThrownBy(() -> client.chat(open(), "S", msgs)).hasMessageContaining("empty");
    }

    @Test void unreachableProviderIsTransientError() {
        LlmClient.Target t = new LlmClient.Target(ProviderKind.OPENAI_COMPATIBLE, "http://127.0.0.1:1/v1", "m", null, 0, 10);
        assertThatThrownBy(() -> client.chat(t, "S", msgs)).isInstanceOf(LlmException.class).hasMessageContaining("unreachable");
    }

    @Test void errorMessagesNeverContainTheKey() {
        fake.statusScript = s -> new int[]{401};
        try { client.chat(new LlmClient.Target(ProviderKind.OPENAI_COMPATIBLE, fake.url(), "m", "sk-very-secret", 0, 10), "S", msgs); fail("expected"); }
        catch (LlmException e) { assertThat(e.getMessage()).doesNotContain("sk-very-secret"); }
    }

    LlmClient.Target open() { return new LlmClient.Target(ProviderKind.OPENAI_COMPATIBLE, fake.url(), "m", "k", 0, 10); }
}
