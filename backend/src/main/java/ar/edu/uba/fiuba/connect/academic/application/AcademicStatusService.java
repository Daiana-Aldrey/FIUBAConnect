package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.academic.domain.AcademicProgress;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class AcademicStatusService {
    private final UserRepository users;
    private final JdbcTemplate db;

    public AcademicStatusService(UserRepository users, JdbcTemplate db) {
        this.users = users;
        this.db = db;
    }

    public record SubjectStatus(String code, String name, boolean approved, boolean eligible,
                                List<AcademicProgress.Prerequisite> prerequisites, int credits,
                                String category, List<String> blockingReasons,
                                int minCredits, boolean cbc, boolean requiresCbc,
                                Integer planSemester) {}

    public record CategoryCreditProgress(String category, int requiredCredits,
                                         int approvedCredits, int countedCredits) {}

    public record CreditProgress(int requiredCredits, int countedCredits, int remainingCredits,
                                 double percentage, List<CategoryCreditProgress> categories) {}

    public record Summary(String careerCode, String planCode, boolean catalogAvailable,
                          boolean historyLoaded, long approvedCount, long availableCount,
                          List<SubjectStatus> subjects, int approvedCredits,
                          CreditProgress creditProgress) {}

    private record Profile(String career, String plan, boolean historyLoaded) {}

    private record CatalogSubject(String code, String name, int credits, int minCredits,
                                  boolean cbc, boolean requiresCbc, String category,
                                  Integer planSemester) {}

    @Transactional(readOnly = true)
    public Summary getStatus(String googleId) {
        var user = users.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        String career = user.getPersonalData().getCareerCode();
        if (career == null) return empty(null, null, false);

        var profile = db.query("""
                SELECT career_code, plan_code, history_loaded
                FROM academic_profiles WHERE user_id = ?
                """, (rs, row) -> new Profile(
                rs.getString(1), rs.getString(2), rs.getBoolean(3)), user.getId())
                .stream().findFirst().orElse(null);

        if (profile == null || !career.equals(profile.career())) {
            return empty(career, null, false);
        }

        String plan = profile.plan();
        boolean verified = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_catalog_reviews
                              WHERE career_code = ? AND plan_code = ? AND verified)
                """, Boolean.class, career, plan));

        if (!verified) return empty(career, plan, profile.historyLoaded());

        Map<String, List<String>> prerequisites = new HashMap<>();

        db.query("""
                SELECT subject_code, required_code FROM academic_prerequisites
                WHERE career_code = ? AND plan_code = ?
                """, (RowCallbackHandler) rs -> prerequisites
                .computeIfAbsent(rs.getString(1), ignored -> new ArrayList<>())
                .add(rs.getString(2)), career, plan);

        var catalog = db.query("""
                SELECT code, name, credits, min_approved_credits, is_cbc, requires_cbc, category,
                       plan_semester
                FROM academic_subjects WHERE career_code = ? AND plan_code = ?
                ORDER BY name
                """, (rs, row) -> new CatalogSubject(
                rs.getString("code"), rs.getString("name"), rs.getInt("credits"),
                rs.getInt("min_approved_credits"), rs.getBoolean("is_cbc"),
                rs.getBoolean("requires_cbc"), rs.getString("category"),
                rs.getObject("plan_semester", Integer.class)), career, plan);

        Map<String, CatalogSubject> byCode = new HashMap<>();
        Set<String> cbcCodes = new HashSet<>();
        List<AcademicProgress.Subject> subjects = new ArrayList<>();

        for (var subject : catalog) {
            byCode.put(subject.code(), subject);
            if (subject.cbc()) cbcCodes.add(subject.code());

            subjects.add(new AcademicProgress.Subject(
                    subject.code(), subject.name(),
                    prerequisites.getOrDefault(subject.code(), List.of())));
        }

        Set<String> approved = new HashSet<>(db.queryForList("""
                SELECT subject_code FROM academic_approved_subjects
                WHERE user_id = ? AND career_code = ? AND plan_code = ?
                """, String.class, user.getId(), career, plan));

        int earned = approved.stream().mapToInt(code -> {
            var subject = byCode.get(code);
            return subject == null ? 0 : subject.credits();
        }).sum();

        long missingCbc = cbcCodes.stream()
                .filter(code -> !approved.contains(code))
                .count();

        boolean cbcComplete = !cbcCodes.isEmpty() && missingCbc == 0;

        Set<String> beingTaken = new HashSet<>(db.queryForList("""
                SELECT subject_code FROM academic_subject_courses
                WHERE user_id = ? AND career_code = ? AND plan_code = ?
                """, String.class, user.getId(), career, plan));

        List<SubjectStatus> status = AcademicProgress.calculate(subjects, approved)
                .stream()
                .map(item -> {
                    CatalogSubject subject = byCode.get(item.code());
                    List<String> reasons = new ArrayList<>();

                    if (!item.approved()) {
                        var pending = item.prerequisites().stream()
                                .filter(p -> !p.approved())
                                .map(AcademicProgress.Prerequisite::name)
                                .toList();

                        if (!pending.isEmpty()) {
                            reasons.add("Correlativas pendientes: "
                                    + String.join(", ", pending));
                        }

                        int missingCredits = Math.max(
                                0, subject.minCredits() - earned);

                        if (missingCredits > 0) {
                            reasons.add("Faltan " + missingCredits
                                    + " créditos aprobados (mínimo: "
                                    + subject.minCredits() + ")");
                        }

                        if (subject.requiresCbc() && !cbcComplete) {
                            reasons.add(cbcCodes.isEmpty()
                                    ? "No se pudo validar el CBC del plan"
                                    : "CBC incompleto: " + (missingCbc == 1
                                            ? "falta 1 materia"
                                            : "faltan " + missingCbc + " materias"));
                        }
                    }

                    boolean eligible = item.eligible()
                            && earned >= subject.minCredits()
                            && (!subject.requiresCbc() || cbcComplete)
                            && !beingTaken.contains(item.code());

                    return new SubjectStatus(
                            item.code(), item.name(), item.approved(), eligible,
                            item.prerequisites(), subject.credits(),
                            subject.category(), List.copyOf(reasons),
                            subject.minCredits(), subject.cbc(), subject.requiresCbc(),
                            subject.planSemester());
                })
                .toList();

        CreditProgress creditProgress = "036".equals(career) && "2023".equals(plan)
                ? plan2023Progress(approved, byCode)
                : null;

        return new Summary(
                career, plan, !subjects.isEmpty(), profile.historyLoaded(),
                status.stream().filter(SubjectStatus::approved).count(),
                status.stream().filter(SubjectStatus::eligible).count(),
                status, earned, creditProgress);
    }

    private static Summary empty(String career, String plan, boolean historyLoaded) {
        return new Summary(career, plan, false, historyLoaded, 0, 0, List.of(), 0, null);
    }

    private static CreditProgress plan2023Progress(
            Set<String> approved, Map<String, CatalogSubject> byCode) {

        Map<String, Integer> earnedByCategory = new HashMap<>();

        for (String code : approved) {
            var subject = byCode.get(code);

            if (subject != null && subject.category() != null) {
                earnedByCategory.merge(
                        subject.category(), subject.credits(), Integer::sum);
            }
        }

        var groups = List.of(
                categoryProgress("CBC", 38, earnedByCategory),
                categoryProgress("Materias Obligatorias", 152, earnedByCategory),
                categoryProgress("Materias Electivas", 24, earnedByCategory),
                categoryProgress("Trabajo Integrador Final", 12, earnedByCategory));

        int required = groups.stream()
                .mapToInt(CategoryCreditProgress::requiredCredits).sum();

        int counted = groups.stream()
                .mapToInt(CategoryCreditProgress::countedCredits).sum();

        return new CreditProgress(
                required, counted, required - counted,
                Math.round(counted * 1000.0 / required) / 10.0, groups);
    }

    private static CategoryCreditProgress categoryProgress(
            String category, int required, Map<String, Integer> earnedByCategory) {

        int earned = earnedByCategory.getOrDefault(category, 0);
        return new CategoryCreditProgress(
                category, required, earned, Math.min(earned, required));
    }
}
