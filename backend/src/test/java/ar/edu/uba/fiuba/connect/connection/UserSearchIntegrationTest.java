package ar.edu.uba.fiuba.connect.connection;

import ar.edu.uba.fiuba.connect.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class UserSearchIntegrationTest {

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

    private long viewer;

    @BeforeEach
    void setUp() {
        viewer = createUser("search-viewer", "Mauro", "Buscador", "036", true, "ACTIVE");
    }

    private long createUser(String googleId, String firstName, String lastName, String career,
                            boolean onboardingCompleted, String status) {
        long id = db.queryForObject(
                "INSERT INTO users (google_id, onboarding_completed, account_status) VALUES (?, ?, ?) RETURNING id",
                Long.class, googleId, onboardingCompleted, status);
        db.update("INSERT INTO personal_data (user_id, institutional_email, first_name, last_name, career_code) "
                        + "VALUES (?, ?, ?, ?, ?)",
                id, googleId + "@fi.uba.ar", firstName, lastName, career);
        return id;
    }

    private long createUser(String googleId, String firstName, String lastName) {
        return createUser(googleId, firstName, lastName, "036", true, "ACTIVE");
    }

    private MockHttpServletRequestBuilder search(String query) {
        return get("/connections/search")
                .param("q", query)
                .with(oidcLogin().idToken(t -> t.subject("search-viewer")));
    }

    @Test
    @DisplayName("Encuentra estudiantes ignorando tildes y mayúsculas, y no se incluye a sí mismo")
    void search_isAccentAndCaseInsensitive() throws Exception {
        long lucia = createUser("search-u1", "Lucía", "Martínez");
        createUser("search-u2", "Santiago", "Pérez");

        mvc.perform(search("LUCIA martinez"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(1)))
                .andExpect(jsonPath("$.results[0].userId").value(lucia))
                .andExpect(jsonPath("$.results[0].name").value("Lucía Martínez"))
                .andExpect(jsonPath("$.results[0].careerCode").value("036"))
                .andExpect(jsonPath("$.results[0].connectionStatus").value("NONE"))
                .andExpect(jsonPath("$.hasMore").value(false));

        mvc.perform(search("buscador"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(0)));
    }

    @Test
    @DisplayName("Excluye cuentas inactivas, sin onboarding y bloqueos en ambas direcciones")
    void search_excludesUnavailableUsers() throws Exception {
        long visible = createUser("search-u1", "Xanthe", "Visible");
        createUser("search-u2", "Xanthe", "Suspendida", "036", true, "SUSPENDED");
        createUser("search-u3", "Xanthe", "Pendiente", "036", false, "ACTIVE");
        long blockedByMe = createUser("search-u4", "Xanthe", "Bloqueada");
        long blockedMe = createUser("search-u5", "Xanthe", "Bloqueadora");
        db.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", viewer, blockedByMe);
        db.update("INSERT INTO user_blocks (blocker_id, blocked_id) VALUES (?, ?)", blockedMe, viewer);

        mvc.perform(search("xanthe"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(1)))
                .andExpect(jsonPath("$.results[0].userId").value(visible));
    }

    @Test
    @DisplayName("Informa el estado de conexión de cada resultado")
    void search_reportsConnectionStatus() throws Exception {
        long connected = createUser("search-u1", "Pabliux", "Conectado");
        long sentTo = createUser("search-u2", "Pabliux", "Enviado");
        long receivedFrom = createUser("search-u3", "Pabliux", "Recibido");
        long rejected = createUser("search-u4", "Pabliux", "Rechazo");
        createUser("search-u5", "Pabliux", "Nuevo");

        db.update("INSERT INTO user_connections (user_a_id, user_b_id) VALUES (?, ?)",
                Math.min(viewer, connected), Math.max(viewer, connected));
        long sentRequest = db.queryForObject(
                "INSERT INTO connection_requests (from_user_id, to_user_id) VALUES (?, ?) RETURNING id",
                Long.class, viewer, sentTo);
        long receivedRequest = db.queryForObject(
                "INSERT INTO connection_requests (from_user_id, to_user_id) VALUES (?, ?) RETURNING id",
                Long.class, receivedFrom, viewer);
        db.update("INSERT INTO connection_rejection_cooldowns (requester_id, target_id) VALUES (?, ?)", viewer, rejected);

        String base = "$.results[?(@.name == 'Pabliux %s')]";
        mvc.perform(search("pabliux").param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(5)))
                .andExpect(jsonPath(base.formatted("Conectado") + ".connectionStatus").value("CONNECTED"))
                .andExpect(jsonPath(base.formatted("Enviado") + ".connectionStatus").value("PENDING_SENT"))
                .andExpect(jsonPath(base.formatted("Enviado") + ".requestId").value((int) sentRequest))
                .andExpect(jsonPath(base.formatted("Recibido") + ".connectionStatus").value("PENDING_RECEIVED"))
                .andExpect(jsonPath(base.formatted("Recibido") + ".requestId").value((int) receivedRequest))
                .andExpect(jsonPath(base.formatted("Rechazo") + ".connectionStatus").value("COOLDOWN"))
                .andExpect(jsonPath(base.formatted("Nuevo") + ".connectionStatus").value("NONE"));
    }

    @Test
    @DisplayName("Filtra por carrera, pagina resultados y prioriza coincidencias al inicio del nombre")
    void search_filtersPaginatesAndRanks() throws Exception {
        createUser("search-u1", "Quorin", "Gómez", "036", true, "ACTIVE");
        createUser("search-u2", "Carla", "Quorin", "036", true, "ACTIVE");
        createUser("search-u3", "Quorina", "López", "020", true, "ACTIVE");
        // Solo contiene "quor" (no empieza así); va último aunque "Aquorin" sea alfabéticamente primero.
        createUser("search-u4", "Juan", "Aquorin", "036", true, "ACTIVE");

        mvc.perform(search("quor").param("career", "036"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(3)))
                .andExpect(jsonPath("$.results[0:2].name", containsInAnyOrder("Quorin Gómez", "Carla Quorin")))
                .andExpect(jsonPath("$.results[2].name").value("Juan Aquorin"));

        mvc.perform(search("quor").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(1)))
                .andExpect(jsonPath("$.hasMore").value(true));

        mvc.perform(search("quor").param("limit", "2").param("offset", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results", hasSize(2)))
                .andExpect(jsonPath("$.results[1].name").value("Juan Aquorin"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    @DisplayName("Rechaza búsquedas demasiado cortas o límites inválidos")
    void search_validatesParameters() throws Exception {
        mvc.perform(search(" a ")).andExpect(status().isBadRequest());
        mvc.perform(search("xanthe").param("limit", "0")).andExpect(status().isBadRequest());
        mvc.perform(search("xanthe").param("limit", "51")).andExpect(status().isBadRequest());
        mvc.perform(search("xanthe").param("offset", "-1")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Requiere sesión iniciada")
    void search_requiresAuthentication() throws Exception {
        mvc.perform(get("/connections/search").param("q", "ana"))
                .andExpect(status().is(anyOf(is(401), is(302), is(403))));
    }
}
