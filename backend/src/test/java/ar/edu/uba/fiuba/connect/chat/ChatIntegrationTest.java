package ar.edu.uba.fiuba.connect.chat;

import ar.edu.uba.fiuba.connect.storage.StorageService;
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

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ChatIntegrationTest {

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
        long a = Math.min(userA, userB);
        long b = Math.max(userA, userB);
        db.update("INSERT INTO user_connections (user_a_id, user_b_id) VALUES (?, ?) ON CONFLICT DO NOTHING", a, b);
    }

    @Test
    @DisplayName("Inicio o recuperación de conversación entre usuarios conectados")
    void getOrCreateConversation_connectedUsers() throws Exception {
        long userA = createUser("google-u1", "Daiana", "A.");
        long userB = createUser("google-u2", "Nicolás", "F.");
        createConnection(userA, userB);

        // Crear conversación (una solicitud aceptada no debe quedar etiquetada como MATCH 1X1)
        String jsonRequest = String.format("{\"targetUserId\": %d}", userB);
        String createdId = mvc.perform(post("/conversations")
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf())
                .contentType("application/json")
                .content(jsonRequest))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.connectionStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.canReply").value(true))
                .andExpect(jsonPath("$.otherUser.id").value(userB))
                .andExpect(jsonPath("$.otherUser.name").value("Nicolás F."))
                .andExpect(jsonPath("$.contextBadge").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long conversationId = com.jayway.jsonpath.JsonPath.parse(createdId).read("$.id", Long.class);

        // Recuperar la misma conversación (idempotencia), también desde el otro extremo del par
        mvc.perform(post("/conversations")
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf())
                .contentType("application/json")
                .content(jsonRequest))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(conversationId));
        mvc.perform(post("/conversations")
                .with(oidcLogin().idToken(t -> t.subject("google-u2")))
                .with(csrf())
                .contentType("application/json")
                .content(String.format("{\"targetUserId\": %d}", userA)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(conversationId));

        Integer rows = db.queryForObject(
                "SELECT COUNT(*) FROM conversations WHERE user_a_id = ? AND user_b_id = ?",
                Integer.class, Math.min(userA, userB), Math.max(userA, userB));
        org.junit.jupiter.api.Assertions.assertEquals(1, rows);
    }

    @Test
    @DisplayName("Rechazo 403 al intentar iniciar chat sin conexión activa y sin crear la fila")
    void getOrCreateConversation_rejectedWhenNotConnected() throws Exception {
        long userA = createUser("google-u1", "Daiana", "A.");
        long userB = createUser("google-u2", "Nicolás", "F.");
        // Sin conexión

        String jsonRequest = String.format("{\"targetUserId\": %d}", userB);
        mvc.perform(post("/conversations")
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf())
                .contentType("application/json")
                .content(jsonRequest))
                .andExpect(status().isForbidden());

        Integer rows = db.queryForObject(
                "SELECT COUNT(*) FROM conversations WHERE user_a_id = ? AND user_b_id = ?",
                Integer.class, Math.min(userA, userB), Math.max(userA, userB));
        org.junit.jupiter.api.Assertions.assertEquals(0, rows);
    }

    @Test
    @DisplayName("Listar conversaciones no crea usuarios, conexiones ni chats demo para usuarios reales")
    void getConversations_neverCreatesDemoDataForRealUsers() throws Exception {
        createUser("google-u1", "Daiana", "A.");

        mvc.perform(get("/conversations")
                .with(oidcLogin().idToken(t -> t.subject("google-u1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        Integer demoUsers = db.queryForObject(
                "SELECT COUNT(*) FROM users WHERE google_id LIKE 'seed-chat-%'", Integer.class);
        Integer conversations = db.queryForObject("SELECT COUNT(*) FROM conversations", Integer.class);
        Integer connections = db.queryForObject("SELECT COUNT(*) FROM user_connections", Integer.class);
        org.junit.jupiter.api.Assertions.assertEquals(0, demoUsers);
        org.junit.jupiter.api.Assertions.assertEquals(0, conversations);
        org.junit.jupiter.api.Assertions.assertEquals(0, connections);
    }

    @Test
    @DisplayName("Envío de mensaje, actualización de último mensaje y notificación al receptor")
    void sendMessage_successAndNotification() throws Exception {
        long userA = createUser("google-u1", "Daiana", "A.");
        long userB = createUser("google-u2", "Nicolás", "F.");
        createConnection(userA, userB);

        long convId = db.queryForObject(
                "INSERT INTO conversations (user_a_id, user_b_id, context_label) VALUES (?, ?, 'MATCH 1X1') RETURNING id",
                Long.class,
                Math.min(userA, userB), Math.max(userA, userB)
        );

        String messagePayload = "{\"content\": \"¡Hola Nicolás! Probando envío de mensaje.\"}";
        mvc.perform(post("/conversations/" + convId + "/messages")
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf())
                .contentType("application/json")
                .content(messagePayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("¡Hola Nicolás! Probando envío de mensaje."))
                .andExpect(jsonPath("$.isMine").value(true));

        // Verificar que se haya creado la notificación para Nicolás
        Integer notifCount = db.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND type = 'NEW_MESSAGE'",
                Integer.class,
                userB
        );
        org.junit.jupiter.api.Assertions.assertEquals(1, notifCount);

        // Listar mensajes: debe figurar el mensaje recién enviado
        mvc.perform(get("/conversations/" + convId + "/messages")
                .with(oidcLogin().idToken(t -> t.subject("google-u2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.messages[0].content").value("¡Hola Nicolás! Probando envío de mensaje."))
                .andExpect(jsonPath("$.messages[0].isMine").value(false))
                .andExpect(jsonPath("$.canReply").value(true));
    }

    @Test
    @DisplayName("Revocación de conexión: Bloquea envío (403) pero mantiene historial en modo solo lectura")
    void revokedConnection_readOnlyMode() throws Exception {
        long userA = createUser("google-u1", "Daiana", "A.");
        long userB = createUser("google-u2", "Lautaro", "R.");
        createConnection(userA, userB);

        long convId = db.queryForObject(
                "INSERT INTO conversations (user_a_id, user_b_id, context_label) VALUES (?, ?, 'MATCH 1X1') RETURNING id",
                Long.class,
                Math.min(userA, userB), Math.max(userA, userB)
        );

        // Enviar un mensaje inicial mientras están conectados
        db.update("INSERT INTO messages (conversation_id, sender_id, content) VALUES (?, ?, 'Mensaje antes de desconectar')",
                convId, userA);

        // Revocar la conexión eliminando el registro de user_connections
        long a = Math.min(userA, userB);
        long b = Math.max(userA, userB);
        db.update("DELETE FROM user_connections WHERE user_a_id = ? AND user_b_id = ?", a, b);

        // 1. Intentar enviar nuevo mensaje -> Debe retornar 403 Forbidden
        mvc.perform(post("/conversations/" + convId + "/messages")
                .with(oidcLogin().idToken(t -> t.subject("google-u1")))
                .with(csrf())
                .contentType("application/json")
                .content("{\"content\": \"¿Seguís ahí?\"}"))
                .andExpect(status().isForbidden());

        // 2. Consultar historial -> Debe responder 200 OK con canReply = false y connectionStatus = 'INACTIVE'
        mvc.perform(get("/conversations/" + convId + "/messages")
                .with(oidcLogin().idToken(t -> t.subject("google-u1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connectionStatus").value("INACTIVE"))
                .andExpect(jsonPath("$.canReply").value(false))
                .andExpect(jsonPath("$.messages", hasSize(1)))
                .andExpect(jsonPath("$.messages[0].content").value("Mensaje antes de desconectar"));

        // 3. Consultar bandeja de entrada -> sin etiquetas de estado; sólo el flag canReply
        mvc.perform(get("/conversations")
                .with(oidcLogin().idToken(t -> t.subject("google-u1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].connectionStatus").value("INACTIVE"))
                .andExpect(jsonPath("$[0].contextBadge").doesNotExist())
                .andExpect(jsonPath("$[0].canReply").value(false));
    }
}
