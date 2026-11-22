package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.forum.api.ForumController.AuthorDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.PageResponse;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.ProfessorshipDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.SubjectDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumController.TopicDto;
import ar.edu.uba.fiuba.connect.forum.api.ForumPostMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Búsqueda de conocimiento académico en los foros: consultas, respuestas (comentarios de consultas) y materiales.
 * Se puede acotar por materia, cátedra, tema y tipo de contenido. Los resultados se ordenan por relevancia: primero el contenido
 * de las materias que el estudiante está cursando, luego las coincidencias en el título y por último la valoración.
 */
@Service
public class ForumSearchService {
    static final int MAX_TERMS = 8;
    static final int MAX_SIZE = 50;

    private static final String ORDER_BY = "is_followed DESC, in_my_courses DESC, score DESC, i.likes_count - i.dislikes_count DESC, i.created_at DESC, i.id DESC";

    public enum Kind { QUESTION, ANSWER, MATERIAL }

    public enum Sort { RELEVANCE, NEWEST, RATING }

    public record Criteria(String query, String subjectCode, Long professorshipId, Long topicId, Kind kind, int page, int size, Sort sort) {}

    public record SearchResultDto(String kind, Long id, Long post_id, String title, String excerpt, AuthorDto author,
                                  OffsetDateTime created_at, SubjectDto subject, ProfessorshipDto professorship, TopicDto topic,
                                  String material_kind, int comments_count, int likes_count, int dislikes_count,
                                  boolean in_my_courses, boolean is_followed, boolean outdated) {}

    /** Minúsculas y sin tildes en SQL; debe coincidir con {@link #normalize(String)}. */
    private static final String ACCENTS = "áéíóúüàèìòùâêîôûäëïöñ";
    private static final String PLAIN   = "aeiouuaeiouaeiouaeion";

    private static String normalizeSql(String column) {
        return "translate(lower(" + column + "), '" + ACCENTS + "', '" + PLAIN + "')";
    }

    private static final String ITEMS = "WITH items AS ("
            + "SELECT COALESCE(p.type, 'QUESTION') AS kind, p.id, p.id AS post_id, p.title, p.title AS searchable_title, p.body, p.author_id, p.created_at, p.subject_code, p.professorship_id, p.topic_id, p.material_kind, p.outdated, "
            + "(SELECT COUNT(*) FROM posts c WHERE c.root_id = p.id) AS comments_count, "
            + "(SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') AS likes_count, "
            + "(SELECT COUNT(*) FROM content_ratings cr WHERE (cr.content_type = 'POST_QUESTION' OR cr.content_type = 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS dislikes_count "
            + "FROM posts p WHERE p.parent_id IS NULL "
            + "UNION ALL "
            + "SELECT 'ANSWER', c.id, p.id, p.title, '', c.body, c.author_id, c.created_at, p.subject_code, p.professorship_id, p.topic_id, NULL, false, 0, "
            + "(SELECT COUNT(*) FROM content_ratings cr WHERE cr.content_type = 'COMMENT' AND cr.content_id = c.id AND cr.vote_type = 'LIKE'), "
            + "(SELECT COUNT(*) FROM content_ratings cr WHERE cr.content_type = 'COMMENT' AND cr.content_id = c.id AND cr.vote_type = 'DISLIKE') "
            + "FROM posts c JOIN posts p ON p.id = c.root_id WHERE COALESCE(p.type, 'QUESTION') = 'QUESTION'"
            + "), my_subjects AS ("
            + """
            SELECT DISTINCT fsc.forum_subject_code AS code
            FROM (
                SELECT user_id, subject_code
                FROM academic_subject_courses
                WHERE state IN ('IN_PROGRESS', 'COMPLETED')
                UNION
                SELECT r.user_id, r.subject_code
                FROM academic_subject_retakes r
                LEFT JOIN academic_approved_subjects a
                    USING (user_id, career_code, plan_code, subject_code)
                LEFT JOIN academic_subject_courses c
                    USING (user_id, career_code, plan_code, subject_code)
                WHERE a.user_id IS NULL AND c.user_id IS NULL
            ) ac
            JOIN forum_subject_codes fsc ON fsc.code = ac.subject_code
            WHERE ac.user_id = ?
            """
            + "), my_followed_subjects AS ("
            + "SELECT subject_code FROM followed_subjects WHERE user_id = ?"
            + "), my_followed_professorships AS ("
            + "SELECT professorship_id FROM followed_professorships WHERE user_id = ?"
            + ") ";

