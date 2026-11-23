package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.academic.application.AcademicStatusService;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PlanAnswerer;
import ar.edu.uba.fiuba.connect.assistant.grounding.AssistantPrompts;
import ar.edu.uba.fiuba.connect.assistant.routing.AcademicPlanIntent;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.OptionalInt;

/**
 * Responde consultas estructuradas del plan con datos de la base, sin depender del recuperador de contenido:
 * materias pendientes de un cuatrimestre, materias que habilita aprobar otra, créditos que faltan,
 * promedio y notas personales cargadas.
 */
@Component
public class AcademicPlanAnswerer implements PlanAnswerer {

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final AcademicStatusService academicStatus;
    private final CourseSectionAnswerer sections;

    public AcademicPlanAnswerer(JdbcTemplate jdbc, UserRepository users, AcademicStatusService academicStatus,
                                CourseSectionAnswerer sections) {
        this.jdbc = jdbc;
        this.users = users;
        this.academicStatus = academicStatus;
        this.sections = sections;
    }

    private record Plan(String career, String plan) {}

    private record ApprovedGradeRow(String code, String name, Integer grade) {}

    private static final Set<String> GRADE_FILLER = Set.of(
            "cual", "cuales", "es", "son", "fue", "mi", "mis", "nota", "notas", "promedio",
            "que", "tengo", "saque", "me", "tuve", "cargue", "cargadas", "aprobadas",
            "con", "cuanto", "aprobe", "pase", "como", "en", "de", "del", "la", "el",
            "los", "las", "mostrame", "mostrar", "ver", "decime", "materia", "materias");

    private static final Set<String> ELIGIBILITY_FILLER = Set.of(
            "que", "cual", "cuales", "materia", "materias", "puedo", "puede", "cursar",
            "anotar", "anotarme", "inscribir", "inscribirme", "me", "en", "a", "para",
            "la", "el", "los", "las", "de", "del", "y", "o", "proximo", "proxima",
            "siguiente", "cuatrimestre", "cuatri", "estoy", "habilitado", "habilitada",
            "habilitadas", "habilitados", "disponibles", "conviene", "convienen",
            "queda", "quedan", "falta", "faltan", "por", "si", "ya", "ahora",
            "segun", "lo", "aprobe", "aprobadas", "aprobado", "meti", "hice", "curse",
            "hasta", "hoy", "con", "tengo", "mi", "mis", "perfil", "plan", "carrera", "este",
            "igual", "viene", "cabio", "re", "che", "bocharon", "desaprobe", "recu", "recuperatorio", "parcial", "final");

    @Override
    public Optional<String> answer(Long userId, String query) {
        String norm = AcademicReranker.normalize(query);
        if (JdbcRetrievalService.isExternalOutOfScopeQuery(norm)) {
            return Optional.empty();
        }

        OptionalInt semester = AcademicPlanIntent.semesterOf(norm);
        if (semester.isPresent()) {
            return pendingOfSemester(userId, semester.getAsInt());
        }
        if (AcademicPlanIntent.isPersonalAverageQuery(norm)) {
            return personalAverage(userId);
        }
        if (AcademicPlanIntent.isPersonalGradesQuery(norm)) {
            return personalGrades(userId, norm);
        }
        if ((AcademicPlanIntent.isProfessorQuery(norm) || AcademicPlanIntent.isSectionScheduleQuery(norm))
                && !isBlockedForSectionAnswerer(norm)) {
            Optional<Plan> plan = plan(userId);
            if (plan.isPresent()) {
                Optional<String> answer = sections.answer(plan.get().career(), plan.get().plan(), norm);
                if (answer.isPresent()) {
                    return answer;
                }
            }
        }
        if (AcademicPlanIntent.isEnabledBySubjectQuery(norm)) {
            return enabledBySubject(userId, norm);
        }
        if (AcademicPlanIntent.isRemainingCreditsQuery(norm) && !isSubjectCreditsOnlyQuery(userId, norm)) {
            return remainingCredits(userId, norm);
        }
        if (AcademicReranker.isCourseEligibilityQuery(norm)
                && !JdbcRetrievalService.isPlatformNavigationQuery(norm)
                && !JdbcRetrievalService.isPrerequisiteQuery(norm)) {
            Optional<String> subjectEligibility = specificSubjectEligibility(userId, norm);
            if (subjectEligibility.isPresent()) {
                return subjectEligibility;
            }
        }
        return Optional.empty();
    }

