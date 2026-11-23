package ar.edu.uba.fiuba.connect.forum;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tags arbitrarios, aristas del grafo y feed personalizado "Para vos". */
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ForumGraphFeedIntegrationTest {
    @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    final ObjectMapper json = new ObjectMapper();

    long viewer, author;

    @BeforeEach void seed() {
        // La base de test trae los seeds de V8/V9; se descartan (rollback al terminar) para aislar el ranking.
        db.update("DELETE FROM posts");
        viewer = user("feed-viewer");
        author = user("feed-author");
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('FEED', 'Algoritmos'), ('FEED-OTRA', 'Química')");
    }

    @Test void feedRequiresSession() throws Exception {
        mvc.perform(get("/forums/feed")).andExpect(status().isUnauthorized());
    }

    @Test void createsPostWithNormalizedDistinctTags() throws Exception {
        long id = create("author", "FEED", "Duda con punteros", "#Parcial 1", "parcial-1", "Válgrind");

        mvc.perform(get("/forums/posts/{id}", id).with(login("feed-viewer")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tags.length()").value(2))
            .andExpect(jsonPath("$.tags[*].slug", hasItem("parcial-1")))
            .andExpect(jsonPath("$.tags[*].slug", hasItem("valgrind")));

        mvc.perform(get("/forums/posts").param("subject_code", "FEED").param("tag", "#valgrind").with(login("feed-viewer")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].tags.length()").value(2));

        mvc.perform(get("/forums/tags").param("q", "val").with(login("feed-viewer")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].slug").value("valgrind"));
    }

    @Test void rejectsMoreThanEightTags() throws Exception {
        mvc.perform(post("/forums/posts").with(login("feed-author")).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"subject_code\":\"FEED\",\"title\":\"T\",\"body\":\"B\",\"tags\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\",\"h\",\"i\"]}"))
            .andExpect(status().isBadRequest());
    }

    @Test void unifiedPostsCanBeRatedAndVotesFeedTagAffinity() throws Exception {
        long id = create("author", "FEED", "Apunte de grafos", "grafos");

        mvc.perform(post("/forums/ratings").with(login("feed-viewer")).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"contentType\":\"POST_QUESTION\",\"contentId\":" + id + ",\"voteType\":\"LIKE\"}"))
            .andExpect(status().isOk());

        Double weight = db.queryForObject("SELECT a.weight FROM user_tag_affinity a JOIN tags t ON t.id = a.tag_id "
                + "WHERE a.user_id = ? AND t.slug = 'grafos'", Double.class, viewer);
        assertThat(weight).isEqualTo(3.0);

        // Retirar el voto quita la arista y la afinidad que aportaba.
        mvc.perform(post("/forums/ratings").with(login("feed-viewer")).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"contentType\":\"POST_QUESTION\",\"contentId\":" + id + ",\"voteType\":\"LIKE\"}"))
            .andExpect(status().isOk());
        Double after = db.queryForObject("SELECT a.weight FROM user_tag_affinity a JOIN tags t ON t.id = a.tag_id "
                + "WHERE a.user_id = ? AND t.slug = 'grafos'", Double.class, viewer);
        assertThat(after).isEqualTo(0.0);
    }

    @Test void savingToLibraryFeedsTagAffinityAndUnsavingRemovesIt() throws Exception {
        long id = create("author", "FEED", "Resumen de grafos", "grafos");
        String affinity = "SELECT a.weight FROM user_tag_affinity a JOIN tags t ON t.id = a.tag_id WHERE a.user_id = ? AND t.slug = 'grafos'";

        mvc.perform(post("/library/posts/{id}", id).with(login("feed-viewer")).with(csrf()))
            .andExpect(status().isOk());
        assertThat(db.queryForObject(affinity, Double.class, viewer)).isEqualTo(3.5);

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/library/posts/{id}", id)
                .with(login("feed-viewer")).with(csrf()))
            .andExpect(status().isNoContent());
        assertThat(db.queryForObject(affinity, Double.class, viewer)).isEqualTo(0.0);
    }

    @Test void feedPrioritizesFollowedSubjectsAndExplainsWhy() throws Exception {
        create("author", "FEED-OTRA", "Estequiometría");
        long followed = create("author", "FEED", "Dijkstra con heap");
        db.update("INSERT INTO followed_subjects (user_id, subject_code) VALUES (?, 'FEED')", viewer);

        JsonNode first = feed("feed-viewer").at("/items/0");
        assertThat(first.at("/post/id").asLong()).isEqualTo(followed);
        assertThat(first.at("/reason_kind").asText()).isEqualTo("SUBJECT");
        assertThat(first.at("/recommendation_reason").asText()).isEqualTo("Porque seguís Algoritmos");
    }

    @Test void feedPrioritizesFollowedProfessorshipsBySubject() throws Exception {
        create("author", "FEED-OTRA", "Estequiometría");
        long profId = db.queryForObject(
                "INSERT INTO professorships (subject_code, name) VALUES ('FEED', 'Cátedra Test') RETURNING id",
                Long.class);
        long followed = create("author", "FEED", "Duda de cátedra");
        db.update("INSERT INTO followed_professorships (user_id, professorship_id) VALUES (?, ?)", viewer, profId);

        JsonNode first = feed("feed-viewer").at("/items/0");
        assertThat(first.at("/post/id").asLong()).isEqualTo(followed);
        assertThat(first.at("/reason_kind").asText()).isEqualTo("SUBJECT");
        assertThat(first.at("/recommendation_reason").asText()).isEqualTo("Porque seguís Algoritmos");
    }

    @Test void feedUsesTagAffinityAcrossSubjects() throws Exception {
        create("author", "FEED-OTRA", "Sin relación", "titulacion");
        long related = create("author", "FEED-OTRA", "Otra duda de valgrind", "valgrind");
        db.update("INSERT INTO tags (slug, display_name) VALUES ('valgrind', 'Valgrind') ON CONFLICT DO NOTHING");
        db.update("INSERT INTO user_tag_affinity (user_id, tag_id, weight) SELECT ?, id, 20 FROM tags WHERE slug = 'valgrind'", viewer);

        java.util.List<JsonNode> items = ownItems(feed("feed-viewer"));
        assertThat(items.get(0).at("/post/id").asLong()).isEqualTo(related);
        assertThat(items.get(0).at("/recommendation_reason").asText()).isEqualTo("Por tu interés en #valgrind");
    }

    @Test void feedExcludesOwnPostsAndPenalizesSeenOnes() throws Exception {
        create("viewer", "FEED", "Mi propia consulta");
        long seen = create("author", "FEED", "Ya la leí");
        long fresh = create("author", "FEED", "Nueva");

        mvc.perform(get("/forums/posts/{id}", seen).with(login("feed-viewer"))).andExpect(status().isOk());

        java.util.List<JsonNode> items = ownItems(feed("feed-viewer"));
        assertThat(items).hasSize(2);
        assertThat(items.get(0).at("/post/id").asLong()).isEqualTo(fresh);
        assertThat(items.get(1).at("/post/id").asLong()).isEqualTo(seen);
    }

    @Test void feedRecentSortIgnoresRelevanceScoreAndOrdersChronologically() throws Exception {
        long highScoreOlder = create("author", "FEED", "Seguida pero anterior");
        db.update("INSERT INTO followed_subjects (user_id, subject_code) VALUES (?, 'FEED')", viewer);
        db.update("UPDATE posts SET created_at = now() - interval '2 days' WHERE id = ?", highScoreOlder);

        long newerUnfollowed = create("author", "FEED-OTRA", "Nueva de otra materia");

        java.util.List<JsonNode> relevant = ownItems(feed("feed-viewer", "RELEVANT"));
        assertThat(relevant).hasSize(1);
        assertThat(relevant.get(0).at("/post/id").asLong()).isEqualTo(highScoreOlder);

        java.util.List<JsonNode> recent = ownItems(feed("feed-viewer", "RECENT"));
        assertThat(recent.get(0).at("/post/id").asLong()).isEqualTo(newerUnfollowed);
        assertThat(recent.get(0).has("recommendation_reason")).isFalse();
        assertThat(recent.get(1).at("/post/id").asLong()).isEqualTo(highScoreOlder);
    }

    @Test void feedRelevantFallsBackToMostLikedWhenNoPrimarySubjectsHaveContent() throws Exception {
        long newerWithCommentNoLikes = create("author", "FEED-OTRA", "Con comentario pero sin likes");
        mvc.perform(post("/forums/posts/" + newerWithCommentNoLikes + "/comments")
                .with(login("feed-viewer")).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"body\":\"Comentario\"}"))
            .andExpect(status().isCreated());

        long olderMostLiked = create("author", "FEED-OTRA", "Con más likes");
        db.update("UPDATE posts SET created_at = now() - interval '5 days' WHERE id = ?", olderMostLiked);
        mvc.perform(post("/forums/ratings").with(login("feed-viewer")).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"contentType\":\"POST_QUESTION\",\"contentId\":" + olderMostLiked + ",\"voteType\":\"LIKE\"}"))
            .andExpect(status().isOk());

        java.util.List<JsonNode> relevant = ownItems(feed("feed-viewer", "RELEVANT"));
        assertThat(relevant.get(0).at("/post/id").asLong()).isEqualTo(olderMostLiked);
        assertThat(relevant.get(0).at("/recommendation_reason").asText()).isEqualTo("Muy valorado por la comunidad");
        assertThat(relevant.get(1).at("/post/id").asLong()).isEqualTo(newerWithCommentNoLikes);
        assertThat(relevant.get(1).has("recommendation_reason")).isFalse();

        // En Recientes nunca debe mostrarse "Muy valorado por la comunidad", aunque tenga comentarios o likes
        java.util.List<JsonNode> recent = ownItems(feed("feed-viewer", "RECENT"));
        assertThat(recent.get(0).at("/post/id").asLong()).isEqualTo(newerWithCommentNoLikes);
        assertThat(recent.get(0).has("recommendation_reason")).isFalse();
        assertThat(recent.get(1).at("/post/id").asLong()).isEqualTo(olderMostLiked);
        assertThat(recent.get(1).has("recommendation_reason")).isFalse();
    }

    @Test void feedPrioritizesInProgressThenEnabledWithExactTagsInBothModes() throws Exception {
        String career = "TFC";
        String plan = "2026";
        db.update("INSERT INTO departments (code, name) VALUES ('TF', 'Depto Test') ON CONFLICT DO NOTHING");
        db.update("INSERT INTO careers (code, name, department_code) VALUES (?, 'Ingeniería Test', 'TF') ON CONFLICT DO NOTHING", career);
        db.update("INSERT INTO academic_plans (career_code, code, name) VALUES (?, ?, 'Plan Test') ON CONFLICT DO NOTHING", career, plan);
        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name, credits, is_cbc, requires_cbc, min_approved_credits) "
                + "VALUES (?, ?, 'FEED', 'Algoritmos', 6, false, false, 0), (?, ?, 'FEED-OTRA', 'Química', 6, false, false, 0)", career, plan, career, plan);
        db.update("INSERT INTO forum_subject_codes (code, forum_subject_code) VALUES ('FEED', 'FEED'), ('FEED-OTRA', 'FEED-OTRA') ON CONFLICT DO NOTHING");
        db.update("INSERT INTO academic_profiles (user_id, career_code, plan_code) VALUES (?, ?, ?)", viewer, career, plan);
        db.update("INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state) VALUES (?, ?, ?, 'FEED', 'IN_PROGRESS')", viewer, career, plan);

        long enabledNewer = create("author", "FEED-OTRA", "Habilitada más nueva");
        long inProgressOlder = create("author", "FEED", "En curso anterior");
        db.update("UPDATE posts SET created_at = now() - interval '1 day' WHERE id = ?", inProgressOlder);

        for (String mode : new String[]{"RELEVANT", "RECENT"}) {
            java.util.List<JsonNode> items = ownItems(feed("feed-viewer", mode));
            assertThat(items).hasSize(2);
            assertThat(items.get(0).at("/post/id").asLong()).isEqualTo(inProgressOlder);
            assertThat(items.get(0).at("/recommendation_reason").asText()).isEqualTo("De materia en curso");
            assertThat(items.get(1).at("/post/id").asLong()).isEqualTo(enabledNewer);
            assertThat(items.get(1).at("/recommendation_reason").asText()).isEqualTo("De materia habilitada");
        }
    }

    @Test void unansweredFollowedReturnsOnlyUnansweredQuestionsFromFollowedSpaces() throws Exception {
        String career = "TFU";
        String plan = "2026";
        db.update("INSERT INTO departments (code, name) VALUES ('TF', 'Depto Test') ON CONFLICT DO NOTHING");
        db.update("INSERT INTO careers (code, name, department_code) VALUES (?, 'Ingeniería Test', 'TF') ON CONFLICT DO NOTHING", career);
        db.update("INSERT INTO academic_plans (career_code, code, name) VALUES (?, ?, 'Plan Test') ON CONFLICT DO NOTHING", career, plan);
        db.update("INSERT INTO academic_subjects (career_code, plan_code, code, name, credits, is_cbc, requires_cbc, min_approved_credits) "
                + "VALUES (?, ?, 'FEED-OTRA', 'Química', 6, false, false, 0) ON CONFLICT DO NOTHING", career, plan);
        db.update("INSERT INTO forum_subject_codes (code, forum_subject_code) VALUES ('FEED-OTRA', 'FEED-OTRA') ON CONFLICT DO NOTHING");
        db.update("INSERT INTO academic_profiles (user_id, career_code, plan_code) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", viewer, career, plan);
        db.update("INSERT INTO academic_subject_courses (user_id, career_code, plan_code, subject_code, state) VALUES (?, ?, ?, 'FEED-OTRA', 'IN_PROGRESS')", viewer, career, plan);

        db.update("INSERT INTO forum_subjects (code, name) VALUES ('FEED-CAT', 'Física') ON CONFLICT DO NOTHING");
        long followedProf = db.queryForObject(
                "INSERT INTO professorships (subject_code, name) VALUES ('FEED-CAT', 'Cátedra Seguida') RETURNING id", Long.class);
        long otherProf = db.queryForObject(
                "INSERT INTO professorships (subject_code, name) VALUES ('FEED-CAT', 'Otra Cátedra') RETURNING id", Long.class);

        db.update("INSERT INTO followed_subjects (user_id, subject_code) VALUES (?, 'FEED')", viewer);
        db.update("INSERT INTO followed_professorships (user_id, professorship_id) VALUES (?, ?)", viewer, followedProf);

        // Debe aparecer: consulta sin respuesta en materia seguida
        long unansweredFollowedSubject = create("author", "FEED", "Duda sin respuesta en seguida");
        // Debe aparecer: consulta sin respuesta en cátedra seguida
        long unansweredFollowedProf = db.queryForObject(
                "INSERT INTO posts (author_id, type, subject_code, professorship_id, title, body) VALUES (?, 'QUESTION', 'FEED-CAT', ?, 'Duda en cátedra seguida', 'Cuerpo') RETURNING id",
                Long.class, author, followedProf);
        // NO debe aparecer: otra cátedra no seguida de FEED-CAT
        db.update("INSERT INTO posts (author_id, type, subject_code, professorship_id, title, body) VALUES (?, 'QUESTION', 'FEED-CAT', ?, 'Duda en otra cátedra', 'Cuerpo')",
                author, otherProf);
        // NO debe aparecer: materia en curso NO seguida
        create("author", "FEED-OTRA", "Duda en materia cursando no seguida");
        // NO debe aparecer: consulta propia
        create("viewer", "FEED", "Mi propia duda");
        // NO debe aparecer: material sin comentarios
        db.update("INSERT INTO posts (author_id, type, subject_code, title, body) VALUES (?, 'MATERIAL', 'FEED', 'Apunte', 'Cuerpo')",
                author);
        // NO debe aparecer: consulta ya respondida
        long answered = create("author", "FEED", "Ya respondida");
        mvc.perform(post("/forums/posts/" + answered + "/comments")
                .with(login("feed-viewer")).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"body\":\"Respuesta\"}"))
                .andExpect(status().isCreated());

        String body = mvc.perform(get("/forums/posts/unanswered-followed").with(login("feed-viewer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        JsonNode items = json.readTree(body).get("items");
        assertThat(java.util.List.of(items.get(0).get("id").asLong(), items.get(1).get("id").asLong()))
                .containsExactlyInAnyOrder(unansweredFollowedSubject, unansweredFollowedProf);
    }

    @Test void feedFiltersBeforePaginating() throws Exception {
        db.update("INSERT INTO followed_subjects (user_id, subject_code) VALUES (?, 'FEED')", viewer);
        long dijkstra = create("author", "FEED", "Dijkstra con heap");
        create("author", "FEED", "Grafos y DIJKSTRA");
        create("author", "FEED", "Árboles AVL");
        long otra = create("author", "FEED-OTRA", "Estequiometría");

        JsonNode page = filtered(new String[] {"q", "dijkstra", "size", "1"});
        assertThat(page.get("total_elements").asInt()).isEqualTo(2);
        assertThat(page.get("total_pages").asInt()).isEqualTo(2);
        assertThat(page.get("items").size()).isEqualTo(1);

        JsonNode accents = filtered(new String[] {"q", "arboles"});
        assertThat(accents.get("total_elements").asInt()).isEqualTo(1);

        JsonNode both = filtered(new String[] {"q", "heap dijkstra"});
        assertThat(both.at("/items/0/post/id").asLong()).isEqualTo(dijkstra);
        assertThat(both.get("total_elements").asInt()).isEqualTo(1);

        assertThat(filtered(new String[] {"type", "MATERIAL"}).get("total_elements").asInt()).isZero();
        // En Relevantes, si hay publicaciones de materias propias, las de otras materias quedan afuera.
        assertThat(filtered(new String[] {"type", "QUESTION"}).get("total_elements").asInt()).isEqualTo(3);

        long chair = db.queryForObject(
                "INSERT INTO professorships (subject_code, name) VALUES ('FEED', 'Cátedra Buchwald') RETURNING id", Long.class);
        db.update("UPDATE posts SET professorship_id = ? WHERE id = ?", chair, dijkstra);
        JsonNode byChair = filtered(new String[] {"q", "buchwald"});
        assertThat(byChair.get("total_elements").asInt()).isEqualTo(1);
        assertThat(byChair.at("/items/0/post/id").asLong()).isEqualTo(dijkstra);

        assertThat(filtered(new String[] {"q", "feed-author"}).get("total_elements").asInt()).isEqualTo(3);

        JsonNode subject = filtered(new String[] {"subject_code", "FEED-OTRA"});
        assertThat(subject.get("total_elements").asInt()).isEqualTo(1);
        assertThat(subject.at("/items/0/post/id").asLong()).isEqualTo(otra);
    }

    private JsonNode filtered(String[] params) throws Exception {
        var request = get("/forums/feed").with(login("feed-viewer"));
        for (int i = 0; i < params.length; i += 2) request = request.param(params[i], params[i + 1]);
        return json.readTree(mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode feed(String googleId) throws Exception {
        return feed(googleId, "RELEVANT");
    }

    private JsonNode feed(String googleId, String sort) throws Exception {
        String body = mvc.perform(get("/forums/feed").param("size", "30").param("sort", sort).with(login(googleId)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private long create(String who, String subject, String title, String... tags) throws Exception {
        StringBuilder tagJson = new StringBuilder("[");
        for (int i = 0; i < tags.length; i++) {
            tagJson.append(i > 0 ? "," : "").append('"').append(tags[i]).append('"');
        }
        tagJson.append(']');
        String body = mvc.perform(post("/forums/posts").with(login("feed-" + who)).with(csrf()).contentType(APPLICATION_JSON)
                .content("{\"subject_code\":\"" + subject + "\",\"title\":\"" + title + "\",\"body\":\"Cuerpo\",\"tags\":" + tagJson + "}"))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("id").asLong();
    }

    private RequestPostProcessor login(String googleId) {
        return oidcLogin().idToken(token -> token.subject(googleId));
    }

    /** Igual que User.register: todo usuario real tiene su fila en personal_data (el mapeo JPA la exige). */
    private long user(String googleId) {
        long id = db.queryForObject("INSERT INTO users (google_id, onboarding_completed) VALUES (?, true) RETURNING id", Long.class, googleId);
        db.update("INSERT INTO personal_data (user_id, institutional_email, first_name, last_name) VALUES (?, ?, 'Test', ?)",
                id, googleId + "@fi.uba.ar", googleId);
        return id;
    }

    /** La base de test trae los seeds de V8/V9: las aserciones de ranking miran solo las materias de este test. */
    private static java.util.List<JsonNode> ownItems(JsonNode feed) {
        java.util.List<JsonNode> items = new java.util.ArrayList<>();
        feed.get("items").forEach(item -> {
            String code = item.at("/post/subject/code").asText();
            if (code.equals("FEED") || code.equals("FEED-OTRA")) items.add(item);
        });
        return items;
    }
}
