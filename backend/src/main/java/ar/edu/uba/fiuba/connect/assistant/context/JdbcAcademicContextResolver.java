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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resuelve el contexto académico del estudiante (CA 4) leyendo el perfil académico, las cursadas en curso,
 * las materias aprobadas y calculando las materias habilitadas con {@link AcademicProgress} (misma lógica
 * que {@code AcademicStatusService}).
 * Nunca lanza: ante perfil incompleto o error de lectura devuelve un contexto vacío / {@code complete=false}.
 */
@Service
public class JdbcAcademicContextResolver implements AcademicContextResolver {

    private static final Logger log = LoggerFactory.getLogger(JdbcAcademicContextResolver.class);
    private static final long STATIC_CACHE_TTL_MS = 5 * 60 * 1000L;

    private final JdbcTemplate jdbc;
    private final Map<String, CachedPlanCatalog> planCatalogCache = new ConcurrentHashMap<>();
    private final Map<String, CachedCareerName> careerNameCache = new ConcurrentHashMap<>();

    public JdbcAcademicContextResolver(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record CachedPlanCatalog(
            Map<String, CatalogSubject> byCode,
            Set<String> cbcCodes,
            List<AcademicProgress.Subject> progressSubjects,
            Map<String, Set<String>> forumCodesBySubject,
            long expiresAtMillis) {}

    private record CachedCareerName(String name, long expiresAtMillis) {}

    private record CatalogSubject(
            String code,
            String name,
            int credits,
            int minCredits,
            boolean cbc,
            boolean requiresCbc,
            String forumCode) {}

    private record EligibilityOutcome(
            List<EligibleSubject> eligible,
            int earnedCredits,
            Set<String> forumSubjectsCursando) {}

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

        Set<String> cursando = new LinkedHashSet<>();
        Set<String> allTakenCourses = new LinkedHashSet<>();
        jdbc.query(
                "SELECT subject_code, state FROM academic_subject_courses "
                        + "WHERE user_id = ? AND career_code = ? AND plan_code = ? "
                        + "ORDER BY subject_code",
                (RowCallbackHandler) rs -> {
                    String code = rs.getString("subject_code");
                    String state = rs.getString("state");
                    if (code != null) {
                        allTakenCourses.add(code);
                        if ("IN_PROGRESS".equals(state)) {
                            cursando.add(code);
                        }
                    }
                },
                userId, careerCode, planCode);

        Set<String> aprobadas = codes(
                "SELECT subject_code FROM academic_approved_subjects "
                        + "WHERE user_id = ? AND career_code = ? AND plan_code = ? ORDER BY subject_code",
                userId, careerCode, planCode);

        EligibilityOutcome outcome = computeEligibleSubjects(
                careerCode, planCode, aprobadas, allTakenCourses, cursando);

        return new AcademicContext(userId, careerCode, careerName(careerCode), planCode,
                Set.copyOf(cursando), Set.copyOf(aprobadas), Set.copyOf(outcome.forumSubjectsCursando()),
                List.copyOf(outcome.eligible()), true, outcome.earnedCredits());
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

    private EligibilityOutcome computeEligibleSubjects(String careerCode,
                                                       String planCode,
                                                       Set<String> aprobadas,
                                                       Set<String> beingTaken,
                                                       Set<String> cursando) {
        CachedPlanCatalog planCatalog = loadPlanCatalog(careerCode, planCode);
        if (planCatalog == null) {
            return new EligibilityOutcome(
                    List.of(),
                    computeEarnedCredits(careerCode, planCode, aprobadas),
                    loadForumCodesFallback(careerCode, planCode, cursando));
        }

        Map<String, CatalogSubject> byCode = planCatalog.byCode();
        Set<String> cbcCodes = planCatalog.cbcCodes();

        int earned = aprobadas.stream()
                .mapToInt(code -> {
                    CatalogSubject s = byCode.get(code);
                    return s == null ? 0 : s.credits();
                })
                .sum();

        long missingCbc = cbcCodes.stream().filter(code -> !aprobadas.contains(code)).count();
        boolean cbcComplete = !cbcCodes.isEmpty() && missingCbc == 0;

        List<EligibleSubject> eligibleList = new ArrayList<>();
        for (AcademicProgress.Status item : AcademicProgress.calculate(planCatalog.progressSubjects(), aprobadas)) {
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

        Set<String> forumSubjects = new TreeSet<>();
        for (String code : cursando) {
            Set<String> mapped = planCatalog.forumCodesBySubject().get(code);
            if (mapped != null) {
                forumSubjects.addAll(mapped);
            }
        }

        return new EligibilityOutcome(eligibleList, earned, forumSubjects);
    }

    private CachedPlanCatalog loadPlanCatalog(String careerCode, String planCode) {
        String key = careerCode + "::" + planCode;
        long now = System.currentTimeMillis();
        CachedPlanCatalog cached = planCatalogCache.get(key);
        if (cached != null && now < cached.expiresAtMillis()) {
            return cached;
        }

        Boolean verified = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_catalog_reviews WHERE career_code = ? AND plan_code = ? AND verified)",
                Boolean.class, careerCode, planCode);
        if (!Boolean.TRUE.equals(verified)) {
            return null;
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
            return null;
        }

        Map<String, CatalogSubject> byCode = new LinkedHashMap<>();
        Set<String> cbcCodes = new HashSet<>();
        List<AcademicProgress.Subject> subjects = new ArrayList<>();
        Map<String, Set<String>> forumCodesBySubject = new HashMap<>();

        for (CatalogSubject subject : catalog) {
            if (subject.forumCode() != null && !subject.forumCode().isBlank()) {
                forumCodesBySubject
                        .computeIfAbsent(subject.code(), ignored -> new LinkedHashSet<>())
                        .add(subject.forumCode());
            }
            if (byCode.putIfAbsent(subject.code(), subject) == null) {
                if (subject.cbc()) cbcCodes.add(subject.code());
                subjects.add(new AcademicProgress.Subject(
                        subject.code(), subject.name(),
                        prerequisites.getOrDefault(subject.code(), List.of())));
            }
        }

        CachedPlanCatalog fresh = new CachedPlanCatalog(
                Map.copyOf(byCode),
                Set.copyOf(cbcCodes),
                List.copyOf(subjects),
                forumCodesBySubject,
                now + STATIC_CACHE_TTL_MS);
        planCatalogCache.put(key, fresh);
        return fresh;
    }

