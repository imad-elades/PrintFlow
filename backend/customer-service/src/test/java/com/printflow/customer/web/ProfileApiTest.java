package com.printflow.customer.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileApiTest {
    @Autowired MockMvc mvc;

    static RequestPostProcessor as(String user, String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)).jwt(j -> j.claim("preferred_username", user));
    }
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0, 1, 2, 3};

    @Test void noTokenIs401() throws Exception {
        mvc.perform(get("/api/profile/me")).andExpect(status().isUnauthorized());
    }

    @Test void anyRoleReadsEmptyThenUpdatesOwnProfile() throws Exception {
        mvc.perform(get("/api/profile/me").with(as("magasinier", "WAREHOUSE"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.username").value("magasinier")).andExpect(jsonPath("$.hasPhoto").value(false));
        mvc.perform(put("/api/profile/me").with(as("magasinier", "WAREHOUSE")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Karim B.\",\"phone\":\"+212 6 12 34 56 78\",\"jobTitle\":\"Magasinier\",\"contactEmail\":\"karim@atelier.test\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Karim B."));
        // another user does not see it
        mvc.perform(get("/api/profile/me").with(as("autre", "OPERATOR"))).andExpect(jsonPath("$.displayName").doesNotExist());
    }

    @Test void validation() throws Exception {
        mvc.perform(put("/api/profile/me").with(as("v", "SALES")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"phone\":\"abc<script>\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/profile/me").with(as("v", "SALES")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contactEmail\":\"not-an-email\"}")).andExpect(status().isBadRequest());
    }

    @Test void photoUploadServeDeleteAndRejects() throws Exception {
        mvc.perform(multipart("/api/profile/me/photo").file(new MockMultipartFile("file", "a.png", "image/png", PNG))
                .with(r -> { r.setMethod("PUT"); return r; }).with(as("p1", "QUALITY")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.hasPhoto").value(true));
        mvc.perform(get("/api/profile/me/photo").with(as("p1", "QUALITY"))).andExpect(status().isOk())
            .andExpect(content().contentType("image/png")).andExpect(content().bytes(PNG));
        mvc.perform(get("/api/profile/me/photo").with(as("p2", "QUALITY"))).andExpect(status().isNotFound());
        // lying content type: an HTML file declared as png is refused
        mvc.perform(multipart("/api/profile/me/photo").file(new MockMultipartFile("file", "a.png", "image/png", "<html>x</html>".getBytes()))
                .with(r -> { r.setMethod("PUT"); return r; }).with(as("p1", "QUALITY"))).andExpect(status().isBadRequest());
        // too big
        mvc.perform(multipart("/api/profile/me/photo").file(new MockMultipartFile("file", "a.png", "image/png", new byte[600 * 1024]))
                .with(r -> { r.setMethod("PUT"); return r; }).with(as("p1", "QUALITY"))).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/profile/me/photo").with(as("p1", "QUALITY"))).andExpect(jsonPath("$.hasPhoto").value(false));
    }
}
