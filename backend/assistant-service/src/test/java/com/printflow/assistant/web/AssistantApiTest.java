package com.printflow.assistant.web;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.printflow.assistant.domain.*;
import com.printflow.assistant.llm.FakeLlmServer;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest(properties = {"assistant.llm.retry-pause-ms=5", "assistant.rate-limit-per-minute=5"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AssistantApiTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired LlmProviderRepository repo; @Autowired AuditRepository audit;
    static FakeLlmServer fake;

    @BeforeAll static void up() throws Exception { fake = new FakeLlmServer(); }
    @AfterAll static void down() { fake.close(); }
    @BeforeEach void clean() { repo.deleteAll(); fake.seen.clear(); fake.statusScript = s -> new int[]{200};
        fake.responseBody = "{\"choices\":[{\"message\":{\"content\":\"Réponse de test\"}}]}"; }

    static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", role.toLowerCase() + "-" + System.nanoTime()));
    }
    String provider(String name, String key) throws Exception {
        return json.writeValueAsString(key == null ? Map.of("name", name, "kind", "OPENAI_COMPATIBLE", "baseUrl", fake.url() + "/v1", "model", "m1")
            : Map.of("name", name, "kind", "OPENAI_COMPATIBLE", "baseUrl", fake.url() + "/v1", "model", "m1", "apiKey", key));
    }
    String create(String name, String key) throws Exception {
        return json.readTree(mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(provider(name, key)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asText();
    }

    @Test void anonymousIs401() throws Exception { mvc.perform(get("/api/assistant/status")).andExpect(status().isUnauthorized()); mvc.perform(post("/api/assistant/chat")).andExpect(status().isUnauthorized()); }

    @Test void onlyAdminManagesProviders() throws Exception {
        for (String role : new String[]{"MANAGER", "SALES", "OPERATOR", "WAREHOUSE", "QUALITY", "MAINTENANCE"}) {
            mvc.perform(get("/api/assistant/providers").with(as(role))).andExpect(status().isForbidden());
            mvc.perform(post("/api/assistant/providers").with(as(role)).contentType(MediaType.APPLICATION_JSON).content(provider("x" + role, "k"))).andExpect(status().isForbidden());
            mvc.perform(get("/api/assistant/presets").with(as(role))).andExpect(status().isForbidden());
            mvc.perform(get("/api/assistant/audit").with(as(role))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/assistant/providers").with(as("ADMIN"))).andExpect(status().isOk());
    }

    @Test void keyIsEncryptedAtRestAndNeverReturned() throws Exception {
        String res = mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(provider("Prod", "sk-supersecret-9876")))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.hasKey").value(true)).andExpect(jsonPath("$.keyHint").value("••••9876"))
            .andExpect(jsonPath("$.apiKey").doesNotExist()).andExpect(jsonPath("$.apiKeyEnc").doesNotExist()).andReturn().getResponse().getContentAsString();
        org.assertj.core.api.Assertions.assertThat(res).doesNotContain("supersecret");
        String stored = repo.findAll().get(0).getApiKeyEnc();
        org.assertj.core.api.Assertions.assertThat(stored).isNotBlank().doesNotContain("supersecret");
        mvc.perform(get("/api/assistant/providers").with(as("ADMIN"))).andExpect(content().string(not(containsString("supersecret"))));
    }

    @Test void updateWithoutKeyKeepsTheStoredKey() throws Exception {
        String id = create("Keep", "sk-original-1111");
        String before = repo.findAll().get(0).getApiKeyEnc();
        mvc.perform(put("/api/assistant/providers/" + id).with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "Keep", "kind", "OPENAI_COMPATIBLE", "baseUrl", fake.url() + "/v1", "model", "m2"))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.model").value("m2")).andExpect(jsonPath("$.hasKey").value(true));
        org.assertj.core.api.Assertions.assertThat(repo.findAll().get(0).getApiKeyEnc()).isEqualTo(before);
    }

    @Test void metadataAndInternalUrlsAreRejectedOnSave() throws Exception {
        for (String url : new String[] {"http://169.254.169.254/latest", "http://postgres:5432/v1"})
            mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "Ssrf", "kind", "OPENAI_COMPATIBLE", "baseUrl", url, "model", "m")))).andExpect(status().isBadRequest());
    }

    @Test void validationAndConflicts() throws Exception {
        mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\",\"kind\":\"NOPE\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "Bad", "kind", "GEMINI", "baseUrl", "ftp://x", "model", "m")))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.baseUrl").exists());
        mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "T", "kind", "GEMINI", "baseUrl", "http://x", "model", "m", "temperature", 5)))).andExpect(status().isBadRequest());
        create("Dup", null);
        mvc.perform(post("/api/assistant/providers").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content(provider("dup", null))).andExpect(status().isConflict());
    }

    @Test void firstProviderBecomesDefaultAndDefaultCanMove() throws Exception {
        String a = create("A", null), b = create("B", null);
        mvc.perform(get("/api/assistant/status").with(as("OPERATOR"))).andExpect(jsonPath("$.configured").value(true)).andExpect(jsonPath("$.provider").value("A"));
        mvc.perform(post("/api/assistant/providers/" + b + "/default").with(as("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.isDefault").value(true));
        mvc.perform(get("/api/assistant/status").with(as("OPERATOR"))).andExpect(jsonPath("$.provider").value("B"));
        org.assertj.core.api.Assertions.assertThat(repo.findAll().stream().filter(LlmProvider::isDefault)).hasSize(1);
        mvc.perform(delete("/api/assistant/providers/" + b).with(as("ADMIN"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/assistant/status").with(as("OPERATOR"))).andExpect(jsonPath("$.provider").value("A"));
    }

    @Test void chatWithoutProviderUsesBuiltinRoleAwareHelp() throws Exception {
        mvc.perform(get("/api/assistant/status").with(as("SALES"))).andExpect(jsonPath("$.configured").value(false));
        String[][] cases = {{"SALES", "commercial"}, {"OPERATOR", "opérateur"}, {"WAREHOUSE", "magasinier"}, {"QUALITY", "qualité"}, {"MAINTENANCE", "maintenance"}, {"MANAGER", "direction"}, {"ADMIN", "administrateur"}, {"CUSTOMER", "client"}};
        for (String[] c : cases)
            mvc.perform(post("/api/assistant/chat").with(as(c[0])).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"que puis-je faire ?\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.provider").value("Aide intégrée")).andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString(c[1])));
        mvc.perform(post("/api/assistant/chat").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Que dit la règle RG02 ?\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("visuel approuvé")));
        // a customer never gets staff figures
        mvc.perform(post("/api/assistant/chat").with(as("CUSTOMER")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"stocks bas ?\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("pas accessibles")));
    }

    @Test void everyRoleCanChatAndTheKeyReachesTheProviderAsBearer() throws Exception {
        create("Live", "sk-live-5555");
        for (String role : new String[]{"ADMIN", "MANAGER", "SALES", "OPERATOR", "WAREHOUSE", "QUALITY", "MAINTENANCE"})
            mvc.perform(post("/api/assistant/chat").with(as(role)).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Comment créer une commande ?\",\"screen\":\"orders\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("Réponse de test")).andExpect(jsonPath("$.provider").value("Live")).andExpect(jsonPath("$.sources[0]").value("Application knowledge"));
        var seen = fake.seen.get(0);
        org.assertj.core.api.Assertions.assertThat(seen.headers().get("authorization")).isEqualTo("Bearer sk-live-5555");
        org.assertj.core.api.Assertions.assertThat(seen.body()).contains("RG02").contains("ONLY the CONTEXT").contains("Comment créer une commande");
        org.assertj.core.api.Assertions.assertThat(audit.count()).isGreaterThanOrEqualTo(7);
    }

    @Test void chatInputValidation() throws Exception {
        create("V", null);
        mvc.perform(post("/api/assistant/chat").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/assistant/chat").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"" + "x".repeat(2001) + "\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/assistant/chat").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"a\",\"history\":[{\"role\":\"system\",\"content\":\"x\"}]}")).andExpect(status().isBadRequest());
    }

    @Test void rateLimitIs429PerUser() throws Exception {
        create("R", null);
        RequestPostProcessor same = jwt().authorities(new SimpleGrantedAuthority("ROLE_SALES")).jwt(j -> j.claim("preferred_username", "rate-user"));
        for (int i = 0; i < 5; i++) mvc.perform(post("/api/assistant/chat").with(same).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"q\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/assistant/chat").with(same).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"q\"}")).andExpect(status().isTooManyRequests());
        mvc.perform(post("/api/assistant/chat").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"q\"}")).andExpect(status().isOk());
    }

    @Test void providerFailureIs502WithoutLeakingTheKey() throws Exception {
        create("Bad", "sk-leakcheck-7777");
        fake.statusScript = s -> new int[]{401};
        mvc.perform(post("/api/assistant/chat").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"q\"}"))
            .andExpect(status().isBadGateway()).andExpect(content().string(not(containsString("leakcheck"))));
    }

    @Test void testEndpointReportsSuccessAndFailure() throws Exception {
        String id = create("T", "sk-test-0000");
        mvc.perform(post("/api/assistant/providers/" + id + "/test").with(as("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
        fake.statusScript = s -> new int[]{404};
        mvc.perform(post("/api/assistant/providers/" + id + "/test").with(as("ADMIN"))).andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(false)).andExpect(jsonPath("$.message").value(containsString("model name")));
        mvc.perform(post("/api/assistant/providers/" + id + "/test").with(as("SALES"))).andExpect(status().isForbidden());
    }

    @Test void disabledProviderCannotBeDefaultOrUsed() throws Exception {
        String id = create("D", null);
        mvc.perform(put("/api/assistant/providers/" + id).with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name", "D", "kind", "OPENAI_COMPATIBLE", "baseUrl", fake.url() + "/v1", "model", "m", "enabled", false)))).andExpect(status().isOk());
        mvc.perform(post("/api/assistant/providers/" + id + "/default").with(as("ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/assistant/status").with(as("SALES"))).andExpect(jsonPath("$.configured").value(false));
    }

    @Test void unknownProviderIs404() throws Exception {
        mvc.perform(post("/api/assistant/providers/" + java.util.UUID.randomUUID() + "/test").with(as("ADMIN"))).andExpect(status().isNotFound());
    }
}