    private final JdbcTemplate jdbcTemplate;

    public ForumSearchService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public PageResponse<SearchResultDto> search(Criteria criteria, Long userId) {
        validateContext(criteria);
        String orderBy = switch (criteria.sort()) {
            case RELEVANCE -> ORDER_BY;
            case NEWEST -> "i.created_at DESC, i.id DESC, i.kind ASC";
            case RATING -> "i.likes_count - i.dislikes_count DESC, i.created_at DESC, i.id DESC, i.kind ASC";
        };
        int size = criteria.size() <= 0 || criteria.size() > MAX_SIZE ? 20 : criteria.size();
        int page = Math.max(criteria.page(), 0);
        List<String> terms = terms(criteria.query());

        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> whereParams = new ArrayList<>();
        if (criteria.subjectCode() != null) {
            where.append(" AND i.subject_code = ?");
            whereParams.add(criteria.subjectCode());
        }
        if (criteria.professorshipId() != null) {
            // Solo el Foro General incluye materiales generales sin cátedra asignada.
            where.append(" AND (i.professorship_id = ? OR (i.professorship_id IS NULL AND i.kind = 'MATERIAL'"
                    + " AND EXISTS (SELECT 1 FROM professorships fg WHERE fg.id = ? AND LOWER(fg.name) LIKE 'foro general%')))");
            whereParams.add(criteria.professorshipId());
            whereParams.add(criteria.professorshipId());
        }
        if (criteria.topicId() != null) {
            where.append(" AND i.topic_id = ?");
            whereParams.add(criteria.topicId());
        }
        if (criteria.kind() != null) {
            where.append(" AND i.kind = ?");
            whereParams.add(criteria.kind().name());
        }
        StringBuilder score = new StringBuilder("0");
        List<Object> scoreParams = new ArrayList<>();
        for (String term : terms) {
            String pattern = "%" + escapeLike(term) + "%";
            where.append(" AND (").append(normalizeSql("i.searchable_title")).append(" LIKE ? OR ")
                 .append(normalizeSql("i.body")).append(" LIKE ?)");
            whereParams.add(pattern);
            whereParams.add(pattern);
            score.append(" + CASE WHEN ").append(normalizeSql("i.searchable_title")).append(" LIKE ? THEN 2 ELSE 0 END")
                 .append(" + CASE WHEN ").append(normalizeSql("i.body")).append(" LIKE ? THEN 1 ELSE 0 END");
            scoreParams.add(pattern);
            scoreParams.add(pattern);
        }

        List<Object> countParams = new ArrayList<>();
        countParams.add(userId);
        countParams.add(userId);
        countParams.add(userId);
        countParams.addAll(whereParams);
        int total = jdbcTemplate.queryForObject(ITEMS + "SELECT COUNT(*) FROM items i" + where, Integer.class, countParams.toArray());

        String sql = ITEMS + "SELECT i.kind, i.id, i.post_id, i.title, SUBSTRING(i.body FROM 1 FOR 200) AS excerpt, i.created_at, "
                + "i.subject_code, fs.name AS subject_name, i.professorship_id, pr.name AS professorship_name, i.topic_id, t.name AS topic_name, "
                + "i.material_kind, i.outdated, i.comments_count, i.likes_count, i.dislikes_count, u.id AS author_id, pd.first_name, pd.last_name, pd.avatar_url, "
                + "(i.subject_code IN (SELECT code FROM my_subjects)) AS in_my_courses, "
                + "(i.subject_code IN (SELECT subject_code FROM my_followed_subjects) OR (i.professorship_id IS NOT NULL AND i.professorship_id IN (SELECT professorship_id FROM my_followed_professorships))) AS is_followed, "
                + "(" + score + ") AS score "
                + "FROM items i JOIN forum_subjects fs ON fs.code = i.subject_code "
                + "LEFT JOIN professorships pr ON pr.id = i.professorship_id "
                + "LEFT JOIN topics t ON t.id = i.topic_id "
                + "JOIN users u ON u.id = i.author_id LEFT JOIN personal_data pd ON pd.user_id = u.id"
                + where + " ORDER BY " + orderBy + " LIMIT ? OFFSET ?";
        List<Object> params = new ArrayList<>();
        params.add(userId);
        params.add(userId);
        params.add(userId);
        params.addAll(scoreParams);
        params.addAll(whereParams);
        params.add(size);
        params.add(page * size);
        List<SearchResultDto> items = jdbcTemplate.query(sql, ForumSearchService::result, params.toArray());
        return new PageResponse<>(items, page, size, total, (int) Math.ceil((double) total / size));
    }

