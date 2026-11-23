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
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ForumReportIntegrationTest {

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

    long reporterId;
    long postId;
    long commentId;

    @BeforeEach
    void seed() {
        long authorId = db.queryForObject(
            "INSERT INTO users (google_id, onboarding_completed) VALUES ('report-author', true) RETURNING id",
            Long.class);
        reporterId = db.queryForObject(
            "INSERT INTO users (google_id, onboarding_completed) VALUES ('report-student', true) RETURNING id",
            Long.class);
        db.update("INSERT INTO forum_subjects (code, name) VALUES ('RPT', 'Reportes')");
        long topicId = db.queryForObject(
            "INSERT INTO topics (subject_code, name) VALUES ('RPT', 'General') RETURNING id",
            Long.class);
        postId = db.queryForObject("""
            INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, material_kind)
            VALUES (?, 'MATERIAL', 'RPT', ?, 'Apunte', 'Contenido', 'APUNTE') RETURNING id
            """, Long.class, authorId, topicId);
        commentId = db.queryForObject("""
            INSERT INTO posts (author_id, type, subject_code, topic_id, title, body, parent_id, root_id, depth)
            VALUES (?, 'COMMENT', 'RPT', ?, NULL, 'Comentario', ?, ?, 1) RETURNING id
            """, Long.class, authorId, topicId, postId, postId);
    }

    @Test
    void savesReportAndKeepsPublicationAvailable() throws Exception {
        report("/forums/posts/" + postId + "/reports", "report-student",
            """
            {"reason":"SPAM","description":"  Texto repetido  "}
            """)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNumber());

        assertEquals("Texto repetido", db.queryForObject("""
            SELECT description FROM forum_reports
            WHERE post_id = ? AND reporter_id = ? AND reason = 'SPAM'
            """, String.class, postId, reporterId));
        assertEquals("Contenido", db.queryForObject(
            "SELECT body FROM posts WHERE id = ?", String.class, postId));
    }

    @Test
    void acceptsOtherWithoutDescriptionForAComment() throws Exception {
        report("/forums/comments/" + commentId + "/reports", "report-student",
            """
            {"reason":"OTHER"}
            """)
            .andExpect(status().isCreated());

        assertEquals(1, db.queryForObject("""
            SELECT COUNT(*) FROM forum_reports
            WHERE comment_id = ? AND reporter_id = ? AND post_id IS NULL AND description IS NULL
            """, Integer.class, commentId, reporterId));
    }

    @Test
    void rejectsDuplicateButAllowsAnotherReason() throws Exception {
        String path = "/forums/posts/" + postId + "/reports";
        report(path, "report-student", "{\"reason\":\"SPAM\"}")
            .andExpect(status().isCreated());
        report(path, "report-student", "{\"reason\":\"OFF_TOPIC\"}")
            .andExpect(status().isCreated());
        report(path, "report-student", "{\"reason\":\"SPAM\"}")
            .andExpect(status().isConflict());

        assertEquals(2, db.queryForObject(
            "SELECT COUNT(*) FROM forum_reports WHERE post_id = ? AND reporter_id = ?",
            Integer.class, postId, reporterId));
    }

    @Test
    void rejectsOwnContentAndMissingTarget() throws Exception {
        report("/forums/posts/" + postId + "/reports", "report-author",
            "{\"reason\":\"SPAM\"}").andExpect(status().isForbidden());
        report("/forums/comments/" + Long.MAX_VALUE + "/reports", "report-student",
            "{\"reason\":\"SPAM\"}").andExpect(status().isNotFound());
    }

    @Test
    void validatesReasonAndDescriptionLength() throws Exception {
        String path = "/forums/posts/" + postId + "/reports";
        report(path, "report-student", "{\"reason\":\"INVALID\"}")
            .andExpect(status().isBadRequest());
        report(path, "report-student",
            "{\"reason\":\"SPAM\",\"description\":\"%s\"}".formatted("x".repeat(301)))
            .andExpect(status().isBadRequest());
        report(path, "report-student",
            "{\"reason\":\"SPAM\",\"description\":\"%s\"}".formatted("x".repeat(300)))
            .andExpect(status().isCreated());
    }

    @Test
    void requiresSession() throws Exception {
        mvc.perform(post("/forums/posts/{postId}/reports", postId)
                .with(csrf()).contentType(APPLICATION_JSON).content("{\"reason\":\"SPAM\"}"))
            .andExpect(status().isUnauthorized());
    }

    private ResultActions report(String path, String googleId, String body) throws Exception {
        return mvc.perform(post(path)
            .with(oidcLogin().idToken(token -> token.subject(googleId)))
            .with(csrf())
            .contentType(APPLICATION_JSON)
            .content(body));
    }
}
