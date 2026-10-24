package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.academic.domain.AcademicProgress;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Service
public class AcademicStatusService {

    private final UserRepository users;
    private final JdbcTemplate db;

    public AcademicStatusService(UserRepository users, JdbcTemplate db) {
        this.users = users;
        this.db = db;
    }

    public record Summary(String careerCode, String planCode, boolean catalogAvailable,
                          boolean historyLoaded, long approvedCount, long availableCount,
                          List<AcademicProgress.Status> subjects) {}

    private record Profile(String careerCode, String planCode, boolean historyLoaded) {}

    @Transactional(readOnly = true)
    public Summary getStatus(String googleId) {
        var user = users.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        String career = user.getPersonalData().getCareerCode();
        if (career == null) return new Summary(null, null, false, false, 0, 0, List.of());

        var profiles = db.query("""
                SELECT career_code, plan_code, history_loaded
                FROM academic_profiles WHERE user_id = ?
                """, (rs, row) -> new Profile(rs.getString(1), rs.getString(2), rs.getBoolean(3)),
                user.getId());

        if (profiles.isEmpty() || !career.equals(profiles.get(0).careerCode())) {
            return new Summary(career, null, false, false, 0, 0, List.of());
        }
        var profile = profiles.get(0);
        String plan = profile.planCode();

        boolean verified = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_catalog_reviews
                              WHERE career_code = ? AND plan_code = ? AND verified)
                """, Boolean.class, career, plan));
        if (!verified) {
            return new Summary(career, plan, false, profile.historyLoaded(), 0, 0, List.of());
        }

        Map<String, List<String>> requirements = new HashMap<>();
        db.query("""
                SELECT subject_code, required_code FROM academic_prerequisites
                WHERE career_code = ? AND plan_code = ?
                """, rs -> {
                    requirements.computeIfAbsent(rs.getString(1), key -> new ArrayList<>())
                            .add(rs.getString(2));
                }, career, plan);

        Map<String, Integer> credits = new HashMap<>();
        Map<String, Integer> minimums = new HashMap<>();
        var subjects = db.query("""
                SELECT code, name, credits, min_approved_credits
                FROM academic_subjects WHERE career_code = ? AND plan_code = ?
                ORDER BY name
                """, (rs, row) -> {
                    String code = rs.getString("code");
                    credits.put(code, rs.getInt("credits"));
                    minimums.put(code, rs.getInt("min_approved_credits"));
                    return new AcademicProgress.Subject(code, rs.getString("name"),
                            requirements.getOrDefault(code, List.of()));
                }, career, plan);

        var approved = new HashSet<>(db.queryForList("""
                SELECT subject_code FROM academic_approved_subjects
                WHERE user_id = ? AND career_code = ? AND plan_code = ?
                """, String.class, user.getId(), career, plan));
        int earned = approved.stream().mapToInt(code -> credits.getOrDefault(code, 0)).sum();
        var status = AcademicProgress.calculate(subjects, approved).stream()
                .map(item -> new AcademicProgress.Status(
                        item.code(), item.name(), item.approved(),
                        item.eligible() && earned >= minimums.getOrDefault(item.code(), 0),
                        item.prerequisites()))
                .toList();

        return new Summary(career, plan, !subjects.isEmpty(), profile.historyLoaded(),
                status.stream().filter(AcademicProgress.Status::approved).count(),
                status.stream().filter(AcademicProgress.Status::eligible).count(), status);
    }
}
