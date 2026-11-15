package ar.edu.uba.fiuba.connect.assistant.context;

import ar.edu.uba.fiuba.connect.academic.domain.AcademicProgress;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.EligibleSubject;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.AcademicContextResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resuelve el contexto académico del estudiante (CA 4) leyendo el perfil académico, las cursadas en curso,
 * las materias aprobadas y calculando las materias habilitadas con {@link AcademicProgress} (misma lógica
 * que {@code AcademicStatusService}).
 * Nunca lanza: ante perfil incompleto o error de lectura devuelve un contexto vacío / {@code complete=false}.
 */
@Service
public class JdbcAcademicContextResolver implements AcademicContextResolver {

    private static final Logger log = LoggerFactory.getLogger(JdbcAcademicContextResolver.class);

    private final JdbcTemplate jdbc;

    public JdbcAcademicContextResolver(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record CatalogSubject(
            String code,
            String name,
            int credits,
            int minCredits,
            boolean cbc,
            boolean requiresCbc,
            String forumCode) {}

    @Override
    public AcademicContext resolve(Long userId) {
        if (userId == null) return AcademicContext.empty(null);
        try {
            return load(userId);
        } catch (RuntimeException e) {
            log.warn("No se pudo resolver el contexto académico del usuario {}: {}", userId, e.getMessage());
            return AcademicContext.empty(userId);
        }
    }

    private AcademicContext load(Long userId) {
        List<String[]> profile = jdbc.query(
                "SELECT career_code, plan_code FROM academic_profiles WHERE user_id = ?",
                (rs, i) -> new String[]{rs.getString("career_code"), rs.getString("plan_code")}, userId);

        if (profile.isEmpty()) {
            // Sin perfil académico: se conserva la carrera declarada en datos personales, si existe.
            List<String> careers = jdbc.query(
                    "SELECT career_code FROM personal_data WHERE user_id = ? AND career_code IS NOT NULL",
                    (rs, i) -> rs.getString(1), userId);
            if (careers.isEmpty()) return AcademicContext.empty(userId);
            String careerCode = careers.get(0);
            return new AcademicContext(userId, careerCode, careerName(careerCode), null,
                    Set.of(), Set.of(), Set.of(), List.of(), false);
        }

        String careerCode = profile.get(0)[0];
        String planCode = profile.get(0)[1];

        Set<String> cursando = codes(
                "SELECT subject_code FROM academic_subject_courses "
                        + "WHERE user_id = ? AND career_code = ? AND plan_code = ? AND state = 'IN_PROGRESS' "
                        + "ORDER BY subject_code", userId, careerCode, planCode);
        Set<String> allTakenCourses = codes(
                "SELECT subject_code FROM academic_subject_courses "
                        + "WHERE user_id = ? AND career_code = ? AND plan_code = ? "
                        + "ORDER BY subject_code", userId, careerCode, planCode);
        Set<String> aprobadas = codes(
                "SELECT subject_code FROM academic_approved_subjects "
                        + "WHERE user_id = ? AND career_code = ? AND plan_code = ? ORDER BY subject_code",
                userId, careerCode, planCode);
        Set<String> foros = codes(
                "SELECT DISTINCT fsc.forum_subject_code FROM academic_subject_courses c "
                        + "JOIN forum_subject_codes fsc ON fsc.code = c.subject_code "
                        + "WHERE c.user_id = ? AND c.career_code = ? AND c.plan_code = ? AND c.state = 'IN_PROGRESS' "
                        + "ORDER BY fsc.forum_subject_code", userId, careerCode, planCode);

        List<EligibleSubject> habilitadas = computeEligibleSubjects(
                careerCode, planCode, aprobadas, allTakenCourses);
        int earnedCredits = computeEarnedCredits(careerCode, planCode, aprobadas);

        return new AcademicContext(userId, careerCode, careerName(careerCode), planCode,
                Set.copyOf(cursando), Set.copyOf(aprobadas), Set.copyOf(foros),
                List.copyOf(habilitadas), true, earnedCredits);
    }

    private int computeEarnedCredits(String careerCode, String planCode, Set<String> aprobadas) {
        if (aprobadas == null || aprobadas.isEmpty()) {
            return 0;
        }
        String placeholders = String.join(",", aprobadas.stream().map(c -> "?").toList());
        List<Object> params = new ArrayList<>();
        params.add(careerCode);
        params.add(planCode);
        params.addAll(aprobadas);
        Integer sum = jdbc.queryForObject(
                "SELECT COALESCE(SUM(credits), 0) FROM academic_subjects WHERE career_code = ? AND plan_code = ? AND code IN (" + placeholders + ")",
                Integer.class, params.toArray());
        return sum == null ? 0 : sum;
    }

    private List<EligibleSubject> computeEligibleSubjects(String careerCode,
                                                          String planCode,
                                                          Set<String> aprobadas,
                                                          Set<String> beingTaken) {
        Boolean verified = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_catalog_reviews WHERE career_code = ? AND plan_code = ? AND verified)",
                Boolean.class, careerCode, planCode);
        if (!Boolean.TRUE.equals(verified)) {
            return List.of();
        }

