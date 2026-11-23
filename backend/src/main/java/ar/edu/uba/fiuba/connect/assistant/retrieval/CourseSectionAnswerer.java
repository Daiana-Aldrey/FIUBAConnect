package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.assistant.routing.AcademicPlanIntent;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Responde sobre las comisiones de una materia en el período más reciente cargado:
 * quién las dicta y en qué días y horarios se cursan. La plataforma no guarda el aula de cada comisión.
 */
@Component
public class CourseSectionAnswerer {

    private static final String LATEST_PERIOD = """
            cs.academic_period_id = (
                SELECT cs2.academic_period_id FROM course_sections cs2
                JOIN academic_periods ap2 ON ap2.id = cs2.academic_period_id
                WHERE cs2.subject_id = ?
                ORDER BY ap2.year DESC, ap2.semester DESC
                LIMIT 1)
            """;

    private final JdbcTemplate jdbc;

    public CourseSectionAnswerer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param norm consulta normalizada; si no menciona una materia del plan, devuelve vacío.
     */
    public Optional<String> answer(String career, String plan, String norm) {
        Optional<PlanSubjects.Subject> subject = PlanSubjects.match(jdbc, career, plan, norm);
        if (subject.isEmpty()) {
            return Optional.empty();
        }
        String day = AcademicPlanIntent.dayOf(norm);
        if (day == null && norm != null) {
            if (norm.matches(".*\\bdomingos?\\b.*")) {
                day = "domingo";
            } else if (norm.matches(".*\\bsabados?\\b.*")) {
                day = "sabado";
            }
        }
        return AcademicPlanIntent.isProfessorQuery(norm)
                ? professors(subject.get())
                : schedules(subject.get(), day);
    }

    private Optional<String> professors(PlanSubjects.Subject subject) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT cs.course_code, sp.professor
                FROM course_sections cs
                JOIN section_professors sp ON sp.section_id = cs.id
                WHERE cs.subject_id = ?""" + " AND " + LATEST_PERIOD + """
                ORDER BY cs.course_code, sp.professor
                """, subject.id(), subject.id());

        if (rows.isEmpty()) {
            return Optional.of("No encontré docentes cargados para las comisiones de **" + subject.name()
                    + "** en el período más reciente.");
        }

        Map<String, List<String>> byCommission = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            byCommission.computeIfAbsent(String.valueOf(row.get("course_code")), k -> new ArrayList<>())
                    .add(String.valueOf(row.get("professor")));
        }

        StringBuilder answer = new StringBuilder("Docentes de **").append(subject.name())
                .append("** por comisión (período más reciente):\n\n");
        for (Map.Entry<String, List<String>> commission : byCommission.entrySet()) {
            answer.append("- **Comisión ").append(commission.getKey()).append("**: ")
                    .append(String.join(", ", commission.getValue())).append('\n');
        }
        answer.append("\nFIUBA Connect no registra en qué comisión estás inscripto, así que no puedo saber cuál es la tuya.");
        return Optional.of(answer.toString());
    }

    private Optional<String> schedules(PlanSubjects.Subject subject, String day) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT cs.course_code, ss.day_of_week, ss.start_time, ss.end_time, ss.class_type
                FROM course_sections cs
                JOIN section_schedules ss ON ss.section_id = cs.id
                WHERE cs.subject_id = ?""" + " AND " + LATEST_PERIOD + """
                ORDER BY cs.course_code, ss.start_time
                """, subject.id(), subject.id());

        Map<String, List<String>> byCommission = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String dayOfWeek = String.valueOf(row.get("day_of_week"));
            String spanishDay = translateDay(dayOfWeek);
            if (day != null && !day.equals(AcademicReranker.normalize(spanishDay))) {
                continue;
            }
            String slot = spanishDay + " " + clock(row.get("start_time")) + "–" + clock(row.get("end_time"))
                    + " · " + row.get("class_type");
            byCommission.computeIfAbsent(String.valueOf(row.get("course_code")), k -> new ArrayList<>()).add(slot);
        }

        String dayLabel = day == null ? "" : " el " + day;
        if (byCommission.isEmpty()) {
            return Optional.of("No encontré comisiones de **" + subject.name() + "**" + dayLabel
                    + " en el período más reciente cargado.");
        }

        StringBuilder answer = new StringBuilder("Comisiones de **").append(subject.name())
                .append("**").append(dayLabel).append(" (período más reciente):\n\n");
        for (Map.Entry<String, List<String>> commission : byCommission.entrySet()) {
            answer.append("- **Comisión ").append(commission.getKey()).append("**: ")
                    .append(String.join("; ", commission.getValue())).append('\n');
        }
        answer.append("\nFIUBA Connect no registra el aula de cada comisión. Podés ver los planos en **Mapa de la facultad**.");
        return Optional.of(answer.toString());
    }

    private static String translateDay(String dayOfWeek) {
        if (dayOfWeek == null) return "";
        return switch (dayOfWeek.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "MONDAY", "LUN" -> "Lunes";
            case "TUESDAY", "MAR" -> "Martes";
            case "WEDNESDAY", "MIE" -> "Miércoles";
            case "THURSDAY", "JUE" -> "Jueves";
            case "FRIDAY", "VIE" -> "Viernes";
            case "SATURDAY", "SAB" -> "Sábado";
            case "SUNDAY", "DOM" -> "Domingo";
            default -> dayOfWeek;
        };
    }

    /** "09:00:00" -> "09:00". */
    private static String clock(Object time) {
        String text = String.valueOf(time);
        return text.length() >= 5 ? text.substring(0, 5) : text;
    }
}
