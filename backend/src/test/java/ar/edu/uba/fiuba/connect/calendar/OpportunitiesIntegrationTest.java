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

import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OpportunitiesIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    // "Zqx" hace que las búsquedas no choquen con los eventos del seed
    private final LocalDate today = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));

    @BeforeEach void seed() {
        db.update("INSERT INTO users (google_id, onboarding_completed) VALUES ('opp-user', true)");
        event("Zqx taller de Docker", "Contenedores", "TALLERES", "Laboratorio 1", today.plusDays(10), today.plusDays(10), null);
        event("Zqx charla pasada", "Ya terminó", "CHARLAS", "Aula Magna", today.minusDays(3), today.minusDays(1), null);
        event("Zqx hackathon", "Competencia", "ACTIVIDADES", "Hall central", today.plusDays(5), today.plusDays(6), LocalTime.of(10, 0));
        event("Zqx charla de Robótica", "Brazos industriales", "CHARLAS", "Aula 402", today.plusDays(5), today.plusDays(5), null);
        event("Zqx inscripción", "No es un evento", "INSCRIPCIONES", "Online", today.plusDays(2), today.plusDays(4), null);
        event("Zqx charla en curso", "Empezó ayer", "CHARLAS", "Online", today.minusDays(1), today, null);
    }

    @Test void requiresSession() throws Exception {
        mvc.perform(get("/academic-events/opportunities")).andExpect(status().isUnauthorized());
    }

    @Test void listsOnlyActiveEventsChronologicallyWithLocation() throws Exception {
        mvc.perform(get("/academic-events/opportunities").param("q", "zqx").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[*].title").value(contains(
                "Zqx charla en curso", "Zqx charla de Robótica", "Zqx hackathon", "Zqx taller de Docker")))
            .andExpect(jsonPath("$[2].location").value("Hall central"))
            .andExpect(jsonPath("$[2].startTime").value("10:00:00"));
    }

    @Test void searchIgnoresCaseAndAccentsAcrossTitleDescriptionAndLocation() throws Exception {
        mvc.perform(get("/academic-events/opportunities").param("q", "ROBOTICA zqx").with(login()))
            .andExpect(jsonPath("$[*].title").value(contains("Zqx charla de Robótica")));
        mvc.perform(get("/academic-events/opportunities").param("q", "laboratorio zqx").with(login()))
            .andExpect(jsonPath("$[*].title").value(contains("Zqx taller de Docker")));
    }

    @Test void filtersByCategory() throws Exception {
        mvc.perform(get("/academic-events/opportunities").param("q", "zqx").param("category", "talleres").with(login()))
            .andExpect(jsonPath("$[*].title").value(contains("Zqx taller de Docker")));
    }

    @Test void returnsEmptyListWhenNothingMatches() throws Exception {
        mvc.perform(get("/academic-events/opportunities").param("q", "zqx inexistente").with(login()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test void rejectsCategoriesOutsideEventsAndOpportunities() throws Exception {
        mvc.perform(get("/academic-events/opportunities").param("category", "TRAMITES").with(login()))
            .andExpect(status().isBadRequest());
    }

    private void event(String title, String description, String category, String location,
                       LocalDate start, LocalDate end, LocalTime startTime) {
        db.update("""
                INSERT INTO academic_events (title, description, category, location, start_date, end_date, start_time, end_time)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                title, description, category, location, Date.valueOf(start), Date.valueOf(end),
                startTime == null ? null : Time.valueOf(startTime),
                startTime == null ? null : Time.valueOf(startTime.plusHours(2)));
    }

    private RequestPostProcessor login() {
        return oidcLogin().idToken(token -> token.subject("opp-user"));
    }
}