        Map<String, List<String>> prerequisites = new HashMap<>();
        jdbc.query(
                "SELECT subject_code, required_code FROM academic_prerequisites WHERE career_code = ? AND plan_code = ?",
                (RowCallbackHandler) rs -> prerequisites
                        .computeIfAbsent(rs.getString(1), ignored -> new ArrayList<>())
                        .add(rs.getString(2)),
                careerCode, planCode);

        List<CatalogSubject> catalog = jdbc.query("""
                SELECT s.code, s.name, s.credits, s.min_approved_credits, s.is_cbc, s.requires_cbc, fsc.forum_subject_code
                FROM academic_subjects s
                LEFT JOIN forum_subject_codes fsc ON fsc.code = s.code
                WHERE s.career_code = ? AND s.plan_code = ?
                ORDER BY s.name
                """,
                (rs, row) -> new CatalogSubject(
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getInt("credits"),
                        rs.getInt("min_approved_credits"),
                        rs.getBoolean("is_cbc"),
                        rs.getBoolean("requires_cbc"),
                        rs.getString("forum_subject_code")),
                careerCode, planCode);

        if (catalog.isEmpty()) {
            return List.of();
        }

        Map<String, CatalogSubject> byCode = new HashMap<>();
        Set<String> cbcCodes = new HashSet<>();
        List<AcademicProgress.Subject> subjects = new ArrayList<>();

        for (CatalogSubject subject : catalog) {
            byCode.put(subject.code(), subject);
            if (subject.cbc()) cbcCodes.add(subject.code());
            subjects.add(new AcademicProgress.Subject(
                    subject.code(), subject.name(),
                    prerequisites.getOrDefault(subject.code(), List.of())));
        }

        int earned = aprobadas.stream()
                .mapToInt(code -> {
                    CatalogSubject s = byCode.get(code);
                    return s == null ? 0 : s.credits();
                })
                .sum();

        long missingCbc = cbcCodes.stream().filter(code -> !aprobadas.contains(code)).count();
        boolean cbcComplete = !cbcCodes.isEmpty() && missingCbc == 0;

        List<EligibleSubject> eligibleList = new ArrayList<>();
        for (AcademicProgress.Status item : AcademicProgress.calculate(subjects, aprobadas)) {
            CatalogSubject subject = byCode.get(item.code());
            if (subject == null) continue;
            boolean eligible = item.eligible()
                    && earned >= subject.minCredits()
                    && (!subject.requiresCbc() || cbcComplete)
                    && !beingTaken.contains(item.code());
            if (eligible) {
                eligibleList.add(new EligibleSubject(subject.code(), subject.name(), subject.forumCode()));
            }
        }
        return eligibleList;
    }

    private String careerName(String careerCode) {
        List<String> names = jdbc.query("SELECT name FROM careers WHERE code = ?", (rs, i) -> rs.getString(1), careerCode);
        return names.isEmpty() ? null : names.get(0);
    }

    private Set<String> codes(String sql, Object... args) {
        return new LinkedHashSet<>(jdbc.query(sql, (rs, i) -> rs.getString(1), args));
    }
}
