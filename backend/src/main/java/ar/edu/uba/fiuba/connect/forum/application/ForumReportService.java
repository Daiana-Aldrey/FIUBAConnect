package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
public class ForumReportService {

    private static final Set<String> REASONS = Set.of(
        "OFFENSIVE_CONTENT",
        "SPAM",
        "OFF_TOPIC",
        "MISLEADING_INFORMATION",
        "OTHER"
    );

    private final ForumAccessService access;
    private final JdbcTemplate db;

    public ForumReportService(ForumAccessService access, JdbcTemplate db) {
        this.access = access;
        this.db = db;
    }

    public long reportPost(String googleId, long postId,
                           String reason, String description) {
        return report(googleId, postId, null, reason, description);
    }

    public long reportComment(String googleId, long commentId,
                              String reason, String description) {
        return report(googleId, null, commentId, reason, description);
    }

    private long report(String googleId, Long postId, Long commentId,
                        String reason, String description) {
        User reporter = access.requireCompleted(googleId);

        if (reason == null || !REASONS.contains(reason)) {
            throw new ResponseStatusException(
                BAD_REQUEST, "Seleccioná un motivo válido");
        }

        if (description != null && description.length() > 300) {
            throw new ResponseStatusException(
                BAD_REQUEST, "La descripción no puede superar los 300 caracteres");
        }

        String normalizedDescription = description == null ? null : description.strip();
        if (normalizedDescription != null && normalizedDescription.isEmpty()) {
            normalizedDescription = null;
        }

        boolean isPost = postId != null;
        String authorSql = isPost
            ? "SELECT author_id FROM posts WHERE id = ? FOR KEY SHARE"
            : "SELECT author_id FROM posts WHERE id = ? AND type = 'COMMENT' FOR KEY SHARE";

        List<Long> authors = db.queryForList(
            authorSql, Long.class, isPost ? postId : commentId);

        if (authors.isEmpty()) {
            throw new ResponseStatusException(
                NOT_FOUND, isPost ? "Publicación no encontrada" : "Comentario no encontrado");
        }

        if (reporter.getId().equals(authors.get(0))) {
            throw new ResponseStatusException(
                FORBIDDEN, "No podés reportar tu propio contenido");
        }

        List<Long> ids = db.queryForList("""
            INSERT INTO forum_reports
                (reporter_id, post_id, comment_id, reason, description)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT DO NOTHING
            RETURNING id
            """,
            Long.class, reporter.getId(), postId, commentId,
            reason, normalizedDescription);

        if (ids.isEmpty()) {
            throw new ResponseStatusException(
                CONFLICT, "Ya reportaste este contenido por el mismo motivo");
        }

        return ids.get(0);
    }
}