    private void validateContext(Criteria c) {
        if (c.subjectCode() != null && count("SELECT COUNT(*) FROM forum_subjects WHERE code = ?", c.subjectCode()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada");
        }
        if (c.professorshipId() != null && count("SELECT COUNT(*) FROM professorships WHERE id = ? AND (?::varchar IS NULL OR subject_code = ?)",
                c.professorshipId(), c.subjectCode(), c.subjectCode()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cátedra no encontrada");
        }
        if (c.topicId() != null && count("SELECT COUNT(*) FROM topics WHERE id = ? AND (?::varchar IS NULL OR subject_code = ?)",
                c.topicId(), c.subjectCode(), c.subjectCode()) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tema no encontrado");
        }
    }

    private int count(String sql, Object... args) {
        return jdbcTemplate.queryForObject(sql, Integer.class, args);
    }

    static List<String> terms(String query) {
        if (query == null || query.isBlank()) return List.of();
        return Arrays.stream(normalize(query).split("\\s+"))
                .filter(t -> !t.isBlank())
                .distinct()
                .limit(MAX_TERMS)
                .toList();
    }

    static String normalize(String text) {
        String lower = text.toLowerCase(Locale.ROOT).replace('ñ', 'n');
        return Normalizer.normalize(lower, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private static String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static SearchResultDto result(ResultSet rs, int rowNum) throws SQLException {
        SubjectDto subject = new SubjectDto(rs.getString("subject_code"), rs.getString("subject_name"));
        Long professorshipId = rs.getObject("professorship_id") != null ? rs.getLong("professorship_id") : null;
        return new SearchResultDto(
                rs.getString("kind"),
                rs.getLong("id"),
                rs.getLong("post_id"),
                rs.getString("title"),
                rs.getString("excerpt"),
                new AuthorDto(rs.getLong("author_id"), ForumPostMapper.authorName(rs.getString("first_name"), rs.getString("last_name")), rs.getString("avatar_url")),
                rs.getTimestamp("created_at").toInstant().atOffset(ZoneOffset.UTC),
                subject,
                professorshipId != null ? new ProfessorshipDto(professorshipId, rs.getString("professorship_name"), subject, List.of(), 0) : null,
                new TopicDto(rs.getLong("topic_id"), rs.getString("topic_name")),
                rs.getString("material_kind"),
                rs.getInt("comments_count"),
                rs.getInt("likes_count"),
                rs.getInt("dislikes_count"),
                rs.getBoolean("in_my_courses"),
                rs.getBoolean("is_followed"),
                rs.getBoolean("outdated"));
    }
}
