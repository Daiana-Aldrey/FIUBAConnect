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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ForumNestedCommentsIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    long authorId;
    long otherId;
    long rootId;
    long topicId;

    @BeforeEach
    void seed() {
        authorId = db.queryForObject(
            "INSERT INTO users (google_id, onboarding_completed) VALUES ('nested-author', true) RETURNING id", Long.class);
        otherId = db.queryForObject(
            "INSERT INTO users (google_id, onboarding_completed) VALUES ('nested-other', true) RETURNING id", Long.class);
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('NST', 'Anidados') ON CONFLICT (code) DO NOTHING");
        topicId = db.queryForObject(
            "INSERT INTO topics (subject_code, name) VALUES ('NST', 'General') RETURNING id", Long.class);
        rootId = db.queryForObject("""
            INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, material_kind)
            VALUES (?, 'MATERIAL', 'NST', ?, 'Apunte', 'Contenido', 'APUNTE') RETURNING id
            """, Long.class, authorId, topicId);
    }

    @Test
    void repliesCanBeNestedWithoutDepthLimit() throws Exception {
        Long first = comment(rootId, "nested-author", "respuesta directa");
        assertEquals(1, column("depth", first));
        assertEquals(rootId, column("root_id", first));

        Long second = comment(first, "nested-other", "respuesta anidada");
        assertEquals(2, column("depth", second));
        assertEquals(first, column("parent_id", second));
        assertEquals(rootId, column("root_id", second));

        Long third = comment(second, "nested-author", "tercer nivel");
        assertEquals(3, column("depth", third));
        assertEquals(rootId, column("root_id", third));
    }

    @Test
    void onlyRootAuthorCanAcceptOneDirectReply() throws Exception {
        Long accepted = comment(rootId, "nested-other", "respuesta aceptada");
        Long another = comment(rootId, "nested-author", "otra respuesta");

        accept("nested-other", accepted).andExpect(status().isForbidden());
        accept("nested-author", accepted).andExpect(status().isNoContent());

        assertTrue(columnBool("accepted", accepted));
        assertFalse(columnBool("accepted", another));

        accept("nested-author", another).andExpect(status().isNoContent());
        assertFalse(columnBool("accepted", accepted));
        assertTrue(columnBool("accepted", another));
    }

    @Test
    void onlyDirectRepliesCanBeAccepted() throws Exception {
        Long direct = comment(rootId, "nested-other", "directa");
        Long nested = comment(direct, "nested-other", "anidada");
        accept("nested-author", nested).andExpect(status().isBadRequest());
        assertFalse(columnBool("accepted", nested));
    }

    @Test
    void commentsArePaginatedAndAcceptedComesFirst() throws Exception {
        for (int i = 0; i < 12; i++) {
            comment(rootId, "nested-other", "respuesta " + i);
        }
        Long accepted = db.queryForObject("SELECT id FROM posts WHERE parent_id = ? ORDER BY id OFFSET 10 LIMIT 1",
                Long.class, rootId);
        accept("nested-author", accepted).andExpect(status().isNoContent());

        String body = mvc.perform(get("/forums/posts/" + rootId + "/comments?page=0&size=10")
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(12))
                .andExpect(jsonPath("$.items.length()").value(10))
                .andExpect(jsonPath("$.items[0].id").value(accepted))
                .andReturn().getResponse().getContentAsString();
        assertTrue(body.contains("\"accepted\":true"));
    }

    @Test
    void highlyLikedNestedReplyAppearsAsPreview() throws Exception {
        Long a = comment(rootId, "nested-author", "¿cómo se resuelve el ejercicio?");
        Long b = comment(a, "nested-other", "primero planteá la ecuación");
        Long c = comment(b, "nested-other", "desarrollo completo con los pasos");
        List<Long> voters = db.queryForList(
                "SELECT id FROM users WHERE google_id LIKE 'seed-voter-%' ORDER BY id LIMIT 5", Long.class);
        for (Long voter : voters) {
            db.update("INSERT INTO content_ratings (content_type, content_id, user_id, vote_type) "
                    + "VALUES ('COMMENT', ?, ?, 'LIKE')", c, voter);
        }

        mvc.perform(get("/forums/posts/" + rootId + "/comments")
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(a))
                .andExpect(jsonPath("$.items[0].preview_replies[0].id").value(c))
                .andExpect(jsonPath("$.items[0].preview_replies[0].body").value("desarrollo completo con los pasos"));
    }

    @Test
    void commentsReportAllDescendantsNotOnlyDirectChildren() throws Exception {
        Long a = comment(rootId, "nested-author", "a");
        Long a1 = comment(a, "nested-other", "a.1");
        comment(a, "nested-other", "a.2");
        comment(a1, "nested-author", "a.1.x");

        mvc.perform(get("/forums/posts/" + rootId + "/comments")
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(a))
                .andExpect(jsonPath("$.items[0].replies_count").value(2))
                .andExpect(jsonPath("$.items[0].descendants_count").value(3));
    }

    @Test
    void expandingAConversationReturnsDepthFirstCreationOrder() throws Exception {
        Long a = comment(rootId, "nested-author", "a");
        Long a1 = comment(a, "nested-other", "a.1");
        Long a2 = comment(a, "nested-other", "a.2");
        Long a1x = comment(a1, "nested-author", "a.1.x");
        Long b = comment(rootId, "nested-author", "b");

        String response = mvc.perform(get("/forums/posts/" + a + "/replies")
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(3))
                .andReturn().getResponse().getContentAsString();
        assertTrue(response.indexOf("a.1\"") < response.indexOf("a.1.x\""));
        assertTrue(response.indexOf("a.1.x\"") < response.indexOf("a.2\""));
        assertTrue(response.contains("\"depth\":3"));
        assertFalse(response.contains("\"body\":\"b\""));
    }

    @Test
    void descendantCountersFollowInsertAndDelete() throws Exception {
        Long a = comment(rootId, "nested-author", "a");
        Long a1 = comment(a, "nested-author", "a.1");
        comment(a1, "nested-author", "a.1.x");

        assertEquals(3, column("descendants_count", rootId));
        assertEquals(2, column("descendants_count", a));
        assertEquals(1, column("descendants_count", a1));

        mvc.perform(delete("/forums/posts/" + rootId + "/comments/" + a1)
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))).with(csrf()))
                .andExpect(status().isNoContent());

        assertEquals(1, column("descendants_count", rootId));
        assertEquals(0, column("descendants_count", a));
    }

    @Test
    void deletingACommentRemovesItsSubtreeAndVotes() throws Exception {
        Long a = comment(rootId, "nested-author", "a");
        Long a1 = comment(a, "nested-author", "a.1");
        db.update("INSERT INTO content_ratings (content_type, content_id, user_id, vote_type) VALUES ('COMMENT', ?, ?, 'LIKE')",
                a1, otherId);

        mvc.perform(delete("/forums/posts/" + rootId + "/comments/" + a)
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))).with(csrf()))
                .andExpect(status().isNoContent());

        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM posts WHERE id IN (?, ?)", Integer.class, a, a1));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM content_ratings WHERE content_type = 'COMMENT' AND content_id = ?",
                Integer.class, a1));
    }

    @Test
    void commentDetailIncludesRootAndParentContext() throws Exception {
        Long a = comment(rootId, "nested-author", "a");
        Long a1 = comment(a, "nested-other", "a.1");

        mvc.perform(get("/forums/posts/" + a1)
                .with(oidcLogin().idToken(t -> t.subject("nested-author"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("COMMENT"))
                .andExpect(jsonPath("$.body").value("a.1"))
                .andExpect(jsonPath("$.root_id").value(rootId))
                .andExpect(jsonPath("$.context_post.id").value(rootId))
                .andExpect(jsonPath("$.context_post.title").value("Apunte"))
                .andExpect(jsonPath("$.context_parent.id").value(a));
    }

    @Test
    void repliesAreCreatedThroughCommentEndpoint() throws Exception {
        Long a = comment(rootId, "nested-author", "a");
        Long a1 = comment(a, "nested-other", "a.1");
        assertEquals(rootId, column("root_id", a1));
        assertEquals(a, column("parent_id", a1));
    }

    private Long comment(long parent, String googleId, String body) throws Exception {
        String json = mvc.perform(post("/forums/posts/" + parent + "/comments")
                .with(oidcLogin().idToken(t -> t.subject(googleId))).with(csrf())
                .contentType("application/json").content("{\"body\":\"" + body + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Matcher matcher = Pattern.compile("\"id\":(\\d+)").matcher(json);
        assertTrue(matcher.find(), "La respuesta debe incluir el id del comentario creado");
        return Long.parseLong(matcher.group(1));
    }

    private ResultActions accept(String googleId, long commentId) throws Exception {
        return mvc.perform(post("/forums/posts/" + rootId + "/comments/" + commentId + "/accept")
                .with(oidcLogin().idToken(t -> t.subject(googleId))).with(csrf()));
    }

    private long column(String name, long id) {
        return db.queryForObject("SELECT " + name + " FROM posts WHERE id = ?", Long.class, id);
    }

    private boolean columnBool(String name, long id) {
        return db.queryForObject("SELECT " + name + " FROM posts WHERE id = ?", Boolean.class, id);
    }
}
