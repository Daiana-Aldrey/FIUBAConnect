package ar.edu.uba.fiuba.connect.assistant.retrieval;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Optional;

/** Reconoce qué materias del plan se mencionan en una consulta. */
final class PlanSubjects {

    private PlanSubjects() {}

    record Subject(Long id, String code, String name) {}

    /**
     * Materia mencionada en la consulta normalizada: la de nombre más largo que aparezca completa.
     */
    static List<Subject> all(JdbcTemplate jdbc, String career, String plan) {
        return jdbc.query(
                "SELECT id, code, name FROM academic_subjects WHERE career_code = ? AND plan_code = ?",
                (rs, i) -> new Subject(rs.getLong("id"), rs.getString("code"), rs.getString("name")),
                career, plan);
    }

    static Optional<Subject> match(JdbcTemplate jdbc, String career, String plan, String norm) {
        List<Subject> subjects = all(jdbc, career, plan);

        Subject best = null;
        String bestKey = null;
        for (Subject subject : subjects) {
            String key = AcademicReranker.normalize(subject.name());
            if (!key.isBlank() && (" " + norm + " ").contains(" " + key + " ")
                    && (bestKey == null || key.length() > bestKey.length())) {
                best = subject;
                bestKey = key;
            }
        }
        return Optional.ofNullable(best);
    }
}
