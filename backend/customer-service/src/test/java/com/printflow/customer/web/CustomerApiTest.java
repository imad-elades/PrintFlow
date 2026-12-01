package com.printflow.customer.web;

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
class CustomerApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", role.toLowerCase()).claim("email", "customer@printflow.test"));
    }

    String body(Map<String, Object> m) throws Exception { return json.writeValueAsString(m); }

    @Test void withoutTokenIs401() throws Exception {
        mvc.perform(get("/api/customers")).andExpect(status().isUnauthorized());
    }

    @Test void operatorIs403() throws Exception {
        mvc.perform(get("/api/customers").with(as("OPERATOR"))).andExpect(status().isForbidden());
    }

    @Test void salesCanCreateReadSearchAndUpdate() throws Exception {
        String res = mvc.perform(post("/api/customers").with(as("SALES")).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("customerCode", "C-001", "type", "BUSINESS", "displayName", "Atlas Textile", "email", "contact@atlas.test", "ice", "001234"))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true)).andReturn().getResponse().getContentAsString();
        String id = json.readTree(res).get("id").asText();
        mvc.perform(get("/api/customers/" + id).with(as("MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Atlas Textile"));
        mvc.perform(get("/api/customers").param("search", "atlas").with(as("SALES"))).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].customerCode").value("C-001"));
        mvc.perform(put("/api/customers/" + id).with(as("SALES")).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("customerCode", "C-001", "type", "BUSINESS", "displayName", "Atlas Textile SARL", "active", false))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/customers").param("active", "true").param("search", "atlas").with(as("SALES"))).andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test void validationErrorIs400() throws Exception {
        mvc.perform(post("/api/customers").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content(body(Map.of("type", "BUSINESS"))))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.customerCode").exists());
    }

    @Test void duplicateCodeIs409() throws Exception {
        Map<String, Object> c = Map.of("customerCode", "C-DUP", "type", "INDIVIDUAL", "displayName", "A");
        mvc.perform(post("/api/customers").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content(body(c))).andExpect(status().isCreated());
        mvc.perform(post("/api/customers").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content(body(c))).andExpect(status().isConflict());
    }

    @Test void unknownIs404() throws Exception {
        mvc.perform(get("/api/customers/00000000-0000-0000-0000-000000000001").with(as("SALES"))).andExpect(status().isNotFound());
    }

    @Test void salesCannotDelete() throws Exception {
        mvc.perform(delete("/api/customers/00000000-0000-0000-0000-000000000001").with(as("SALES"))).andExpect(status().isForbidden());
    }

    @Test void addressesLinkedByCustomerId() throws Exception {
        String res = mvc.perform(post("/api/customers").with(as("SALES")).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("customerCode", "C-ADDR", "type", "BUSINESS", "displayName", "Addr Co")))).andReturn().getResponse().getContentAsString();
        String id = json.readTree(res).get("id").asText();
        mvc.perform(post("/api/addresses").with(as("SALES")).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("customerId", id, "street", "12 Rue Hassan II", "city", "Beni Mellal", "country", "MA"))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.billing").value(false));
        mvc.perform(get("/api/addresses").param("customerId", id).with(as("SALES"))).andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test void customerPortalReturnsOwnRecordByEmail() throws Exception {
        mvc.perform(post("/api/customers").with(as("SALES")).contentType(MediaType.APPLICATION_JSON)
                .content(body(Map.of("customerCode", "C-ME", "type", "INDIVIDUAL", "displayName", "Me", "email", "customer@printflow.test")))).andExpect(status().isCreated());
        mvc.perform(get("/api/customers/me").with(as("CUSTOMER"))).andExpect(status().isOk()).andExpect(jsonPath("$.customerCode").value("C-ME"));
        mvc.perform(get("/api/customers").with(as("CUSTOMER"))).andExpect(status().isForbidden());
    }

    @Test void userAdminIsAdminOnly() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        for (String r : new String[]{"MANAGER", "SALES", "OPERATOR", "CUSTOMER"})
            mvc.perform(get("/api/admin/users").with(as(r))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/users").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
    }

    @Test void userAdminValidatesInputBeforeCallingKeycloak() throws Exception {
        mvc.perform(post("/api/admin/users").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"x\",\"email\":\"a@b.co\",\"roles\":[\"ROLE_SALES\"]}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/users").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"karim.b\",\"email\":\"bad\",\"roles\":[\"ROLE_SALES\"]}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/users").with(as("ADMIN")).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"karim.b\",\"email\":\"k@b.co\",\"roles\":[\"ROLE_SERVICE\"]}")).andExpect(status().isBadRequest());
    }
}
