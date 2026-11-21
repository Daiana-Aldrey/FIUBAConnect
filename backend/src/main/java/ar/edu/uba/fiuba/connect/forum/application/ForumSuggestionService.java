package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.forum.api.ForumPostMapper;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.AuthorDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostRef;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PostSummaryDto;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Sugerencias para el detalle de una consulta: consultas similares y materiales de la misma materia
 * que compartan al menos un #tag temático y no estén valorados negativamente. Si no hay coincidencia, no sugiere nada.
 */
@Service
public class ForumSuggestionService {
    static final int LIMIT = 3;

    private static final String ACCENTS = "áéíóúüàèìòùâêîôûäëïöñ";
    private static final String PLAIN   = "aeiouuaeiouaeiouaeion";

    private static String normalizeTopicSql(String column) {
        return "trim(both '-' from regexp_replace(translate(lower(" + column + "), '" + ACCENTS + "', '" + PLAIN + "'), '[^a-z0-9]+', '-', 'g'))";
    }

    /**
     * Candidatas de la misma materia que comparten al menos un #tag (de post_tags o del tema heredado distinto de "General"),
     * excluyendo tags genéricos de tipo ('consulta', 'material', 'general').
     * Parámetros: post_id, post_id, subject_code, post_id, subject_code, post_id, user_id, effective_type, subject_code, post_id.
     */
    private static final String MATCHED_CTES = "WITH source_tags AS ("
            + "SELECT tg.slug FROM post_tags pt JOIN tags tg ON tg.id = pt.tag_id "
            + "WHERE pt.post_id = ? AND tg.slug NOT IN ('consulta', 'material', 'general') "
            + "UNION "
            + "SELECT " + normalizeTopicSql("t.name") + " AS slug FROM posts src "
            + "JOIN topics t ON t.id = src.topic_id AND t.subject_code = src.subject_code "
            + "WHERE src.id = ? AND LOWER(TRIM(t.name)) <> 'general'"
            + "), candidate_tags AS ("
            + "SELECT pt.post_id, tg.slug FROM post_tags pt JOIN tags tg ON tg.id = pt.tag_id "
            + "JOIN posts p2 ON p2.id = pt.post_id "
            + "WHERE p2.subject_code = ? AND p2.id <> ? AND p2.parent_id IS NULL AND tg.slug NOT IN ('consulta', 'material', 'general') "
            + "UNION "
            + "SELECT p2.id AS post_id, " + normalizeTopicSql("t2.name") + " AS slug FROM posts p2 "
            + "JOIN topics t2 ON t2.id = p2.topic_id AND t2.subject_code = p2.subject_code "
            + "WHERE p2.subject_code = ? AND p2.id <> ? AND p2.parent_id IS NULL AND LOWER(TRIM(t2.name)) <> 'general'"
            + "), matched_posts AS ("
            + "SELECT ct.post_id, COUNT(DISTINCT ct.slug) AS shared_tags "
            + "FROM candidate_tags ct JOIN source_tags st ON st.slug = ct.slug "
            + "WHERE ct.slug <> '' "
            + "GROUP BY ct.post_id"
            + ") ";

    private static final String EFFECTIVE_TYPE = "CASE WHEN p.type = 'MATERIAL' OR (p.type IS NULL AND EXISTS ("
            + "SELECT 1 FROM post_tags mpt JOIN tags mtg ON mtg.id = mpt.tag_id WHERE mpt.post_id = p.id AND mtg.slug = 'material'"
            + ")) THEN 'MATERIAL' ELSE 'QUESTION' END";

    private static final String CANDIDATE_POSTS = MATCHED_CTES
            + "SELECT " + ForumPostQueries.SUMMARY_COLUMNS + ", mp.shared_tags "
            + ForumPostQueries.FROM_POSTS
            + "JOIN matched_posts mp ON mp.post_id = p.id "
            + "WHERE (" + EFFECTIVE_TYPE + ") = ? AND p.subject_code = ? AND p.id <> ? AND p.parent_id IS NULL";

    private static final String QUESTIONS_SQL = "SELECT * FROM (" + CANDIDATE_POSTS + ") s "
            + "WHERE s.likes_count >= s.dislikes_count "
            + "ORDER BY s.shared_tags DESC, CASE WHEN s.professorship_id = ? THEN 0 ELSE 1 END, "
            + "(s.comments_count > 0) DESC, s.likes_count - s.dislikes_count DESC, s.created_at DESC LIMIT " + LIMIT;

    private static final String MATERIALS_SQL = "SELECT * FROM (" + CANDIDATE_POSTS + ") s "
            + "WHERE s.likes_count >= s.dislikes_count "
            + "ORDER BY s.shared_tags DESC, CASE WHEN s.professorship_id = ? THEN 0 WHEN s.professorship_id IS NULL THEN 1 ELSE 2 END, "
            + "s.likes_count - s.dislikes_count DESC, s.created_at DESC LIMIT " + LIMIT;

    private final JdbcTemplate jdbcTemplate;

    public ForumSuggestionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Suggestions forPost(Long postId, Long userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT COALESCE(p.type, 'QUESTION') AS type, p.subject_code, p.professorship_id, p.parent_id "
                        + "FROM posts p WHERE p.id = ?", postId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        Map<String, Object> post = rows.get(0);
        if (post.get("parent_id") != null || "MATERIAL".equals(post.get("type"))) {
            return new Suggestions(List.of(), List.of(), List.of());
        }
        String subjectCode = (String) post.get("subject_code");
        Long professorshipId = post.get("professorship_id") != null ? ((Number) post.get("professorship_id")).longValue() : null;

        List<PostSummaryDto> questions = jdbcTemplate.query(QUESTIONS_SQL, ForumPostMapper::summary,
                postId, postId, subjectCode, postId, subjectCode, postId,
                userId, "QUESTION", subjectCode, postId, professorshipId);
        List<PostSummaryDto> materials = jdbcTemplate.query(MATERIALS_SQL, ForumPostMapper::summary,
                postId, postId, subjectCode, postId, subjectCode, postId,
                userId, "MATERIAL", subjectCode, postId, professorshipId);
        return new Suggestions(questions, List.of(), materials);
    }

    public record Suggestions(List<PostSummaryDto> questions, List<SuggestedAnswerDto> answers, List<PostSummaryDto> materials) {}
    public record SuggestedAnswerDto(Long id, String excerpt, AuthorDto author, int likes_count, OffsetDateTime created_at, PostRef post) {}
}
