package com.printflow.catalog.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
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
class CatalogApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    static RequestPostProcessor as(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", role.toLowerCase()));
    }

    String id(String body) throws Exception { return json.readTree(body).get("id").asText(); }

    String create(String path, String role, Map<String, Object> m) throws Exception {
        return id(mvc.perform(post(path).with(as(role)).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(m)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    @Test void protectedWithoutToken() throws Exception { mvc.perform(get("/api/products")).andExpect(status().isUnauthorized()); }

    @Test void warehouseCannotCreateProduct() throws Exception {
        mvc.perform(post("/api/products").with(as("WAREHOUSE")).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("reference", "X", "name", "X", "category", "TSHIRT", "basePrice", 10)))).andExpect(status().isForbidden());
    }

    @Test void productVariantsFlow() throws Exception {
        String pid = create("/api/products", "SALES", Map.of("reference", "TS-001", "name", "T-shirt coton 180g", "category", "TSHIRT", "basePrice", 45.50));
        create("/api/product-variants", "SALES", Map.of("productId", pid, "sku", "TS-001-M-BLK", "size", "M", "color", "Noir", "extraPrice", 0));
        create("/api/product-variants", "SALES", Map.of("productId", pid, "sku", "TS-001-XL-BLK", "size", "XL", "color", "Noir", "extraPrice", 3));
        mvc.perform(get("/api/products/" + pid + "/variants").with(as("OPERATOR"))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/products/" + UUID.randomUUID() + "/variants").with(as("SALES"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/products").param("category", "TSHIRT").param("search", "coton").with(as("CUSTOMER"))).andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test void negativePriceRejected() throws Exception {
        mvc.perform(post("/api/products").with(as("SALES")).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("reference", "NEG", "name", "N", "category", "POLO", "basePrice", -1)))).andExpect(status().isBadRequest());
    }

    @Test void artworkApprovalWorkflow() throws Exception {
        String cust = UUID.randomUUID().toString();
        String aid = create("/api/artworks", "CUSTOMER", Map.of("customerId", cust, "name", "Logo Atlas"));
        String vid = create("/api/artwork-versions", "CUSTOMER", Map.of("artworkId", aid, "versionNumber", 1, "fileUrl", "https://files.test/logo.png"));
        mvc.perform(get("/api/artwork-versions/" + vid).with(as("SALES"))).andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(post("/api/artwork-versions/" + vid + "/approve").with(as("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/artwork-versions/" + vid + "/approve").with(as("SALES")).contentType(MediaType.APPLICATION_JSON).content("{\"comment\":\"OK\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED")).andExpect(jsonPath("$.reviewComment").value("OK"));
        mvc.perform(post("/api/artwork-versions/" + vid + "/reject").with(as("SALES"))).andExpect(status().isConflict());
    }
}
