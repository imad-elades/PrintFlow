package com.printflow.notification;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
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
class NotificationApiTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json;

    static RequestPostProcessor as(String user, String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", user));
    }
    String body(Map<String, Object> m) throws Exception { return json.writeValueAsString(m); }

    @Test void anonymousIs401() throws Exception { mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized()); }

    @Test void roleBroadcastIsVisibleToRoleOnlyAndReadStateIsPerUser() throws Exception {
        mvc.perform(post("/api/notifications").with(as("manager", "MANAGER")).contentType(MediaType.APPLICATION_JSON)
            .content(body(Map.of("recipientRole", "WAREHOUSE", "type", "STOCK_LOW", "severity", "WARNING", "title", "Encre basse", "link", "/stocks"))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.created").value(true));
        mvc.perform(get("/api/notifications/unread-count").with(as("wh1", "WAREHOUSE"))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(get("/api/notifications/unread-count").with(as("wh2", "WAREHOUSE"))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(get("/api/notifications/unread-count").with(as("sales1", "SALES"))).andExpect(jsonPath("$.unread").value(0));
        String id = json.readTree(mvc.perform(get("/api/notifications").with(as("wh1", "WAREHOUSE"))).andReturn().getResponse().getContentAsString()).at("/items/0/id").asText();
        mvc.perform(post("/api/notifications/" + id + "/read").with(as("wh1", "WAREHOUSE"))).andExpect(status().isOk());
        mvc.perform(get("/api/notifications/unread-count").with(as("wh1", "WAREHOUSE"))).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(get("/api/notifications/unread-count").with(as("wh2", "WAREHOUSE"))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(post("/api/notifications/" + id + "/read").with(as("sales1", "SALES"))).andExpect(status().isNotFound());
    }

    @Test void directMessageAndDedupAndReadAll() throws Exception {
        String b = body(Map.of("recipientUser", "op9", "type", "TASK_ASSIGNED", "title", "Tâche", "dedupKey", "k1"));
        mvc.perform(post("/api/notifications").with(as("prodmanager", "PRODUCTION_MANAGER")).contentType(MediaType.APPLICATION_JSON).content(b)).andExpect(jsonPath("$.created").value(true));
        mvc.perform(post("/api/notifications").with(as("prodmanager", "PRODUCTION_MANAGER")).contentType(MediaType.APPLICATION_JSON).content(b)).andExpect(jsonPath("$.created").value(false));
        mvc.perform(get("/api/notifications").with(as("op9", "OPERATOR"))).andExpect(jsonPath("$.items", hasSize(1))).andExpect(jsonPath("$.unread").value(1));
        mvc.perform(post("/api/notifications/read-all").with(as("op9", "OPERATOR"))).andExpect(jsonPath("$.marked").value(1));
        mvc.perform(get("/api/notifications?unread=true").with(as("op9", "OPERATOR"))).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/notifications").with(as("someone-else", "OPERATOR"))).andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test void mutedTypeIsHiddenAndValidationWorks() throws Exception {
        mvc.perform(put("/api/notifications/preferences/NEWS").with(as("q1", "QUALITY")).contentType(MediaType.APPLICATION_JSON).content("{\"muted\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.NEWS").value(true));
        mvc.perform(post("/api/notifications").with(as("admin", "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("recipientRole", "QUALITY", "type", "NEWS", "title", "x")))).andExpect(status().isCreated());
        mvc.perform(get("/api/notifications/unread-count").with(as("q1", "QUALITY"))).andExpect(jsonPath("$.unread").value(0));
        mvc.perform(post("/api/notifications").with(as("admin", "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("type", "X", "title", "t")))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/notifications").with(as("admin", "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("recipientRole", "NOPE", "type", "X", "title", "t")))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/notifications").with(as("admin", "ADMIN")).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("recipientRole", "QUALITY", "type", "X", "title", "t", "link", "http://evil.example")))).andExpect(status().isBadRequest());
    }

    @Test void customersAndOperatorsCannotPublish() throws Exception {
        for (String role : new String[]{"CUSTOMER", "OPERATOR", "WAREHOUSE", "QUALITY"})
            mvc.perform(post("/api/notifications").with(as("u", role)).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("recipientRole", "ADMIN", "type", "X", "title", "t")))).andExpect(status().isForbidden());
    }
}
