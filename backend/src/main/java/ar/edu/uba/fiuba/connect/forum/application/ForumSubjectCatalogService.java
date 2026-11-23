package ar.edu.uba.fiuba.connect.forum.application;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Portada de foros: un foro general por materia. Separa las materias que el estudiante
 * está cursando del resto e informa la categoría de la materia en el plan, sus cátedras
 * (subforos) con sus docentes y la cantidad de publicaciones.
 */
@Service
public class ForumSubjectCatalogService {

    /** Categoría de la materia en el plan; OTRA para foros que no corresponden a ninguna materia del plan. */
    public enum Category { CBC, OBLIGATORIA, ELECTIVA, OTRA }

    public record ProfessorshipSummaryDto(Long id, String name, List<String> professors) {}
    public record SubjectForumDto(String code, String name, Category category,
                                  List<ProfessorshipSummaryDto> professorships, int posts_count, String academic_state) {}
    public record SubjectForumsResponse(List<SubjectForumDto> mine, List<SubjectForumDto> others) {}

    private static final String COLUMNS = """
            SELECT fs.code, fs.name,
                   (SELECT CASE
                               WHEN bool_or(a.is_cbc) THEN 'CBC'
                               WHEN bool_or(a.category = 'Materias Electivas') THEN 'ELECTIVA'
                               WHEN COUNT(a.id) > 0 THEN 'OBLIGATORIA'
                               ELSE 'OTRA'
                           END
                    FROM forum_subject_codes fsc JOIN academic_subjects a ON a.code = fsc.code
                    WHERE fsc.forum_subject_code = fs.code) AS category,
                   (SELECT COUNT(*) FROM posts p WHERE p.subject_code = fs.code AND p.parent_id IS NULL) AS posts_count
            """;

    private static final String LIST_SQL = COLUMNS + """
            , (
                SELECT ac.state
                FROM (
                    SELECT user_id, subject_code, state
                    FROM academic_subject_courses
                    WHERE state IN ('IN_PROGRESS', 'COMPLETED')
                    UNION
                    SELECT r.user_id, r.subject_code, 'RETAKEN' AS state
                    FROM academic_subject_retakes r
                    LEFT JOIN academic_approved_subjects a
                        USING (user_id, career_code, plan_code, subject_code)
                    LEFT JOIN academic_subject_courses c
                        USING (user_id, career_code, plan_code, subject_code)
                    WHERE a.user_id IS NULL AND c.user_id IS NULL
                ) ac
                JOIN forum_subject_codes fsc ON fsc.code = ac.subject_code
                WHERE ac.user_id = ? AND fsc.forum_subject_code = fs.code
                ORDER BY CASE ac.state
                    WHEN 'IN_PROGRESS' THEN 0
                    WHEN 'COMPLETED' THEN 1
                    ELSE 2
                END
                LIMIT 1
            ) AS academic_state
            FROM forum_subjects fs
            ORDER BY fs.name, fs.code
            """;

    private static final String GET_SQL = COLUMNS + ", NULL::varchar AS academic_state FROM forum_subjects fs WHERE fs.code = ?";

    private static final String PROFESSORSHIPS_SQL = """
            SELECT pr.subject_code, pr.id, pr.name, pp.professor_name
            FROM professorships pr LEFT JOIN professorship_professors pp ON pp.professorship_id = pr.id
            WHERE ?::varchar IS NULL OR pr.subject_code = ?
            ORDER BY pr.subject_code, pr.name, pp.professor_name
            """;

    private final JdbcTemplate jdbcTemplate;

    public ForumSubjectCatalogService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public SubjectForumsResponse forUser(Long userId) {
        Map<String, List<ProfessorshipSummaryDto>> professorships = professorships(null);
        List<SubjectForumDto> rows = jdbcTemplate.query(LIST_SQL,
                (rs, n) -> dto(rs, professorships), userId);
        return new SubjectForumsResponse(
                rows.stream().filter(r -> r.academic_state() != null).toList(),
                rows.stream().filter(r -> r.academic_state() == null).toList());
    }

    public SubjectForumDto get(String code) {
        Map<String, List<ProfessorshipSummaryDto>> professorships = professorships(code);
        return jdbcTemplate.query(GET_SQL, (rs, n) -> dto(rs, professorships), code).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Materia no encontrada"));
    }

    /** Cátedras con sus docentes, agrupadas por materia; {@code subjectCode} nulo trae todas. */
    private Map<String, List<ProfessorshipSummaryDto>> professorships(String subjectCode) {
        Map<Long, String> subjectOf = new LinkedHashMap<>();
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, List<String>> professors = new LinkedHashMap<>();
        jdbcTemplate.query(PROFESSORSHIPS_SQL, rs -> {
            long id = rs.getLong("id");
            subjectOf.put(id, rs.getString("subject_code"));
            names.put(id, rs.getString("name"));
            List<String> list = professors.computeIfAbsent(id, k -> new ArrayList<>());
            String professor = rs.getString("professor_name");
            if (professor != null) list.add(professor);
        }, subjectCode, subjectCode);
        Map<String, List<ProfessorshipSummaryDto>> bySubject = new LinkedHashMap<>();
        names.forEach((id, name) -> bySubject.computeIfAbsent(subjectOf.get(id), k -> new ArrayList<>())
                .add(new ProfessorshipSummaryDto(id, name, List.copyOf(professors.get(id)))));
        return bySubject;
    }

    private static SubjectForumDto dto(ResultSet rs, Map<String, List<ProfessorshipSummaryDto>> professorships) throws SQLException {
        String code = rs.getString("code");
        return new SubjectForumDto(code, rs.getString("name"), Category.valueOf(rs.getString("category")),
                professorships.getOrDefault(code, List.of()), rs.getInt("posts_count"), rs.getString("academic_state"));
    }
}
