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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.http.MediaType.APPLICATION_JSON;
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
        long foroGeneral = id("INSERT INTO professorships (subject_code, name) VALUES ('SRC', 'Foro General · Test') RETURNING id");
        post("QUESTION", "SRC", otra, derivadas, "Otro tema", "x");
        post("QUESTION", "SRC-OTRA", otherProf, otherTopic, "Otra materia", "x");
        mvc.perform(get("/forums/search").param("subject_code", "SRC").param("professorship_id", String.valueOf(otra))
                .param("topic_id", String.valueOf(limites)).with(login()))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(otherProfessorship));
        mvc.perform(get("/forums/search").param("subject_code", "SRC").param("professorship_id", String.valueOf(foroGeneral))
                .param("topic_id", String.valueOf(limites)).with(login()))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(general));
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

        db.update("INSERT INTO academic_subject_retakes (user_id, career_code, plan_code, subject_code) VALUES (?, '018', 'unassigned', 'SRC-CUR')", user);

        // Final pendiente conserva la prioridad, sin duplicar resultados.
        db.update("UPDATE academic_subject_courses SET state = 'COMPLETED' WHERE user_id = ? AND subject_code = 'SRC-CUR'", user);
        mvc.perform(get("/forums/search").param("q", "zigoformes").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_elements").value(3))
            .andExpect(jsonPath("$.items[0].id").value(mine))
            .andExpect(jsonPath("$.items[0].in_my_courses").value(true));

        // Recursada sin cursada actual también tiene prioridad.
        db.update("DELETE FROM academic_subject_courses WHERE user_id = ? AND subject_code = 'SRC-CUR'", user);
        mvc.perform(get("/forums/search").param("q", "zigoformes").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_elements").value(3))
            .andExpect(jsonPath("$.items[0].id").value(mine))
            .andExpect(jsonPath("$.items[0].in_my_courses").value(true));

        // Aprobada con historial de recursada pierde esa prioridad.
        db.update("INSERT INTO academic_approved_subjects (user_id, career_code, plan_code, subject_code) VALUES (?, '018', 'unassigned', 'SRC-CUR')", user);
        mvc.perform(get("/forums/search").param("q", "zigoformes").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total_elements").value(3))
            .andExpect(jsonPath("$.items[0].id").value(titleMatch))
            .andExpect(jsonPath("$.items[0].in_my_courses").value(false));

    }

    @Test void relevancePrioritizesFollowedSpacesAndRemovesOnUnfollow() throws Exception {
        long postNormal = post("QUESTION", "SRC", acero, limites, "Consulta normal", "algo");
        long postFollowed = post("QUESTION", "SRC-OTRA", otherProf, otherTopic, "Consulta seguida", "algo");

        // Sin seguir nada
        mvc.perform(get("/forums/search").param("q", "consulta").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].id").value(postFollowed))
            .andExpect(jsonPath("$.items[0].is_followed").value(false));

        // Seguir materia SRC
        db.update("INSERT INTO followed_subjects (user_id, subject_code) VALUES (?, 'SRC')", user);

        mvc.perform(get("/forums/search").param("q", "consulta").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].id").value(postNormal))
            .andExpect(jsonPath("$.items[0].is_followed").value(true))
            .andExpect(jsonPath("$.items[1].id").value(postFollowed))
            .andExpect(jsonPath("$.items[1].is_followed").value(false));

        // Dejar de seguir materia SRC
        db.update("DELETE FROM followed_subjects WHERE user_id = ? AND subject_code = 'SRC'", user);

        // Seguir cátedra de SRC-OTRA
        db.update("INSERT INTO followed_professorships (user_id, professorship_id) VALUES (?, ?)", user, otherProf);

        mvc.perform(get("/forums/search").param("q", "consulta").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].id").value(postFollowed))
            .andExpect(jsonPath("$.items[0].is_followed").value(true))
            .andExpect(jsonPath("$.items[1].id").value(postNormal))
            .andExpect(jsonPath("$.items[1].is_followed").value(false));

        // Dejar de seguir cátedra elimina priorización
        db.update("DELETE FROM followed_professorships WHERE user_id = ? AND professorship_id = ?", user, otherProf);

        mvc.perform(get("/forums/search").param("q", "consulta").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].is_followed").value(false))
            .andExpect(jsonPath("$.items[1].is_followed").value(false));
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

    @Test void sortsByNewest() throws Exception {
        long older = post("QUESTION", "SRC", acero, limites, "Epsilon", "x");
        long recent = post("QUESTION", "SRC", acero, limites, "Otra consulta", "Sobre epsilon");
        db.update("UPDATE posts SET created_at = ?::timestamptz WHERE id = ?",
                "2026-10-01T12:00:00Z", older);
        db.update("UPDATE posts SET created_at = ?::timestamptz WHERE id = ?",
                "2026-10-20T12:00:00Z", recent);

        mvc.perform(get("/forums/search").param("subject_code", "SRC")
                        .param("q", "epsilon").param("sort", "NEWEST").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[0].id").value(recent))
            .andExpect(jsonPath("$.items[1].id").value(older));

        // Orden del listado normal: explícito en cátedra y por defecto en materia.
        mvc.perform(get("/forums/posts").param("subject_code", "SRC")
                        .param("professorship_id", String.valueOf(acero))
                        .param("sort", "NEWEST").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].id").value(recent))
            .andExpect(jsonPath("$.items[1].id").value(older));
        mvc.perform(get("/forums/posts").param("subject_code", "SRC")
                        .param("size", "1").param("page", "1").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(older));

    }

    @Test void sortsByRating() throws Exception {
        long titleMatch = post("MATERIAL", "SRC", acero, limites, "Epsilon", "x");
        long betterRated = post("MATERIAL", "SRC", acero, limites, "Otro material", "Sobre epsilon");
        vote(titleMatch, voter1, "LIKE");
        vote(titleMatch, voter2, "DISLIKE");
        vote(betterRated, voter1, "LIKE");
        db.update("UPDATE posts SET created_at = ?::timestamptz WHERE id = ?",
                "2026-10-01T12:00:00Z", betterRated);
        db.update("UPDATE posts SET created_at = ?::timestamptz WHERE id = ?",
                "2026-10-20T12:00:00Z", titleMatch);

        mvc.perform(get("/forums/search").param("subject_code", "SRC")
                        .param("q", "epsilon").param("sort", "RATING").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2))
            .andExpect(jsonPath("$.items[0].id").value(betterRated))
            .andExpect(jsonPath("$.items[1].id").value(titleMatch));

        for (String order : new String[] {"RATING", "RELEVANCE"}) {
            mvc.perform(get("/forums/posts").param("subject_code", "SRC")
                            .param("professorship_id", String.valueOf(acero))
                            .param("sort", order).param("size", "1").with(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(2))
                .andExpect(jsonPath("$.total_pages").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(betterRated));
            mvc.perform(get("/forums/posts").param("subject_code", "SRC")
                            .param("professorship_id", String.valueOf(acero))
                            .param("sort", order).param("size", "1")
                            .param("page", "1").with(login()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(titleMatch));
        }

    }

    @Test void rejectsInvalidSort() throws Exception {
        mvc.perform(get("/forums/search").param("sort", "FOO").with(login()))
            .andExpect(status().isBadRequest());

        mvc.perform(get("/forums/posts").param("subject_code", "SRC")
                        .param("sort", "FOO").with(login()))
            .andExpect(status().isBadRequest());

    }

    @Test void authorCanMarkAndUnmarkOutdated() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Consulta", "Contenido");

        mvc.perform(patch("/forums/posts/{id}/outdated", question)
                .with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":true}"))
            .andExpect(status().isNoContent());

        mvc.perform(get("/forums/posts/{id}", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outdated").value(true))
            .andExpect(jsonPath("$.can_mark_outdated").value(true));

        mvc.perform(get("/forums/search").param("subject_code", "SRC").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].id").value(question))
            .andExpect(jsonPath("$.items[0].outdated").value(true));

        mvc.perform(patch("/forums/posts/{id}/outdated", question)
                .with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":false}"))
            .andExpect(status().isNoContent());

        mvc.perform(get("/forums/posts/{id}", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outdated").value(false));
    }

    @Test void anotherUserCannotMarkOutdated() throws Exception {
        long material = post("MATERIAL", "SRC", null, limites, "Apunte", "Contenido");

        mvc.perform(patch("/forums/posts/{id}/outdated", material)
                .with(oidcLogin().idToken(token -> token.subject("srch-voter-1")))
                .with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":true}"))
            .andExpect(status().isForbidden());

        mvc.perform(get("/forums/posts/{id}", material)
                .with(oidcLogin().idToken(token -> token.subject("srch-voter-1"))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outdated").value(false))
            .andExpect(jsonPath("$.can_mark_outdated").value(false));
    }

    @Test void markingUnknownPostIsNotFound() throws Exception {
        mvc.perform(patch("/forums/posts/{id}/outdated", Long.MAX_VALUE)
                .with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":true}"))
            .andExpect(status().isNotFound());
    }

    @Test void markingOutdatedRequiresSession() throws Exception {
        mvc.perform(patch("/forums/posts/{id}/outdated", Long.MAX_VALUE)
                .with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":true}"))
            .andExpect(status().isUnauthorized());
    }

    @Test void markingOutdatedRequiresCompletedOnboarding() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Consulta", "Contenido");
        db.update("UPDATE users SET onboarding_completed = false WHERE id = ?", user);

        mvc.perform(patch("/forums/posts/{id}/outdated", question)
                .with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":true}"))
            .andExpect(status().isForbidden());
    }

    @Test void outdatedValueIsRequired() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Consulta", "Contenido");

        for (String body : new String[] {"{}", "{\"outdated\":null}"}) {
            mvc.perform(patch("/forums/posts/{id}/outdated", question)
                    .with(login()).with(csrf()).contentType(APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isBadRequest());
        }

        mvc.perform(get("/forums/posts/{id}", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.outdated").value(false));
    }

    @Test void listsAndRelatedMaterialsExposeOutdated() throws Exception {
        long question = post("QUESTION", "SRC", acero, limites, "Consulta", "Contenido");
        long material = post("MATERIAL", "SRC", null, limites, "Apunte", "Contenido");

        mvc.perform(patch("/forums/posts/{id}/outdated", material)
                .with(login()).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"outdated\":true}"))
            .andExpect(status().isNoContent());

        mvc.perform(get("/forums/posts").param("subject_code", "SRC")
                .param("type", "MATERIAL").with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].id").value(material))
            .andExpect(jsonPath("$.items[0].outdated").value(true));

        mvc.perform(get("/forums/posts/{id}/suggestions", question).with(login()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.materials.length()").value(1))
            .andExpect(jsonPath("$.materials[0].id").value(material))
            .andExpect(jsonPath("$.materials[0].outdated").value(true));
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
        return id("""
            INSERT INTO posts (author_id, type, subject_code, professorship_id, topic_id, title, body, parent_id, root_id, depth)
            SELECT ?, 'COMMENT', p.subject_code, p.professorship_id, p.topic_id, NULL, ?, p.id, p.id, 1
            FROM posts p WHERE p.id = ? RETURNING id
            """, voter1, body, post);
    }

    private void vote(long post, long voter, String vote) {
        db.update("INSERT INTO content_ratings (content_type, content_id, user_id, vote_type) "
            + "SELECT CASE WHEN type = 'MATERIAL' THEN 'POST_MATERIAL' ELSE 'POST_QUESTION' END, id, ?, ? FROM posts WHERE id = ?", voter, vote, post);
    }
}
