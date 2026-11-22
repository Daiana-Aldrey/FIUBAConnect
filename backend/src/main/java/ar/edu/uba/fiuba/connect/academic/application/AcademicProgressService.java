package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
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
                           List<AcademicProgressUpdate.Approved> approvedSubjects,
                           List<AcademicProgressUpdate.Course> courses,
                           List<String> retakenSubjects) {}

    private record Student(long id, String career) {}
    private record Profile(String career, String plan, boolean historyLoaded) {}

    private Student student(String googleId) {
        var user = users.findByGoogleId(googleId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        return new Student(user.getId(), user.getPersonalData().getCareerCode());
    }

    private Student studentWithCareer(String googleId) {
        var student = student(googleId);
        if (student.career() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Primero seleccioná una carrera");
        }
        return student;
    }

    private String validPlan(String career, String requestedPlan) {
        if (requestedPlan == null || requestedPlan.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Seleccioná un plan de estudios");
        }
        String plan = requestedPlan.trim();
        boolean valid = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_plans
                              WHERE career_code = ? AND code = ? AND enabled)
                """, Boolean.class, career, plan));
        if ("unassigned".equalsIgnoreCase(plan) || !valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Plan inexistente para la carrera");
        }
        return plan;
    }

    private Profile profile(long userId) {
        return db.query("""
                SELECT career_code, plan_code, history_loaded
                FROM academic_profiles WHERE user_id = ?
                """, (rs, row) -> new Profile(
                        rs.getString(1), rs.getString(2), rs.getBoolean(3)), userId)
                .stream().findFirst().orElse(null);
    }

    private void saveProfile(Student student, String plan, boolean historyLoaded) {
        db.update("""
                INSERT INTO academic_profiles (user_id, career_code, plan_code, history_loaded)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET
                    career_code = EXCLUDED.career_code,
                    plan_code = EXCLUDED.plan_code,
                    history_loaded = EXCLUDED.history_loaded
                """, student.id(), student.career(), plan, historyLoaded);
    }

    private static String checkedCode(String raw, Set<String> known, Set<String> seen) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código de materia requerido");
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        if (!known.contains(code) || !seen.add(code)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Materia desconocida o duplicada: " + code);
        }
        return code;
    }

    private static void validDate(LocalDate date) {
        if (date != null && date.isAfter(LocalDate.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La fecha no puede ser futura");
        }
    }


    private void validateApprovals(String career, String plan,
                                   List<AcademicProgressUpdate.Approved> entries) {
        if (entries.isEmpty()) return;

        record Rule(String name, int credits, int minimum,
                    boolean cbc, boolean requiresCbc) {}

        var rules = db.query("""
                SELECT code, name, credits, min_approved_credits, is_cbc, requires_cbc
                FROM academic_subjects WHERE career_code = ? AND plan_code = ?
                """, rs -> {
            var result = new java.util.HashMap<String, Rule>();
            while (rs.next()) {
                result.put(rs.getString("code"), new Rule(
                        rs.getString("name"),
                        rs.getInt("credits"),
                        rs.getInt("min_approved_credits"),
                        rs.getBoolean("is_cbc"),
                        rs.getBoolean("requires_cbc")));
            }
            return result;
        }, career, plan);

        var approvedCodes = new HashSet<String>();
        for (var entry : entries) {
            approvedCodes.add(entry.subjectCode());
        }

        int totalCredits = approvedCodes.stream()
                .mapToInt(code -> rules.get(code).credits())
                .sum();

        var cbcCodes = new HashSet<String>();
        rules.forEach((code, rule) -> {
            if (rule.cbc()) cbcCodes.add(code);
        });

        var prerequisites = new java.util.HashMap<String, List<String>>();
        db.query("""
                SELECT subject_code, required_code
                FROM academic_prerequisites
                WHERE career_code = ? AND plan_code = ?
                """, (RowCallbackHandler) rs -> prerequisites
                .computeIfAbsent(rs.getString(1), ignored -> new ArrayList<>())
                .add(rs.getString(2)), career, plan);

        for (var entry : entries) {
            String code = entry.subjectCode();
            Rule rule = rules.get(code);
            String problem = null;

            if (!approvedCodes.containsAll(
                    prerequisites.getOrDefault(code, List.of()))) {
                problem = "correlatividades pendientes";
            } else if (rule.requiresCbc()
                    && (cbcCodes.isEmpty()
                    || !approvedCodes.containsAll(cbcCodes))) {
                problem = "CBC incompleto";
            } else if (totalCredits - rule.credits() < rule.minimum()) {
                problem = "requiere " + rule.minimum() + " créditos previos";
            }

            if (problem != null) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "No se puede aprobar " + rule.name() + ": " + problem);
            }
        }
    }

    /**
     * Una materia aprobada no se puede cambiar: el pedido debe traerla igual (misma nota y fecha),
     * sin pasarla a cursada ni marcarla o desmarcarla como recursada.
     */
    private void assertApprovedUnchanged(Student student, String plan,
                                         List<AcademicProgressUpdate.Approved> approved,
                                         List<AcademicProgressUpdate.Course> courses,
                                         Set<String> retakes) {
        // Las CBC aprobadas automáticamente (sin nota ni fecha) las maneja el sistema, no el estudiante
        var stored = db.query("""
                SELECT a.subject_code, a.grade, a.approved_on FROM academic_approved_subjects a
                JOIN academic_subjects s ON s.career_code = a.career_code
                  AND s.plan_code = a.plan_code AND s.code = a.subject_code
                WHERE a.user_id = ? AND a.career_code = ? AND a.plan_code = ?
                  AND NOT (s.is_cbc AND a.grade IS NULL AND a.approved_on IS NULL)
                """, (rs, row) -> new AcademicProgressUpdate.Approved(
                rs.getString(1), rs.getObject(2) == null ? null : rs.getInt(2),
                rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate()),
                student.id(), student.career(), plan);

        if (stored.isEmpty()) {
            return;
        }

        Set<String> storedRetakes = new HashSet<>(db.queryForList("""
                SELECT subject_code FROM academic_subject_retakes
                WHERE user_id = ? AND career_code = ? AND plan_code = ?
                """, String.class, student.id(), student.career(), plan));

        Map<String, AcademicProgressUpdate.Approved> requested = new HashMap<>();
        for (var item : approved) {
            requested.put(item.subjectCode(), item);
        }
        Set<String> requestedCourses = new HashSet<>();
        for (var item : courses) {
            requestedCourses.add(item.subjectCode());
        }

        for (var old : stored) {
            String code = old.subjectCode();
            var now = requested.get(code);
            boolean changed = now == null
                    || !Objects.equals(now.grade(), old.grade())
                    || !Objects.equals(now.approvedOn(), old.approvedOn())
                    || requestedCourses.contains(code)
                    || retakes.contains(code) != storedRetakes.contains(code);

            if (changed) {
                String name = db.queryForList("""
                        SELECT name FROM academic_subjects
                        WHERE career_code = ? AND plan_code = ? AND code = ?
                        """, String.class, student.career(), plan, code)
                        .stream().findFirst().orElse(code);
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "No se puede modificar " + name + ": una materia aprobada no se puede cambiar");
            }
        }
    }

    @Transactional
    public void updateProgress(String googleId, AcademicProgressUpdate request) {
        Student student = studentWithCareer(googleId);
        if (request == null || request.approvedSubjects() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Plan y materias requeridos");
        }
        String plan = validPlan(student.career(), request.planCode());
        var requestedCourses = request.courses() == null
                ? List.<AcademicProgressUpdate.Course>of() : request.courses();
        var requestedRetakes = request.retakenSubjects() == null
                ? List.<String>of() : request.retakenSubjects();
        boolean hasItems = !request.approvedSubjects().isEmpty()
                || !requestedCourses.isEmpty() || !requestedRetakes.isEmpty();

        if (hasItems && !Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_catalog_reviews
                              WHERE career_code = ? AND plan_code = ? AND verified)
                """, Boolean.class, student.career(), plan))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El catálogo del plan aún no está verificado");
        }

        Set<String> known = new HashSet<>(db.queryForList("""
                SELECT code FROM academic_subjects
                WHERE career_code = ? AND plan_code = ?
                """, String.class, student.career(), plan));
        Set<String> seen = new HashSet<>();
        List<AcademicProgressUpdate.Approved> approved = new ArrayList<>();
        List<AcademicProgressUpdate.Course> courses = new ArrayList<>();
        Set<String> retakes = new HashSet<>();

        for (var item : request.approvedSubjects()) {
            if (item == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Materia aprobada inválida");
            }
            String code = checkedCode(item.subjectCode(), known, seen);
            Integer grade = item.grade();
            if (grade != null && (grade < 4 || grade > 10)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "La nota aprobada debe estar entre 4 y 10");
            }
            validDate(item.approvedOn());
            approved.add(new AcademicProgressUpdate.Approved(code, grade, item.approvedOn()));
        }

        for (var item : requestedCourses) {
            if (item == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cursada inválida");
            }
            String code = checkedCode(item.subjectCode(), known, seen);
            if (!"IN_PROGRESS".equals(item.state()) && !"COMPLETED".equals(item.state())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado de cursada inválido");
            }
            if ("IN_PROGRESS".equals(item.state())
                    && (item.grade() != null || item.completedOn() != null)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Cursando no admite nota ni fecha final");
            }
            if (item.grade() != null && (item.grade() < 1 || item.grade() > 10)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "La nota de cursada debe estar entre 1 y 10");
            }
            validDate(item.completedOn());
            courses.add(new AcademicProgressUpdate.Course(
                    code, item.state(), item.grade(), item.completedOn()));
        }

        for (var code : requestedRetakes) {
            checkedCode(code, known, retakes);
        }

        validateApprovals(student.career(), plan, approved);

        // Evitar escrituras simultáneas del historial del mismo usuario.
        db.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE",
                Long.class, student.id());

        assertApprovedUnchanged(student, plan, approved, courses, retakes);

        Profile current = profile(student.id());
        boolean switching = current == null || !student.career().equals(current.career())
                || !plan.equals(current.plan());

        saveProfile(student, plan, true);

        // Al volver a un plan sin enviar historial, recuperar sus datos anteriores.
        // En los demás casos reemplazar todos los estados de manera atómica.
        if (!switching || hasItems) {
            for (String table : List.of(
                    "academic_approved_subjects",
                    "academic_subject_courses",
                    "academic_subject_retakes")) {
                db.update("DELETE FROM " + table
                                + " WHERE user_id = ? AND career_code = ? AND plan_code = ?",
                        student.id(), student.career(), plan);
            }
        }

        for (var item : approved) {
            db.update("""
                    INSERT INTO academic_approved_subjects
                        (user_id, career_code, plan_code, subject_code, grade, approved_on)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, student.id(), student.career(), plan, item.subjectCode(), item.grade(),
                    item.approvedOn() == null ? null : Date.valueOf(item.approvedOn()));
        }

        for (var item : courses) {
            db.update("""
                    INSERT INTO academic_subject_courses
                        (user_id, career_code, plan_code, subject_code, state, grade, completed_on)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, student.id(), student.career(), plan, item.subjectCode(),
                    item.state(), item.grade(),
                    item.completedOn() == null ? null : Date.valueOf(item.completedOn()));
        }

        for (String code : retakes) {
            db.update("""
                    INSERT INTO academic_subject_retakes
                        (user_id, career_code, plan_code, subject_code)
                    VALUES (?, ?, ?, ?)
                    """, student.id(), student.career(), plan, code);
        }
        autoApproveCbc(student, plan);
    }

    @Transactional
    public void selectPlan(String googleId, String requestedPlan) {
        Student student = studentWithCareer(googleId);
        String plan = validPlan(student.career(), requestedPlan);

        db.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE",
                Long.class, student.id());

        Profile current = profile(student.id());
        if (current != null && student.career().equals(current.career())
                && plan.equals(current.plan())) {
            return;
        }

        boolean hasHistory = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM academic_approved_subjects
                    WHERE user_id = ? AND career_code = ? AND plan_code = ?
                    UNION ALL
                    SELECT 1 FROM academic_subject_courses
                    WHERE user_id = ? AND career_code = ? AND plan_code = ?
                    UNION ALL
                    SELECT 1 FROM academic_subject_retakes
                    WHERE user_id = ? AND career_code = ? AND plan_code = ?
                )
                """, Boolean.class,
                student.id(), student.career(), plan,
                student.id(), student.career(), plan,
                student.id(), student.career(), plan));

        saveProfile(student, plan, hasHistory);
        autoApproveCbc(student, plan);
    }

    @Transactional(readOnly = true)
    public Progress getProgress(String googleId) {
        Student student = student(googleId);
        Profile current = profile(student.id());

        if (student.career() == null || current == null
                || !student.career().equals(current.career())) {
            return new Progress(null, false, List.of(), List.of(), List.of());
        }

        String plan = current.plan();

        var approved = db.query("""
                SELECT subject_code, grade, approved_on FROM academic_approved_subjects
                WHERE user_id = ? AND career_code = ? AND plan_code = ? ORDER BY subject_code
                """, (rs, row) -> new AcademicProgressUpdate.Approved(
                rs.getString(1), rs.getObject(2) == null ? null : rs.getInt(2),
                rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate()),
                student.id(), student.career(), plan);

        var courses = db.query("""
                SELECT subject_code, state, grade, completed_on FROM academic_subject_courses
                WHERE user_id = ? AND career_code = ? AND plan_code = ? ORDER BY subject_code
                """, (rs, row) -> new AcademicProgressUpdate.Course(
                rs.getString(1), rs.getString(2),
                rs.getObject(3) == null ? null : rs.getInt(3),
                rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate()),
                student.id(), student.career(), plan);

        var retakes = db.queryForList("""
                SELECT subject_code FROM academic_subject_retakes
                WHERE user_id = ? AND career_code = ? AND plan_code = ? ORDER BY subject_code
                """, String.class, student.id(), student.career(), plan);

        return new Progress(plan, current.historyLoaded(), approved, courses, retakes);
    }

    // Si el usuario tiene cuenta fiuba es por que ya esta en la carrera -> El cbc esta aprobado
    private void autoApproveCbc(Student student, String plan) {
    db.update("""
        INSERT INTO academic_approved_subjects (user_id, career_code, plan_code, subject_code)
        SELECT ?, ?, ?, code
        FROM academic_subjects
        WHERE career_code = ? AND plan_code = ? AND is_cbc = true
        ON CONFLICT (user_id, career_code, plan_code, subject_code) DO NOTHING
        """, student.id(), student.career(), plan, student.career(), plan);
}



}
