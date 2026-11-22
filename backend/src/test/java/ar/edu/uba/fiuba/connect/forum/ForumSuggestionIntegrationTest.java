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
class ForumSuggestionIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    long user, voter1, voter2, acero, otra, otherSubjectProf, limites, derivadas, general, otherSubjectTopic;

    @BeforeEach void seed() {
        user = user("sug-user");
        voter1 = user("sug-voter-1");
        voter2 = user("sug-voter-2");
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('SUG', 'Sugerencias'), ('SUG-OTRA', 'Otra materia')");
        acero = id("INSERT INTO professorships (subject_code, name) VALUES ('SUG', 'Acero') RETURNING id");
        otra = id("INSERT INTO professorships (subject_code, name) VALUES ('SUG', 'Otra') RETURNING id");
        otherSubjectProf = id("INSERT INTO professorships (subject_code, name) VALUES ('SUG-OTRA', 'Acero') RETURNING id");
        limites = topic("SUG", "Límites");
        derivadas = topic("SUG", "Derivadas");
        general = topic("SUG", "General");
        otherSubjectTopic = topic("SUG-OTRA", "Límites");
    }

    @Test void requiresSession() throws Exception {
        mvc.perform(get("/forums/posts/1/suggestions")).andExpect(status().isUnauthorized());
    }

    @Test void unknownPostIsNotFound() throws Exception {
        mvc.perform(get("/forums/posts/999999/suggestions").with(login())).andExpect(status().isNotFound());
    }

    @Test void onlySuggestsSameSubjectAndTopic() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Mi consulta");
        long similar = post("QUESTION", "SUG", acero, limites, "Similar");
        post("QUESTION", "SUG", acero, derivadas, "Otro tema");
        post("QUESTION", "SUG-OTRA", otherSubjectProf, otherSubjectTopic, "Otra materia");
        long material = post("MATERIAL", "SUG", null, limites, "Apunte");
        post("MATERIAL", "SUG", null, derivadas, "Apunte de otro tema");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(1))
            .andExpect(jsonPath("$.questions[0].id").value(similar))
            .andExpect(jsonPath("$.materials.length()").value(1))
            .andExpect(jsonPath("$.materials[0].id").value(material));
    }

    @Test void emptyWhenNothingIsRelated() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Sola");
        post("QUESTION", "SUG", acero, derivadas, "Otro tema");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(0))
            .andExpect(jsonPath("$.answers.length()").value(0))
            .andExpect(jsonPath("$.materials.length()").value(0));
    }

    @Test void materialsGetNoSuggestions() throws Exception {
        long material = post("MATERIAL", "SUG", null, limites, "Apunte");
        post("QUESTION", "SUG", acero, limites, "Consulta");
        mvc.perform(get("/forums/posts/{id}/suggestions", material).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(0))
            .andExpect(jsonPath("$.materials.length()").value(0));
    }

    @Test void excludesNegativelyRatedContent() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Mi consulta");
        long bad = post("MATERIAL", "SUG", acero, limites, "Malo");
        vote(bad, voter1, "DISLIKE");
        long tied = post("MATERIAL", "SUG", acero, limites, "Empatado");
        vote(tied, voter1, "LIKE");
        vote(tied, voter2, "DISLIKE");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(jsonPath("$.materials.length()").value(1))
            .andExpect(jsonPath("$.materials[0].id").value(tied));
    }

    @Test void prioritizesSameProfessorshipThenGeneralMaterial() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Mi consulta");
        long otherProf = post("MATERIAL", "SUG", otra, limites, "De otra cátedra");
        vote(otherProf, voter1, "LIKE");
        vote(otherProf, voter2, "LIKE");
        long generalMaterial = post("MATERIAL", "SUG", null, limites, "General de la materia");
        long sameProf = post("MATERIAL", "SUG", acero, limites, "De Acero");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(jsonPath("$.materials[0].id").value(sameProf))
            .andExpect(jsonPath("$.materials[1].id").value(generalMaterial))
            .andExpect(jsonPath("$.materials[2].id").value(otherProf));
    }

    @Test void prefersAnsweredAndBetterRatedQuestions() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Mi consulta");
        long unanswered = post("QUESTION", "SUG", acero, limites, "Sin respuestas");
        vote(unanswered, voter1, "LIKE");
        long answered = post("QUESTION", "SUG", acero, limites, "Con respuestas");
        comment(answered, voter1, "Respuesta");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(jsonPath("$.questions[0].id").value(answered))
            .andExpect(jsonPath("$.questions[1].id").value(unanswered));
    }

    @Test void doesNotSuggestHighlightedAnswers() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Mi consulta");
        long similar = post("QUESTION", "SUG", acero, limites, "Similar");
        long best = comment(similar, voter1, "La mejor");
        commentVote(best, voter1, "LIKE");
        commentVote(best, voter2, "LIKE");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(1))
            .andExpect(jsonPath("$.answers.length()").value(0));
    }

    @Test void matchesPostsBySharedHashtagsAndIgnoresGenericTags() throws Exception {
        long question = id("INSERT INTO posts (author_id, subject_code, professorship_id, title, body) VALUES (?, 'SUG', ?, 'Helado', 'Cuerpo') RETURNING id", user, acero);
        tag(question, "funciones-de-varias-variables", "Funciones de varias variables");
        tag(question, "consulta", "Consulta");

        long matchedQuestion = id("INSERT INTO posts (author_id, subject_code, professorship_id, title, body) VALUES (?, 'SUG', ?, 'Otra de varias variables', 'Cuerpo') RETURNING id", user, acero);
        tag(matchedQuestion, "funciones-de-varias-variables", "Funciones de varias variables");

        long matchedMaterial = id("INSERT INTO posts (author_id, subject_code, professorship_id, title, body) VALUES (?, 'SUG', ?, 'Apunte varias variables', 'Cuerpo') RETURNING id", user, acero);
        tag(matchedMaterial, "funciones-de-varias-variables", "Funciones de varias variables");
        tag(matchedMaterial, "material", "Material");

        long unrelatedSameGenericTag = id("INSERT INTO posts (author_id, subject_code, professorship_id, title, body) VALUES (?, 'SUG', ?, 'Recuperatorio', 'Cuerpo') RETURNING id", user, acero);
        tag(unrelatedSameGenericTag, "parcial-1", "Parcial 1");
        tag(unrelatedSameGenericTag, "consulta", "Consulta");

        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(1))
            .andExpect(jsonPath("$.questions[0].id").value(matchedQuestion))
            .andExpect(jsonPath("$.materials.length()").value(1))
            .andExpect(jsonPath("$.materials[0].id").value(matchedMaterial));
    }

    @Test void returnsAtMostThreePerList() throws Exception {
        long question = post("QUESTION", "SUG", acero, limites, "Mi consulta");
        for (int i = 0; i < 5; i++) {
            post("QUESTION", "SUG", acero, limites, "Similar " + i);
            post("MATERIAL", "SUG", acero, limites, "Material " + i);
        }
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(jsonPath("$.questions.length()").value(3))
            .andExpect(jsonPath("$.materials.length()").value(3));
    }

    @Test void generalTopicWithoutSharedTagsReturnsEmpty() throws Exception {
        long question = post("QUESTION", "SUG", acero, general, "Consulta general");
        post("QUESTION", "SUG", acero, derivadas, "De derivadas");
        post("QUESTION", "SUG-OTRA", otherSubjectProf, otherSubjectTopic, "Otra materia");
        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.questions.length()").value(0))
            .andExpect(jsonPath("$.materials.length()").value(0));
    }

    private RequestPostProcessor login() {
        return oidcLogin().idToken(token -> token.subject("sug-user"));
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

    private long post(String type, String subject, Long professorship, long topic, String title) {
        String kind = type.equals("MATERIAL") ? "APUNTE" : null;
        return id("INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, material_kind) VALUES (?, ?, ?, ?, ?, ?, 'Cuerpo', ?) RETURNING id",
            user, type, subject, professorship, topic, title, kind);
    }

    private long comment(long post, long author, String body) {
        return id("""
            INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, parent_id, root_id, depth)
            SELECT ?, 'COMMENT', p.subject_code, p.professorship_id, p.topic_id, NULL, ?, p.id, p.id, 1
            FROM posts p WHERE p.id = ? RETURNING id
            """, author, body, post);
    }

    private void vote(long post, long voter, String vote) {
        db.update("INSERT INTO content_ratings (content_type, content_id, user_id, vote_type) "
            + "SELECT CASE WHEN type = 'MATERIAL' THEN 'POST_MATERIAL' ELSE 'POST_QUESTION' END, id, ?, ? FROM posts WHERE id = ?", voter, vote, post);
    }

    private void commentVote(long comment, long voter, String vote) {
        db.update("INSERT INTO content_ratings (content_type, content_id, user_id, vote_type) VALUES ('COMMENT', ?, ?, ?)", comment, voter, vote);
    }

    private void tag(long postId, String slug, String displayName) {
        long tagId = id("INSERT INTO tags (slug, display_name, usage_count) VALUES (?, ?, 1) ON CONFLICT (slug) DO UPDATE SET usage_count = tags.usage_count + 1 RETURNING id", slug, displayName);
        db.update("INSERT INTO post_tags (post_id, tag_id) VALUES (?, ?) ON CONFLICT DO NOTHING", postId, tagId);
    }
}
