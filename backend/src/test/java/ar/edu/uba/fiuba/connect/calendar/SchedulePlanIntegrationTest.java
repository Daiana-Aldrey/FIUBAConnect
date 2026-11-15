package ar.edu.uba.fiuba.connect.calendar;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** PUT /agenda/schedule-plan reemplaza los bloques de cursada del Planificador en una sola transacción. */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SchedulePlanIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    long user;

    @BeforeEach void seed() {
        user = db.queryForObject("INSERT INTO users (google_id, onboarding_completed) VALUES ('plan-user', true) RETURNING id", Long.class);
    }

    @Test void replacesOnlyPreviousScheduleBlocks() throws Exception {
        mvc.perform(post("/agenda").with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"title\":\"Turno médico\",\"startDate\":\"2026-03-10\",\"category\":\"PERSONAL\"}"))
            .andExpect(status().isCreated());
        mvc.perform(put("/agenda/schedule-plan").with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content(plan("Análisis II", 3)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(3))
            .andExpect(jsonPath("$[0].category").value("CURSADA"));

        mvc.perform(put("/agenda/schedule-plan").with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content(plan("Física II", 2)))
            .andExpect(status().isOk());

        assertThat(count("CURSADA")).isEqualTo(2);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_events WHERE user_id = ? AND title LIKE 'Análisis%'", Integer.class, user)).isZero();
        assertThat(count("PERSONAL")).isEqualTo(1);
    }

    @Test void invalidBlockLeavesPreviousPlanUntouched() throws Exception {
        mvc.perform(put("/agenda/schedule-plan").with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content(plan("Análisis II", 2)))
            .andExpect(status().isOk());

        mvc.perform(put("/agenda/schedule-plan").with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"events\":[{\"title\":\"\",\"startDate\":\"2026-03-10\"}]}"))
            .andExpect(status().isBadRequest());

        assertThat(count("CURSADA")).isEqualTo(2);
    }

    private int count(String category) {
        return db.queryForObject("SELECT COUNT(*) FROM user_events WHERE user_id = ? AND category = ?", Integer.class, user, category);
    }

    private static String plan(String subject, int blocks) {
        StringBuilder sb = new StringBuilder("{\"events\":[");
        for (int i = 0; i < blocks; i++) {
            sb.append(i > 0 ? "," : "")
              .append("{\"title\":\"").append(subject).append(" · 18:00–22:00\",\"description\":\"Docente · Sede\",")
              .append("\"startDate\":\"2026-03-").append(String.format("%02d", 10 + i * 7)).append("\",")
              .append("\"category\":\"CURSADA\",\"color\":\"#2563eb\"}");
        }
        return sb.append("]}").toString();
    }

    private RequestPostProcessor login() {
        return oidcLogin().idToken(token -> token.subject("plan-user"));
    }
}
