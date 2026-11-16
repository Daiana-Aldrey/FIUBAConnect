package ar.edu.uba.fiuba.connect.connection;

import ar.edu.uba.fiuba.connect.storage.StorageService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ConnectionDisconnectIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @MockitoBean
    StorageService storage;

    @Autowired
    JdbcTemplate db;

    @Autowired
    MockMvc mvc;

    private long createUser(String googleId, String firstName, String lastName) {
        long id = db.queryForObject(
                "INSERT INTO users (google_id, onboarding_completed, account_status) VALUES (?, true, 'ACTIVE') RETURNING id",
                Long.class,
                googleId
        );
        db.update(
                "INSERT INTO personal_data (user_id, institutional_email, first_name, last_name, career_code) VALUES (?, ?, ?, ?, '036')",
                id, googleId + "@fi.uba.ar", firstName, lastName
        );
        return id;
    }

    private void createConnection(long userA, long userB) {
        db.update("INSERT INTO user_connections (user_a_id, user_b_id) VALUES (?, ?)",
                Math.min(userA, userB), Math.max(userA, userB));
    }

    private int connectionRows(long userA, long userB) {
        Integer rows = db.queryForObject(
                "SELECT COUNT(*) FROM user_connections WHERE user_a_id = ? AND user_b_id = ?",
                Integer.class, Math.min(userA, userB), Math.max(userA, userB));
        return rows;
    }

    @Test
    @DisplayName("Desconectarse quita la conexión, el chat queda en solo lectura y se puede volver a conectar")
    void disconnect_removesConnectionAndAllowsReconnect() throws Exception {
        long userA = createUser("google-u1", "Daiana", "A.");
        long userB = createUser("google-u2", "Nicolás", "F.");
        createConnection(userA, userB);
        long convId = db.queryForObject(
                "INSERT INTO conversations (user_a_id, user_b_id, context_label) VALUES (?, ?, 'CONEXIÓN DIRECTA') RETURNING id",
                Long.class, Math.min(userA, userB), Math.max(userA, userB));

        // 1. Desconectarse desde A
        mvc.perform(delete("/connections/connections/" + userB)
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf()))
                .andExpect(status().isNoContent());
        assertEquals(0, connectionRows(userA, userB));

        // 2. El estado vuelve a NONE para ambos
        mvc.perform(get("/connections/status/" + userB)
                .with(oidcLogin().idToken(t -> t.subject("google-u1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NONE"));

        // 3. El chat deja de permitir escribir, pero el historial sigue visible
        mvc.perform(get("/conversations/" + convId + "/messages")
                .with(oidcLogin().idToken(t -> t.subject("google-u2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canReply").value(false));
        mvc.perform(post("/conversations/" + convId + "/messages")
                .with(oidcLogin().idToken(t -> t.subject("google-u2")))
                .with(csrf())
                .contentType("application/json")
                .content("{\"content\": \"hola\"}"))
                .andExpect(status().isForbidden());

        // 4. Volver a conectar: nueva solicitud de B a A (la anterior aceptada no bloquea) y aceptación de A
        String requestJson = mvc.perform(post("/connections/requests")
                .with(oidcLogin().idToken(t -> t.subject("google-u2")))
                .with(csrf())
                .contentType("application/json")
                .content(String.format("{\"targetUserId\": %d}", userA)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long requestId = JsonPath.parse(requestJson).read("$.id", Long.class);

        mvc.perform(put("/connections/requests/" + requestId + "/accept")
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf()))
                .andExpect(status().isOk());
        assertEquals(1, connectionRows(userA, userB));

        // 5. Desconectarse desde B (el lado que no había desconectado antes) también funciona
        mvc.perform(delete("/connections/connections/" + userA)
                .with(oidcLogin().idToken(t -> t.subject("google-u2")))
                .with(csrf()))
                .andExpect(status().isNoContent());
        assertEquals(0, connectionRows(userA, userB));
    }

    @Test
    @DisplayName("Desconectarse de alguien con quien no hay conexión responde 404 sin tocar nada")
    void disconnect_notConnectedReturnsNotFound() throws Exception {
        createUser("google-u1", "Daiana", "A.");
        long userB = createUser("google-u2", "Nicolás", "F.");

        mvc.perform(delete("/connections/connections/" + userB)
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("No se puede desconectar de uno mismo")
    void disconnect_selfReturnsBadRequest() throws Exception {
        long userA = createUser("google-u1", "Daiana", "A.");

        mvc.perform(delete("/connections/connections/" + userA)
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf()))
                .andExpect(status().isBadRequest());
    }
}
