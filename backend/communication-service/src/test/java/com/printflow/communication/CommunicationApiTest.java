package com.printflow.communication;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommunicationApiTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json;
    static RequestPostProcessor as(String user, String role) { return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", user)); }
    String id(String body) throws Exception { return json.readTree(body).path("id").asText(); }
    String send(String url, RequestPostProcessor who, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(who).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getContentAsString();
    }

    @Test void anonymousAndCustomerAreRejected() throws Exception {
        mvc.perform(get("/api/comm/channels")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/comm/channels").with(as("c", "CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test void directMessageIsPrivateAndCountsUnread() throws Exception {
        mvc.perform(get("/api/comm/channels").with(as("alice", "OPERATOR"))).andExpect(status().isOk());
        mvc.perform(get("/api/comm/channels").with(as("bob", "WAREHOUSE"))).andExpect(status().isOk());
        mvc.perform(get("/api/comm/channels").with(as("eve", "QUALITY"))).andExpect(status().isOk());
        String ch = id(send("/api/comm/channels/direct", as("alice", "OPERATOR"), "{\"username\":\"bob\"}"));
        mvc.perform(post("/api/comm/channels/" + ch + "/messages").with(as("alice", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Salut Bob, encre dispo ?\"}")).andExpect(status().isCreated());
        mvc.perform(get("/api/comm/channels/unread-total").with(as("bob", "WAREHOUSE"))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(get("/api/comm/channels/" + ch + "/messages").with(as("eve", "QUALITY"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/comm/channels/" + ch + "/messages").with(as("bob", "WAREHOUSE"))).andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].author").value("alice"));
        mvc.perform(get("/api/comm/channels/unread-total").with(as("bob", "WAREHOUSE"))).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(post("/api/comm/channels/direct").with(as("alice", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"alice\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/comm/channels/direct").with(as("alice", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"ghost\"}")).andExpect(status().isBadRequest());
    }

    @Test void groupOwnershipRules() throws Exception {
        mvc.perform(get("/api/comm/channels").with(as("gm", "MANAGER")));
        mvc.perform(get("/api/comm/channels").with(as("g1", "OPERATOR")));
        mvc.perform(get("/api/comm/channels").with(as("g2", "OPERATOR")));
        String g = id(send("/api/comm/channels", as("gm", "MANAGER"), "{\"name\":\"Équipe nuit\",\"members\":[\"g1\"]}"));
        mvc.perform(get("/api/comm/channels/" + g + "/members").with(as("g2", "OPERATOR"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/comm/channels/" + g + "/members").with(as("g1", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"usernames\":[\"g2\"]}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/comm/channels/" + g + "/members").with(as("gm", "MANAGER")).contentType(MediaType.APPLICATION_JSON).content("{\"usernames\":[\"g2\"]}")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(3)));
        mvc.perform(get("/api/comm/channels/" + g + "/messages").with(as("g2", "OPERATOR"))).andExpect(status().isOk());
    }

    @Test void kanbanFlowSprintAndValidation() throws Exception {
        mvc.perform(get("/api/comm/agile/boards").with(as("lead", "PRODUCTION_MANAGER"))).andExpect(jsonPath("$[0].name").value("Atelier"));
        mvc.perform(get("/api/comm/channels").with(as("worker", "OPERATOR")));
        String board = json.readTree(mvc.perform(get("/api/comm/agile/boards").with(as("lead", "PRODUCTION_MANAGER"))).andReturn().getResponse().getContentAsString()).at("/0/id").asText();
        mvc.perform(post("/api/comm/agile/boards/" + board + "/sprints").with(as("worker", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"S1\",\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-14\"}")).andExpect(status().isForbidden());
        String sp = id(send("/api/comm/agile/boards/" + board + "/sprints", as("lead", "PRODUCTION_MANAGER"), "{\"name\":\"S1\",\"startDate\":\"2026-12-01\",\"endDate\":\"2026-12-14\"}"));
        mvc.perform(post("/api/comm/agile/boards/" + board + "/sprints").with(as("lead", "PRODUCTION_MANAGER")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"bad\",\"startDate\":\"2026-12-14\",\"endDate\":\"2026-12-01\"}")).andExpect(status().isBadRequest());
        String t = id(send("/api/comm/agile/boards/" + board + "/tasks", as("lead", "PRODUCTION_MANAGER"), "{\"title\":\"Régler la Heidelberg\",\"priority\":\"high\",\"points\":3,\"assignee\":\"worker\",\"sprintId\":\"" + sp + "\",\"refType\":\"MACHINE\",\"refId\":\"m1\"}"));
        mvc.perform(post("/api/comm/agile/boards/" + board + "/tasks").with(as("lead", "PRODUCTION_MANAGER")).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\",\"assignee\":\"nobody\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/comm/agile/sprints/" + sp + "/start").with(as("lead", "PRODUCTION_MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        mvc.perform(post("/api/comm/agile/tasks/" + t + "/move").with(as("worker", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"flying\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/comm/agile/tasks/" + t + "/move").with(as("worker", "OPERATOR")).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"done\"}")).andExpect(jsonPath("$.status").value("DONE")).andExpect(jsonPath("$.completedAt").exists());
        mvc.perform(get("/api/comm/agile/boards/" + board + "/sprints").with(as("lead", "PRODUCTION_MANAGER"))).andExpect(jsonPath("$[0].pointsDone").value(3)).andExpect(jsonPath("$[0].doneCount").value(1));
        mvc.perform(post("/api/comm/agile/sprints/" + sp + "/close").with(as("lead", "PRODUCTION_MANAGER"))).andExpect(jsonPath("$.status").value("CLOSED"));
        mvc.perform(delete("/api/comm/agile/tasks/" + t).with(as("other", "SALES"))).andExpect(status().isForbidden());
    }

    @Test void planningEventsAndInvitations() throws Exception {
        mvc.perform(get("/api/comm/channels").with(as("pm", "MANAGER")));
        mvc.perform(get("/api/comm/channels").with(as("att", "SALES")));
        send("/api/comm/planning", as("pm", "MANAGER"), "{\"title\":\"Revue hebdo\",\"kind\":\"meeting\",\"startAt\":1000,\"endAt\":2000,\"attendees\":[\"att\"]}");
        mvc.perform(get("/api/comm/planning/mine?from=0").with(as("att", "SALES"))).andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].attendees[0]").value("att"));
        mvc.perform(post("/api/comm/planning").with(as("pm", "MANAGER")).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\",\"startAt\":5,\"endAt\":1}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/comm/planning/sync-production").with(as("att", "SALES"))).andExpect(status().isForbidden());
    }
}
