package ar.edu.uba.fiuba.connect.forum;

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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ForumSearchIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    long user, voter1, voter2, acero, otra, otherProf, limites, derivadas, otherTopic;

    @BeforeEach void seed() {
        user = user("srch-user");
        voter1 = user("srch-voter-1");
        voter2 = user("srch-voter-2");
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('SRC', 'Análisis'), ('SRC-OTRA', 'Física')");
        acero = id("INSERT INTO professorships (subject_code, name) VALUES ('SRC', 'Acero') RETURNING id");
        otra = id("INSERT INTO professorships (subject_code, name) VALUES ('SRC', 'Otra') RETURNING id");
        otherProf = id("INSERT INTO professorships (subject_code, name) VALUES ('SRC-OTRA', 'Fisica A') RETURNING id");
        limites = topic("SRC", "Límites");
        derivadas = topic("SRC", "Derivadas");
        otherTopic = topic("SRC-OTRA", "Cinemática");
    }

    @Test void requiresSession() throws Exception {
        mvc.perform(get("/forums/search")).andExpect(status().isUnauthorized());
    }

    @Test void rejectsInvalidType() throws Exception {
        mvc.perform(get("/forums/search").param("type", "FOO").with(login())).andExpect(status().isBadRequest());
    }

    @Test void filtersByType() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Consulta", "x");
        long answer = comment(question, "Respuesta");
        long material = post("MATERIAL", "SRC", null, limites, "Apunte", "x");
        mvc.perform(get("/forums/search").param("type", "question").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(question));
        mvc.perform(get("/forums/search").param("type", "ANSWER").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(answer));
        mvc.perform(get("/forums/search").param("type", "material").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(material));
    }

    @Test void unknownContextIsNotFound() throws Exception {
        mvc.perform(get("/forums/search").param("subject_code", "NOPE").with(login())).andExpect(status().isNotFound());
        mvc.perform(get("/forums/search").param("subject_code", "SRC").param("topic_id", String.valueOf(otherTopic)).with(login()))
            .andExpect(status().isNotFound());
    }

    @Test void findsQuestionsAnswersAndMaterialsIgnoringCaseAndAccents() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Duda sobre límites laterales", "Cuerpo");
        long answer = comment(post("QUESTION", "SRC", acero, limites, "Otra consulta", "Cuerpo"), "Usá LIMITES laterales");
        long material = post("MATERIAL", "SRC", null, limites, "Apunte", "Resumen de limites");
        post("QUESTION", "SRC", acero, derivadas, "Regla de la cadena", "Nada que ver");
        mvc.perform(get("/forums/search").param("q", "Limites").param("subject_code", "SRC").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_elements").value(3))
            .andExpect(jsonPath("$.items[?(@.kind == 'QUESTION')].id").value(org.hamcrest.Matchers.contains((int) question)))
            .andExpect(jsonPath("$.items[?(@.kind == 'ANSWER')].id").value(org.hamcrest.Matchers.contains((int) answer)))
            .andExpect(jsonPath("$.items[?(@.kind == 'MATERIAL')].id").value(org.hamcrest.Matchers.contains((int) material)));
    }

    @Test void answersLinkToTheirQuestion() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Consulta", "Cuerpo");
        comment(question, "Respuesta con epsilon");
        mvc.perform(get("/forums/search").param("q", "epsilon").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].kind").value("ANSWER"))
            .andExpect(jsonPath("$.items[0].post_id").value(question))
            .andExpect(jsonPath("$.items[0].title").value("Consulta"));
    }

    @Test void everyTermMustMatch() throws Exception {
        long both = post("QUESTION", "SRC", acero, limites, "Límites infinitos", "Cuerpo");
        post("QUESTION", "SRC", acero, limites, "Límites finitos", "Cuerpo");
        mvc.perform(get("/forums/search").param("q", "limites infinitos").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(both));
    }

    @Test void filtersByContext() throws Exception {
        post("QUESTION", "SRC", acero, limites, "De Acero", "x");
        long otherProfessorship = post("QUESTION", "SRC", otra, limites, "De Otra", "x");
        long general = post("MATERIAL", "SRC", null, limites, "General", "x");
        post("QUESTION", "SRC", otra, derivadas, "Otro tema", "x");
        post("QUESTION", "SRC-OTRA", otherProf, otherTopic, "Otra materia", "x");
        mvc.perform(get("/forums/search").param("subject_code", "SRC").param("professorship_id", String.valueOf(otra))
                .param("topic_id", String.valueOf(limites)).with(login()))
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[0].id").value(general))
            .andExpect(jsonPath("$.items[1].id").value(otherProfessorship));
    }

    @Test void relevanceTiesAreBrokenByRating() throws Exception {
        long liked = post("MATERIAL", "SRC", null, limites, "Muy votado", "x");
        vote(liked, voter1, "LIKE");
        vote(liked, voter2, "LIKE");
        long disliked = post("MATERIAL", "SRC", null, limites, "Mal votado", "x");
        vote(disliked, voter1, "DISLIKE");
        long neutral = post("MATERIAL", "SRC", null, limites, "Sin votos", "x");
        mvc.perform(get("/forums/search").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items[0].id").value(liked))
            .andExpect(jsonPath("$.items[1].id").value(neutral))
            .andExpect(jsonPath("$.items[2].id").value(disliked));
    }

    @Test void relevancePrioritizesSubjectsInProgressThenTitleMatches() throws Exception {
        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name) VALUES ('018', 'unassigned', 'SRC-CUR', 'Física')");
        db.update("INSERT INTO forum_subject_codes (code, forum_subject_code) VALUES ('SRC-CUR', 'SRC-OTRA')");
        db.update("INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state) VALUES (?, '018', 'unassigned', 'SRC-CUR', 'IN_PROGRESS')", user);
        long titleMatch = post("QUESTION", "SRC", acero, limites, "Zigoformes", "x");
        long bodyMatch = post("QUESTION", "SRC", acero, limites, "Otra", "Sobre zigoformes");
        long mine = post("QUESTION", "SRC-OTRA", otherProf, otherTopic, "Duda", "Sobre zigoformes");
        mvc.perform(get("/forums/search").param("q", "zigoformes").with(login()))
            .andExpect(jsonPath("$.items[0].id").value(mine))
            .andExpect(jsonPath("$.items[0].in_my_courses").value(true))
            .andExpect(jsonPath("$.items[1].id").value(titleMatch))
            .andExpect(jsonPath("$.items[1].in_my_courses").value(false))
            .andExpect(jsonPath("$.items[2].id").value(bodyMatch));
    }

    @Test void likeWildcardsAreLiteral() throws Exception {
        post("QUESTION", "SRC", acero, limites, "Cualquier cosa", "x");
        mvc.perform(get("/forums/search").param("q", "%").param("subject_code", "SRC").with(login()))
            .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test void paginates() throws Exception {
        for (int i = 0; i < 5; i++) post("QUESTION", "SRC", acero, limites, "Pregunta " + i, "x");
        mvc.perform(get("/forums/search").param("subject_code", "SRC").param("size", "2").param("page", "2").with(login()))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.total_elements").value(5))
            .andExpect(jsonPath("$.total_pages").value(3));
    }

    private RequestPostProcessor login() {
        return oidcLogin().idToken(token -> token.subject("srch-user"));
    }

    private long id(String sql, Object... args) {
        return db.queryForObject(sql, Long.class, args);
    }

    private long user(String googleId) {
        return id("INSERT INTO users (google_id, onboarding_completed) VALUES (?, true) RETURNING id", googleId);
    }

    private long topic(String subject, String name) {
        return id("INSERT INTO topics (subject_code, name) VALUES (?, ?) ON CONFLICT (subject_code, name) DO UPDATE SET name = EXCLUDED.name RETURNING id", subject, name);
    }

    private long post(String type, String subject, Long professorship, long topic, String title, String body) {
        String kind = type.equals("MATERIAL") ? "APUNTE" : null;
        return id("INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp()) RETURNING id",
            user, type, subject, professorship, topic, title, body, kind);
    }

    private long comment(long post, String body) {
        return id("INSERT INTO comments (post_id, author_id, body) VALUES (?, ?, ?) RETURNING id", post, voter1, body);
    }

    private void vote(long post, long voter, String vote) {
        db.update("INSERT INTO material_ratings (post_id, user_id, vote_type) VALUES (?, ?, ?)", post, voter, vote);
    }
}
