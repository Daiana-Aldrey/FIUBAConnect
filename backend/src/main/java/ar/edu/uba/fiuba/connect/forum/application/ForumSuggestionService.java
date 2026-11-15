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
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

/**
 * Sugerencias para el detalle de una consulta: consultas similares, respuestas destacadas y materiales.
 * Solo se sugiere contenido de la misma materia y tema (en el tema "General", de toda la materia)
 * que la comunidad no haya valorado negativamente. Se prioriza la misma cátedra.
 */
@Service
public class ForumSuggestionService {
    static final int LIMIT = 3;
    static final String GENERAL_TOPIC = "General";

    /**
     * Candidatas de la misma materia y tema (o de toda la materia si el tema es "General" o no hay tema).
     * Las publicaciones unificadas sin type se tratan como consultas.
     * Parámetros: user_id, type, subject_code, post_id, topic_id, whole_subject.
     */
    private static final String CANDIDATE_POSTS = "SELECT " + ForumPostQueries.SUMMARY_COLUMNS + " " + ForumPostQueries.FROM_POSTS
            + "WHERE COALESCE(p.type, 'QUESTION') = ? AND p.subject_code = ? AND p.id <> ? AND (p.topic_id = ? OR ?)";

    private static final String QUESTIONS_SQL = "SELECT * FROM (" + CANDIDATE_POSTS + ") s WHERE s.likes_count >= s.dislikes_count ORDER BY CASE WHEN s.professorship_id = ? THEN 0 ELSE 1 END, (s.comments_count > 0) DESC, s.likes_count - s.dislikes_count DESC, s.created_at DESC LIMIT " + LIMIT;

    private static final String MATERIALS_SQL = "SELECT * FROM (" + CANDIDATE_POSTS + ") s WHERE s.likes_count >= s.dislikes_count ORDER BY CASE WHEN s.professorship_id = ? THEN 0 WHEN s.professorship_id IS NULL THEN 1 ELSE 2 END, s.likes_count - s.dislikes_count DESC, s.created_at DESC LIMIT " + LIMIT;

    private static final String ANSWERS_SQL = "WITH rated AS (SELECT c.id, c.post_id, c.author_id, c.body, c.created_at, COUNT(*) FILTER (WHERE cr.vote_type = 'LIKE') AS likes_count, COUNT(*) FILTER (WHERE cr.vote_type = 'DISLIKE') AS dislikes_count FROM comments c JOIN posts p ON p.id = c.post_id LEFT JOIN content_ratings cr ON cr.content_type = 'COMMENT' AND cr.content_id = c.id WHERE COALESCE(p.type, 'QUESTION') = 'QUESTION' AND p.subject_code = ? AND p.id <> ? AND (p.topic_id = ? OR ?) GROUP BY c.id), best AS (SELECT DISTINCT ON (post_id) * FROM rated WHERE likes_count > dislikes_count ORDER BY post_id, likes_count DESC, created_at DESC) SELECT b.id, SUBSTRING(b.body FROM 1 FOR 200) AS excerpt, b.likes_count, b.created_at, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, p.id AS post_id, p.title AS post_title FROM best b JOIN posts p ON p.id = b.post_id JOIN users u ON u.id = b.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id ORDER BY CASE WHEN p.professorship_id = ? THEN 0 ELSE 1 END, b.likes_count DESC, b.created_at DESC LIMIT " + LIMIT;

    private final JdbcTemplate jdbcTemplate;

    public ForumSuggestionService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Suggestions forPost(Long postId, Long userId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT COALESCE(p.type, 'QUESTION') AS type, p.subject_code, p.topic_id, p.professorship_id, t.name AS topic_name "
                        + "FROM posts p LEFT JOIN topics t ON t.id = p.topic_id AND t.subject_code = p.subject_code WHERE p.id = ?", postId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Publicación no encontrada");
        }
        Map<String, Object> post = rows.get(0);
        if (!"QUESTION".equals(post.get("type"))) {
            return new Suggestions(List.of(), List.of(), List.of());
        }
        String subjectCode = (String) post.get("subject_code");
        Long topicId = post.get("topic_id") != null ? ((Number) post.get("topic_id")).longValue() : null;
        Long professorshipId = post.get("professorship_id") != null ? ((Number) post.get("professorship_id")).longValue() : null;
        boolean wholeSubject = topicId == null || GENERAL_TOPIC.equals(post.get("topic_name"));

        List<PostSummaryDto> questions = jdbcTemplate.query(QUESTIONS_SQL, ForumPostMapper::summary,
                userId, "QUESTION", subjectCode, postId, topicId, wholeSubject, professorshipId);
        List<SuggestedAnswerDto> answers = jdbcTemplate.query(ANSWERS_SQL, (rs, rowNum) -> new SuggestedAnswerDto(
                rs.getLong("id"),
                rs.getString("excerpt"),
                new AuthorDto(rs.getLong("author_id"), ForumPostMapper.authorName(rs.getString("first_name"), rs.getString("last_name")), rs.getString("avatar_url")),
                rs.getInt("likes_count"),
                rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC),
                new PostRef(rs.getLong("post_id"), rs.getString("post_title"))),
                subjectCode, postId, topicId, wholeSubject, professorshipId);
        List<PostSummaryDto> materials = jdbcTemplate.query(MATERIALS_SQL, ForumPostMapper::summary,
                userId, "MATERIAL", subjectCode, postId, topicId, wholeSubject, professorshipId);
        return new Suggestions(questions, answers, materials);
    }

    public record Suggestions(List<PostSummaryDto> questions, List<SuggestedAnswerDto> answers, List<PostSummaryDto> materials) {}
    public record SuggestedAnswerDto(Long id, String excerpt, AuthorDto author, int likes_count, OffsetDateTime created_at, PostRef post) {}
}
