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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ForumCommentEditIntegrationTest {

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

    long postId;
    long commentId;

    @BeforeEach
    void seed() {
        long authorId = db.queryForObject(
            "INSERT INTO users (google_id, onboarding_completed) VALUES ('edit-author', true) RETURNING id", Long.class);
        db.update("INSERT INTO users (google_id, onboarding_completed) VALUES ('edit-other', true)");
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('EDT', 'Edición')");
        long topicId = db.queryForObject(
            "INSERT INTO topics (subject_code, name) VALUES ('EDT', 'General') RETURNING id", Long.class);
        postId = db.queryForObject("""
            INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, material_kind)
            VALUES (?, 'MATERIAL', 'EDT', ?, 'Apunte', 'Contenido', 'APUNTE') RETURNING id
            """, Long.class, authorId, topicId);
        commentId = db.queryForObject("""
            INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, parent_id, root_id, depth)
            VALUES (?, 'COMMENT', 'EDT', ?, NULL, 'Original', ?, ?, 1) RETURNING id
            """, Long.class, authorId, topicId, postId, postId);
    }

    @Test
    void authorEditsOwnComment() throws Exception {
        edit("edit-author", "{\"body\":\"  Corregido  \"}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.body").value("Corregido"));
        assertEquals("Corregido", body());
    }

    @Test
    void onlyTheAuthorCanEditAndBodyIsValidated() throws Exception {
        edit("edit-other", "{\"body\":\"Ajeno\"}").andExpect(status().isForbidden());
        edit("edit-author", "{\"body\":\"   \"}").andExpect(status().isBadRequest());
        edit("edit-author", "{\"body\":\"" + "a".repeat(4001) + "\"}").andExpect(status().isBadRequest());
        assertEquals("Original", body());
    }

    @Test
    void onlyTheAuthorCanDelete() throws Exception {
        remove("edit-other").andExpect(status().isForbidden());
        assertEquals("Original", body());
        remove("edit-author").andExpect(status().isNoContent());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM posts WHERE id = ?", Integer.class, commentId));
    }

    private ResultActions remove(String googleId) throws Exception {
        return mvc.perform(delete("/forums/posts/" + postId + "/comments/" + commentId)
            .with(oidcLogin().idToken(t -> t.subject(googleId))).with(csrf()));
    }

    private ResultActions edit(String googleId, String json) throws Exception {
        return mvc.perform(put("/forums/posts/" + postId + "/comments/" + commentId)
            .with(oidcLogin().idToken(t -> t.subject(googleId))).with(csrf())
            .contentType("application/json").content(json));
    }

    private String body() {
        return db.queryForObject("SELECT body FROM posts WHERE id = ?", String.class, commentId);
    }
}