    private Set<String> loadForumCodesFallback(String careerCode, String planCode, Set<String> cursando) {
        if (cursando.isEmpty()) {
            return Set.of();
        }
        String placeholders = String.join(",", cursando.stream().map(c -> "?").toList());
        List<Object> params = new ArrayList<>();
        params.add(careerCode);
        params.add(planCode);
        params.addAll(cursando);
        return codes(
                "SELECT DISTINCT fsc.forum_subject_code FROM forum_subject_codes fsc "
                        + "JOIN academic_subjects s ON s.code = fsc.code "
                        + "WHERE s.career_code = ? AND s.plan_code = ? AND fsc.code IN (" + placeholders + ") "
                        + "ORDER BY fsc.forum_subject_code",
                params.toArray());
    }

    private String careerName(String careerCode) {
        if (careerCode == null) return null;
        long now = System.currentTimeMillis();
        CachedCareerName cached = careerNameCache.get(careerCode);
        if (cached != null && now < cached.expiresAtMillis()) {
            return cached.name();
        }
        List<String> names = jdbc.query("SELECT name FROM careers WHERE code = ?", (rs, i) -> rs.getString(1), careerCode);
        String name = names.isEmpty() ? null : names.get(0);
        if (name != null) {
            careerNameCache.put(careerCode, new CachedCareerName(name, now + STATIC_CACHE_TTL_MS));
        }
        return name;
    }

    private Set<String> codes(String sql, Object... args) {
        return new LinkedHashSet<>(jdbc.query(sql, (rs, i) -> rs.getString(1), args));
    }
}
