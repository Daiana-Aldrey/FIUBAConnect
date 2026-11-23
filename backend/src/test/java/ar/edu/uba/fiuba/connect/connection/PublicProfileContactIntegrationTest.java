package ar.edu.uba.fiuba.connect.connection;

import ar.edu.uba.fiuba.connect.storage.StorageService;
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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class PublicProfileContactIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @MockitoBean StorageService storage;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    @Test void padronYMailSoloSeVenEntreConexiones() throws Exception {
        long viewer = student("viewer", "viewer@fi.uba.ar", "100001");
        long target = student("target", "target@fi.uba.ar", "109876");

        mvc.perform(get("/connections/profile/" + target).with(oidcLogin().idToken(t -> t.subject("viewer"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.padron").doesNotExist())
            .andExpect(jsonPath("$.institutionalEmail").doesNotExist());

        db.update("INSERT INTO user_connections (user_a_id, user_b_id) VALUES (?, ?)",
                Math.min(viewer, target), Math.max(viewer, target));

        mvc.perform(get("/connections/profile/" + target).with(oidcLogin().idToken(t -> t.subject("viewer"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.padron").value("109876"))
            .andExpect(jsonPath("$.institutionalEmail").value("target@fi.uba.ar"));
    }

    private long student(String googleId, String email, String padron) {
        long id = db.queryForObject("""
                INSERT INTO users (google_id, onboarding_completed, account_status)
                VALUES (?, TRUE, 'ACTIVE') RETURNING id
                """, Long.class, googleId);
        db.update("""
                INSERT INTO personal_data (user_id, institutional_email, padron, first_name, last_name)
                VALUES (?, ?, ?, 'Nombre', 'Apellido')
                """, id, email, padron);
        return id;
    }
}
