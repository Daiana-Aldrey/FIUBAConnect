package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class AcademicProgressService {

    private final UserRepository users;
    private final JdbcTemplate db;

    public AcademicProgressService(UserRepository users, JdbcTemplate db) {
        this.users = users;
        this.db = db;
    }

    public record Progress(String planCode, boolean historyLoaded,
                           List<AcademicProgressUpdate.Approved> approvedSubjects) {}

    private record Profile(String careerCode, String planCode, boolean historyLoaded) {}

    @Transactional
    public void updateProgress(String googleId, AcademicProgressUpdate request) {
        var user = users.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Usuario no encontrado"));

        String career = user.getPersonalData().getCareerCode();
        if (career == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Primero seleccioná una carrera");
        }

        if (request == null || request.planCode() == null || request.planCode().isBlank()
                || request.approvedSubjects() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Plan y materias requeridos");
        }

        String plan = request.planCode().trim();
        if ("unassigned".equals(plan)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Seleccioná un plan de estudios válido");
        }
        if (!exists("SELECT EXISTS(SELECT 1 FROM academic_plans WHERE career_code = ? AND code = ?)", career, plan)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Plan inexistente para la carrera");
        }
        if (!request.approvedSubjects().isEmpty() && !exists("""
                SELECT EXISTS(SELECT 1 FROM academic_catalog_reviews
                              WHERE career_code = ? AND plan_code = ? AND verified)
                """, career, plan)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El catálogo del plan aún no está verificado");
        }

        Set<String> known = new HashSet<>(db.queryForList("""
                SELECT code FROM academic_subjects WHERE career_code = ? AND plan_code = ?
                """, String.class, career, plan));
        Set<String> seen = new HashSet<>();
        List<AcademicProgressUpdate.Approved> entries = new ArrayList<>();

        for (var item : request.approvedSubjects()) {
            if (item == null || item.subjectCode() == null || item.subjectCode().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código de materia requerido");
            }
            String code = item.subjectCode().trim().toUpperCase(Locale.ROOT);
            if (!known.contains(code)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Materia desconocida: " + code);
            }
            if (!seen.add(code)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Materia duplicada: " + code);
            }
            Integer grade = item.grade();
            LocalDate date = item.approvedOn();
            if (grade != null && (grade < 4 || grade > 10)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La nota aprobada debe estar entre 4 y 10");
            }
            if (date != null && date.isAfter(LocalDate.now())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha no puede ser futura");
            }
            entries.add(new AcademicProgressUpdate.Approved(code, grade, date));
        }

        db.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, user.getId());

        boolean switchingPlan = !Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM academic_profiles
                    WHERE user_id = ? AND career_code = ? AND plan_code = ?
                )
                """, Boolean.class, user.getId(), career, plan));

        db.update("""
                INSERT INTO academic_profiles (user_id, career_code, plan_code, history_loaded)
                VALUES (?, ?, ?, TRUE)
                ON CONFLICT (user_id) DO UPDATE SET
                    career_code = EXCLUDED.career_code,
                    plan_code = EXCLUDED.plan_code,
                    history_loaded = TRUE
                """, user.getId(), career, plan);

        if (!switchingPlan || !entries.isEmpty()) {
            db.update("""
                    DELETE FROM academic_approved_subjects
                    WHERE user_id = ? AND career_code = ? AND plan_code = ?
                    """, user.getId(), career, plan);
        }
        for (var item : entries) {
            db.update("""
                    INSERT INTO academic_approved_subjects
                        (user_id, career_code, plan_code, subject_code, grade, approved_on)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, user.getId(), career, plan, item.subjectCode(), item.grade(),
                    item.approvedOn() == null ? null : Date.valueOf(item.approvedOn()));
        }
    }

    @Transactional(readOnly = true)
    public Progress getProgress(String googleId) {
        var user = users.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        String career = user.getPersonalData().getCareerCode();
        var profiles = db.query("""
                SELECT career_code, plan_code, history_loaded
                FROM academic_profiles WHERE user_id = ?
                """, (rs, row) -> new Profile(
                        rs.getString(1), rs.getString(2), rs.getBoolean(3)), user.getId());
        if (career == null || profiles.isEmpty() || !career.equals(profiles.get(0).careerCode())) {
            return new Progress(null, false, List.of());
        }
        var profile = profiles.get(0);
        var approved = db.query("""
                SELECT subject_code, grade, approved_on
                FROM academic_approved_subjects
                WHERE user_id = ? AND career_code = ? AND plan_code = ?
                ORDER BY subject_code
                """, (rs, row) -> new AcademicProgressUpdate.Approved(
                        rs.getString(1), rs.getObject(2) == null ? null : rs.getInt(2),
                        rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate()),
                user.getId(), career, profile.planCode());
        return new Progress(profile.planCode(), profile.historyLoaded(), approved);
    }

    private boolean exists(String sql, String career, String plan) {
        return Boolean.TRUE.equals(db.queryForObject(sql, Boolean.class, career, plan));
    }
}
