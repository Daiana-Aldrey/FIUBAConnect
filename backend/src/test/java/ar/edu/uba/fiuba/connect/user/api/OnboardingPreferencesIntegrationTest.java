package ar.edu.uba.fiuba.connect.user.api;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OnboardingPreferencesIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("fiuba_connect_test")
            .withUsername("fiuba_connect")
            .withPassword("fiuba_connect");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired UserRepository users;
    @Autowired MockMvc mvc;

    @Test
    @Transactional
    void editaInteresesYPreferenciasElegidosAlRegistrarse() throws Exception {
        users.saveAndFlush(User.register("user", "intereses@fi.uba.ar", "Prueba", "Intereses"));

        mvc.perform(post("/users/me/onboarding").with(oidcLogin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"interests": ["DEPORTES", "PROYECTOS"], "campus": "PASEO_COLON", "shift": "MANANA"}
                                """))
                .andExpect(status().isNoContent());

        // Mantiene PROYECTOS, saca DEPORTES, suma IDIOMAS y cambia sede y turno
        mvc.perform(put("/users/me/onboarding").with(oidcLogin()).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"interests": ["PROYECTOS", "IDIOMAS"], "campus": "LAS_HERAS", "shift": "NOCHE"}
                                """))
                .andExpect(status().isNoContent());

        mvc.perform(get("/users/me/onboarding").with(oidcLogin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interests.length()").value(2))
                .andExpect(jsonPath("$.interests[?(@ == 'PROYECTOS')]").exists())
                .andExpect(jsonPath("$.interests[?(@ == 'IDIOMAS')]").exists())
                .andExpect(jsonPath("$.campus").value("LAS_HERAS"))
                .andExpect(jsonPath("$.shift").value("NOCHE"));
    }
}