    private static boolean isBlockedForSectionAnswerer(String norm) {
        if (JdbcRetrievalService.hasExplicitReviewWords(norm)
                || JdbcRetrievalService.isCommissionExchangeQuery(norm)
                || JdbcRetrievalService.isWorkGroupIntentQuery(norm)
                || JdbcRetrievalService.isExamMaterialQuery(norm)
                || JdbcRetrievalService.isPlatformNavigationQuery(norm)
                || JdbcRetrievalService.isCalendarIntentQuery(norm)
                || norm.matches(".*\\b(catedra\\w*|modalidad|sede|turno|promocion\\w*|apuntes?|resumen\\w*|guia\\w*|trabajo practico|rinde|rindo|rindan)\\b.*")) {
            return true;
        }
        // Solo intercepta horarios puntuales cuando preguntan por el aula o por "mi profesor/docente".
        if (AcademicPlanIntent.isProfessorQuery(norm)) {
            return !norm.matches(".*\\b(mi|mis)\\b.*");
        }
        return !norm.contains("aula");
    }

    @Override
    public Optional<String> subjectCodeIn(Long userId, String query) {
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.empty();
        }
        return PlanSubjects.match(jdbc, plan.get().career(), plan.get().plan(), AcademicReranker.normalize(query))
                .map(PlanSubjects.Subject::code);
    }

    private Optional<Plan> plan(Long userId) {
        return jdbc.query("""
                SELECT career_code, plan_code FROM academic_profiles
                WHERE user_id = ? AND career_code IS NOT NULL AND plan_code IS NOT NULL
                """, (rs, i) -> new Plan(rs.getString(1), rs.getString(2)), userId)
                .stream().findFirst();
    }

    private Optional<String> pendingOfSemester(Long userId, int semester) {
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.of(AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER);
        }
        String label = AcademicPlanIntent.ordinalLabel(semester);

        List<String> pending = jdbc.queryForList("""
                SELECT s.name FROM academic_subjects s
                WHERE s.career_code = ? AND s.plan_code = ? AND s.plan_semester = ?
                  AND NOT EXISTS (
                      SELECT 1 FROM academic_approved_subjects a
                      WHERE a.user_id = ? AND a.career_code = s.career_code
                        AND a.plan_code = s.plan_code AND a.subject_code = s.code)
                ORDER BY s.name
                """, String.class, plan.get().career(), plan.get().plan(), semester, userId);

        if (pending.isEmpty()) {
            return Optional.of("No te quedan materias obligatorias pendientes del **" + label
                    + " cuatrimestre** en tu plan (o ya las tenés aprobadas).");
        }
        StringBuilder answer = new StringBuilder("Te faltan **").append(pending.size())
                .append(pending.size() == 1 ? "** materia obligatoria" : "** materias obligatorias")
                .append(" del **").append(label).append(" cuatrimestre**:\n\n");
        for (String name : pending) {
            answer.append("- ").append(name).append('\n');
        }
        return Optional.of(answer.toString());
    }

    private Optional<String> enabledBySubject(Long userId, String norm) {
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.of(AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER);
        }
        Optional<PlanSubjects.Subject> subject = PlanSubjects.match(
                jdbc, plan.get().career(), plan.get().plan(), norm);
        if (subject.isPresent()) {
            return enabledBy(plan.get(), subject.get());
        }
        return clarifySubject(plan.get(), norm);
    }

    /** Materias que tienen a {@code subject} como correlativa directa. */
    private Optional<String> enabledBy(Plan plan, PlanSubjects.Subject subject) {
        String subjectName = subject.name();
        String subjectCode = subject.code();

        List<String> enabled = jdbc.queryForList("""
                SELECT s.name FROM academic_prerequisites pr
                JOIN academic_subjects s ON s.career_code = pr.career_code
                  AND s.plan_code = pr.plan_code AND s.code = pr.subject_code
                WHERE pr.career_code = ? AND pr.plan_code = ? AND pr.required_code = ?
                ORDER BY s.name
                """, String.class, plan.career(), plan.plan(), subjectCode);

        if (enabled.isEmpty()) {
            return Optional.of("No encontré materias del plan que tengan **" + subjectName
                    + "** como correlativa directa.");
        }
        StringBuilder answer = new StringBuilder("Tener aprobada **").append(subjectName)
                .append("** habilita, como correlativa directa, para cursar:\n\n");
        for (String name : enabled) {
            answer.append("- ").append(name).append('\n');
        }
        return Optional.of(answer.toString());
    }

    /** Palabras de la pregunta que no forman parte del nombre de la materia. */
    private static final Set<String> SUBJECT_FILLER = Set.of(
            "que", "cual", "cuales", "materia", "materias", "habilita", "habilitan", "habilitas", "tener",
            "tengo", "aprobada", "aprobadas", "aprobado", "aprobados", "aprobar", "requiere", "requieren",
            "requiero", "para", "de", "del", "la", "el", "los", "las", "una", "un", "como", "correlativa",
            "correlativas", "me", "si", "y", "o", "a", "en", "por", "es", "cursar", "necesito");

    /**
     * Nombre incompleto ("Análisis Matemático"): si coincide con una sola materia responde por ella;
     * si coincide con varias pide que elija; si no coincide con ninguna, lo dice.
     */
    private Optional<String> clarifySubject(Plan plan, String norm) {
        List<String> tokens = Arrays.stream(norm.split(" "))
                .filter(t -> !t.isBlank() && !SUBJECT_FILLER.contains(t))
                .toList();

        List<PlanSubjects.Subject> matches = tokens.isEmpty()
                ? List.of()
                : PlanSubjects.all(jdbc, plan.career(), plan.plan()).stream()
                        .filter(s -> Arrays.asList(AcademicReranker.normalize(s.name()).split(" "))
                                .containsAll(tokens))
                        .sorted(Comparator.comparing(PlanSubjects.Subject::name))
                        .toList();

        if (matches.size() == 1) {
            return enabledBy(plan, matches.get(0));
        }
        if (matches.isEmpty()) {
            return Optional.of("No encontré una materia del plan con ese nombre. Indicá el nombre completo, "
                    + "por ejemplo **Análisis Matemático II**.");
        }
        StringBuilder answer = new StringBuilder("Hay varias materias que coinciden. ¿Cuál querés consultar?\n\n");
        for (PlanSubjects.Subject subject : matches) {
            answer.append("- ").append(subject.name()).append('\n');
        }
        return Optional.of(answer.toString());
    }

    private boolean isSubjectCreditsOnlyQuery(Long userId, String norm) {
        if (norm == null || !norm.contains("credito")) {
            return false;
        }
        if (norm.matches(".*\\b(me faltan|me quedan|falt\\w*|pendient\\w*|terminar|recib\\w*|tengo|llevo|acumul\\w*|aprob\\w*)\\b.*")) {
            return false;
        }
        if (norm.matches(".*\\b(electiv\\w*|obligatori\\w*|cbc)\\b.*")
                && norm.matches(".*\\b(plan|carrera|requiere)\\b.*")) {
            return false;
        }
        Optional<Plan> plan = plan(userId);
        return plan.isPresent()
                && PlanSubjects.match(jdbc, plan.get().career(), plan.get().plan(), norm).isPresent();
    }

    private Optional<String> remainingCredits(Long userId, String norm) {
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.of(AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER);
        }
        String googleId = users.findById(userId).map(u -> u.getGoogleId()).orElse(null);
        if (googleId == null) {
            return Optional.empty();
        }
        var progress = academicStatus.getStatus(googleId).creditProgress();
        if (progress == null) {
            return Optional.empty();
        }
        String targetCategory = null;
        if (norm.matches(".*\\b(electiv\\w*|optativ\\w*)\\b.*")) {
            targetCategory = "Materias Electivas";
        } else if (norm.matches(".*\\bobligatori\\w*\\b.*")) {
            targetCategory = "Materias Obligatorias";
        } else if (norm.matches(".*\\b(tesis|trabajo integrador|tif)\\b.*")) {
            targetCategory = "Trabajo Integrador Final";
        } else if (norm.contains("cbc")) {
            targetCategory = "CBC";
        }
        if (targetCategory != null) {
            String catName = targetCategory;
            var cat = progress.categories().stream()
                    .filter(c -> catName.equalsIgnoreCase(c.category()))
                    .findFirst();
            if (cat.isEmpty()) {
                return Optional.empty();
            }
            int missing = Math.max(0, cat.get().requiredCredits() - cat.get().countedCredits());
            return Optional.of("Para **" + cat.get().category() + "**, tu plan requiere **"
                    + cat.get().requiredCredits() + "** créditos y llevás **" + cat.get().countedCredits()
                    + "** (te faltan **" + missing + "**).\n\n"
                    + "Podés ver el detalle por categoría en **Situación académica**.");
        }
        return Optional.of("Llevás **" + progress.countedCredits() + "** de **" + progress.requiredCredits()
                + "** créditos del plan. Te faltan **" + progress.remainingCredits() + "** créditos para completarlo.\n\n"
                + "Podés ver el detalle por categoría en **Situación académica**.");
    }

    private List<ApprovedGradeRow> fetchApprovedGrades(Long userId, Plan plan) {
        return jdbc.query("""
                SELECT s.code, s.name, a.grade
                FROM academic_approved_subjects a
                JOIN academic_subjects s
                  ON s.career_code = a.career_code AND s.plan_code = a.plan_code AND s.code = a.subject_code
                WHERE a.user_id = ? AND a.career_code = ? AND a.plan_code = ?
                ORDER BY s.name
                """,
                (rs, i) -> new ApprovedGradeRow(
                        rs.getString("code"),
                        rs.getString("name"),
                        rs.getObject("grade", Integer.class)),
                userId, plan.career(), plan.plan());
    }

    private Optional<String> personalAverage(Long userId) {
        if (userId == null) {
            return Optional.empty();
        }
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.of(AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER);
        }
        List<ApprovedGradeRow> rows = fetchApprovedGrades(userId, plan.get());
        if (rows.isEmpty()) {
            return Optional.of("Todavía no tenés materias aprobadas ni notas cargadas en **Situación Académica**, así que no puedo calcular tu promedio.\n\n"
                    + "Podés cargar tus materias aprobadas y notas en esa sección para verlo automáticamente.");
        }
        List<ApprovedGradeRow> graded = rows.stream().filter(r -> r.grade() != null).toList();
        if (graded.isEmpty()) {
            return Optional.of("Tenés **" + rows.size() + "** "
                    + (rows.size() == 1 ? "materia aprobada" : "materias aprobadas")
                    + " en **Situación Académica**, pero ninguna tiene nota cargada.\n\n"
                    + "Cargá tus notas en esa sección para calcular tu promedio.");
        }
        double avg = graded.stream().mapToInt(ApprovedGradeRow::grade).average().orElse(0.0);
        String formatted = String.format(Locale.forLanguageTag("es-AR"), "%.2f", avg);
        int ungraded = rows.size() - graded.size();
        StringBuilder sb = new StringBuilder();
        sb.append("Tu promedio de notas cargadas es **").append(formatted).append("** (calculado sobre **")
                .append(graded.size()).append("** ")
                .append(graded.size() == 1 ? "materia aprobada con nota" : "materias aprobadas con nota")
                .append(").");
        if (ungraded > 0) {
            sb.append("\n\nAdemás tenés **").append(ungraded).append("** ")
                    .append(ungraded == 1 ? "materia aprobada" : "materias aprobadas")
                    .append(" sin nota cargada (como materias del CBC o aprobadas sin calificación), que no entran en el cálculo.");
        }
        sb.append("\n\nPodés ver o actualizar tus notas en **Situación académica**.");
        return Optional.of(sb.toString());
    }

    private Optional<String> personalGrades(Long userId, String norm) {
        if (userId == null) {
            return Optional.empty();
        }
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.of(AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER);
        }
        List<ApprovedGradeRow> approvedRows = fetchApprovedGrades(userId, plan.get());

        // Si consulta por una materia puntual ("Mostrame mis notas de Álgebra", "¿Qué nota me saqué en AM II?")
        Optional<PlanSubjects.Subject> exactSubject = PlanSubjects.match(jdbc, plan.get().career(), plan.get().plan(), norm);
        List<String> subjectTokens = Arrays.stream(norm.split("\\s+"))
                .filter(t -> !t.isBlank() && !GRADE_FILLER.contains(t))
                .toList();

        List<PlanSubjects.Subject> targetSubjects;
        if (exactSubject.isPresent()) {
            targetSubjects = List.of(exactSubject.get());
        } else if (!subjectTokens.isEmpty()) {
            targetSubjects = PlanSubjects.all(jdbc, plan.get().career(), plan.get().plan()).stream()
                    .filter(s -> {
                        String normName = AcademicReranker.normalize(s.name());
                        List<String> nameTokens = Arrays.asList(normName.split("\\s+"));
                        return nameTokens.containsAll(subjectTokens);
                    })
                    .sorted(Comparator.comparing(PlanSubjects.Subject::name))
                    .toList();
            if (targetSubjects.isEmpty()) {
                return Optional.of("No encontré una materia de tu plan que coincida con esa consulta en **Situación Académica**.\n\n"
                        + "Podés revisar todas tus materias y notas cargadas en **Situación académica**.");
            }
        } else {
            targetSubjects = List.of();
        }

        if (!targetSubjects.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (PlanSubjects.Subject subject : targetSubjects) {
                Optional<ApprovedGradeRow> approvedMatch = approvedRows.stream()
                        .filter(r -> r.code().equals(subject.code()))
                        .findFirst();
                if (approvedMatch.isPresent()) {
                    Integer grade = approvedMatch.get().grade();
                    if (grade != null) {
                        sb.append("- **").append(subject.name()).append("**: aprobada con nota **").append(grade).append("**.\n");
                    } else {
                        sb.append("- **").append(subject.name()).append("**: figura como aprobada, pero sin nota cargada.\n");
                    }
                    continue;
                }
                List<String> courseStates = jdbc.query(
                        "SELECT state, grade FROM academic_subject_courses "
                                + "WHERE user_id = ? AND career_code = ? AND plan_code = ? AND subject_code = ?",
                        (rs, i) -> {
                            String state = rs.getString("state");
                            Integer grade = rs.getObject("grade", Integer.class);
                            if ("COMPLETED".equals(state)) {
                                return grade != null
                                        ? "cursada aprobada con nota **" + grade + "** (sin final aprobado cargado)"
                                        : "cursada aprobada sin nota cargada (sin final aprobado)";
                            }
                            return "actualmente en curso";
                        },
                        userId, plan.get().career(), plan.get().plan(), subject.code());
                if (!courseStates.isEmpty()) {
                    sb.append("- **").append(subject.name()).append("**: ").append(courseStates.get(0)).append(".\n");
                } else {
                    sb.append("- **").append(subject.name()).append("**: no tiene nota ni aprobación registrada en **Situación Académica**.\n");
                }
            }
            sb.append("\nPodés ver o cargar tus notas en **Situación académica**.");
            return Optional.of(sb.toString());
        }

        // Consulta general de todas sus notas ("¿Cuáles son mis notas?", "Mostrame mis notas")
        List<ApprovedGradeRow> graded = approvedRows.stream().filter(r -> r.grade() != null).toList();
        if (graded.isEmpty()) {
            if (approvedRows.isEmpty()) {
                return Optional.of("Todavía no tenés materias aprobadas ni notas cargadas en **Situación Académica**.\n\n"
                        + "Podés cargarlas en esa sección para consultarlas y calcular tu promedio.");
            }
            return Optional.of("Tenés **" + approvedRows.size() + "** "
                    + (approvedRows.size() == 1 ? "materia aprobada" : "materias aprobadas")
                    + " en **Situación Académica**, pero ninguna tiene nota cargada todavía.\n\n"
                    + "Cargá tus notas en esa sección para consultarlas desde acá.");
        }

        double avg = graded.stream().mapToInt(ApprovedGradeRow::grade).average().orElse(0.0);
        String formattedAvg = String.format(Locale.forLanguageTag("es-AR"), "%.2f", avg);
        StringBuilder sb = new StringBuilder("Tus notas cargadas en **Situación Académica** (promedio **")
                .append(formattedAvg).append("**):\n\n");
        for (ApprovedGradeRow row : graded) {
            sb.append("- **").append(row.name()).append("**: **").append(row.grade()).append("**\n");
        }
        int ungraded = approvedRows.size() - graded.size();
        if (ungraded > 0) {
            sb.append("\nAdemás tenés **").append(ungraded).append("** ")
                    .append(ungraded == 1 ? "materia aprobada" : "materias aprobadas")
                    .append(" sin nota cargada.");
        }
        sb.append("\nPodés ver o actualizar el detalle en **Situación académica**.");
        return Optional.of(sb.toString());
    }

    private static String extractTargetEligibilityClause(String norm) {
        if (norm == null || norm.isBlank()) {
            return norm;
        }
        var matcher = java.util.regex.Pattern.compile(
                "\\b(?:quiero cursar|puedo cursar|puede cursar|(?:me )?habilitad?[oa]?s? para(?: cursar)?|(?:me )?puedo anotar(?:me)? (?:en|a)|anotarme (?:en|a)|(?:me )?puedo inscribir(?:me)? (?:en|a)|inscribirme (?:en|a))\\s+(.+)$")
                .matcher(norm);
        if (matcher.find()) {
            String afterVerb = matcher.group(1).trim()
                    .replaceAll("\\b(?:ya |tengo |teniendo |habiendo |luego de |despues de |pero |aunque |porque |si |el (?:proximo|siguiente|cuatri|cuatrimestre) |este |igual |o me ).*$", "")
                    .replaceAll("\\s+\\bcon\\s+.+\\baprobad[oa]s?\\b.*$", "")
                    .trim();
            if (!afterVerb.isBlank()) {
                return afterVerb;
            }
        }
        return norm;
    }

    private Optional<String> specificSubjectEligibility(Long userId, String norm) {
        String targetScope = extractTargetEligibilityClause(norm);
        List<String> subjectTokens = Arrays.stream(targetScope.split("\\s+"))
                .filter(t -> !t.isBlank() && !ELIGIBILITY_FILLER.contains(t))
                .toList();
        if (subjectTokens.isEmpty()) {
            return Optional.empty();
        }
        Optional<Plan> plan = plan(userId);
        if (plan.isEmpty()) {
            return Optional.of(AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER);
        }

        Optional<PlanSubjects.Subject> exact = PlanSubjects.match(jdbc, plan.get().career(), plan.get().plan(), targetScope);
        List<PlanSubjects.Subject> matches;
        if (exact.isPresent()) {
            matches = List.of(exact.get());
        } else {
            matches = PlanSubjects.all(jdbc, plan.get().career(), plan.get().plan()).stream()
                    .filter(s -> Arrays.asList(AcademicReranker.normalize(s.name()).split("\\s+"))
                            .containsAll(subjectTokens))
                    .sorted(Comparator.comparing(PlanSubjects.Subject::name))
                    .toList();
        }

        if (matches.isEmpty()) {
            if (subjectTokens.size() > 3) {
                // Consulta general y larga (no es un nombre de materia): que la resuelva la elegibilidad general.
                return Optional.empty();
            }
            return Optional.of("No encontré una materia de tu plan que coincida con esa consulta en **Situación Académica**.\n\n"
                    + "Podés revisar todas las materias del plan y sus correlativas en **Situación académica**.");
        }
        if (matches.size() > 1) {
            StringBuilder clarify = new StringBuilder("Hay varias materias que coinciden. ¿Cuál querés consultar?\n\n");
            for (PlanSubjects.Subject s : matches) {
                clarify.append("- ").append(s.name()).append('\n');
            }
            return Optional.of(clarify.toString());
        }

        PlanSubjects.Subject target = matches.get(0);
        String googleId = users.findById(userId).map(u -> u.getGoogleId()).orElse(null);
        if (googleId == null) {
            return Optional.empty();
        }
        var summary = academicStatus.getStatus(googleId);
        var status = summary.subjects().stream()
                .filter(s -> s.code().equals(target.code()))
                .findFirst()
                .orElse(null);
        if (status == null) {
            return Optional.empty();
        }
        if (status.approved()) {
            return Optional.of("Ya tenés aprobada **" + status.name() + "** (`" + status.code() + "`) en tu **Situación Académica**.");
        }
        List<String> courseStates = jdbc.queryForList(
                "SELECT state FROM academic_subject_courses WHERE user_id = ? AND career_code = ? AND plan_code = ? AND subject_code = ?",
                String.class, userId, plan.get().career(), plan.get().plan(), status.code());
        if (courseStates.contains("IN_PROGRESS")) {
            return Optional.of("Actualmente ya tenés **" + status.name() + "** (`" + status.code() + "`) registrada **en curso** en tu **Situación Académica**.");
        }
        if (courseStates.contains("COMPLETED")) {
            return Optional.of("Ya tenés la cursada aprobada de **" + status.name() + "** (`" + status.code() + "`) en tu **Situación Académica** (pendiente de final).");
        }
        if (status.eligible()) {
            return Optional.of("Sí, según tu **Situación Académica** estás habilitado para cursar **"
                    + status.name() + "** (`" + status.code() + "`) porque cumplís con sus correlativas y requisitos.");
        }
        StringBuilder blocked = new StringBuilder("Todavía no estás habilitado para cursar **")
                .append(status.name()).append("** (`").append(status.code()).append("`) según tu **Situación Académica**");
        if (status.blockingReasons() != null && !status.blockingReasons().isEmpty()) {
            blocked.append(":\n\n");
            for (String reason : status.blockingReasons()) {
                blocked.append("- ").append(reason).append('\n');
            }
        } else {
            blocked.append('.');
        }
        return Optional.of(blocked.toString());
    }
}
