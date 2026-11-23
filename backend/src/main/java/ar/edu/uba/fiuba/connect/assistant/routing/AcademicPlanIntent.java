package ar.edu.uba.fiuba.connect.assistant.routing;

import java.util.Map;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Detecta consultas estructuradas sobre el plan de estudios. Trabaja sobre texto normalizado
 * (minúsculas, sin tildes ni signos), tal como lo devuelve {@code AcademicReranker.normalize}.
 */
public final class AcademicPlanIntent {

    private AcademicPlanIntent() {}

    private static final Map<String, Integer> ORDINALS = Map.ofEntries(
            Map.entry("primer", 1), Map.entry("primero", 1),
            Map.entry("segundo", 2),
            Map.entry("tercer", 3), Map.entry("tercero", 3),
            Map.entry("cuarto", 4),
            Map.entry("quinto", 5),
            Map.entry("sexto", 6),
            Map.entry("septimo", 7),
            Map.entry("octavo", 8),
            Map.entry("noveno", 9),
            Map.entry("decimo", 10));

    /** "tercer cuatrimestre" o numérico: "4to cuatrimestre", "4° cuatrimestre" (normalizado: "4 cuatrimestre"). */
    private static final Pattern SEMESTER = Pattern.compile(
            "\\b(?:(primer|primero|segundo|tercer|tercero|cuarto|quinto|sexto|septimo|octavo|noveno|decimo)"
                    + "|(\\d{1,2})(?:er|ro|do|to|mo|vo|no|o|a)?) cuatrimestre\\b");

    /** Palabras de calendario: si aparecen, "N cuatrimestre" habla de fechas y no del plan. */
    private static final Pattern CALENDAR = Pattern.compile(
            "\\b(inscrip\\w*|fecha\\w*|cuando|evento\\w*|parcial\\w*|examen\\w*|mesa\\w*|agenda|calendario"
                    + "|desinscrip\\w*|verano|cursada)\\b");

    private static final Pattern ENABLES = Pattern.compile("\\b(habilit\\w*|requieren)\\b");

    private static final Pattern CREDITS_LEFT = Pattern.compile(
            "\\bcredit\\w*\\b.*\\b(falt\\w*|pendient\\w*|terminar|recib\\w*)\\b"
                    + "|\\b(falt\\w*|pendient\\w*|terminar|recib\\w*)\\b.*\\bcredit\\w*\\b"
                    + "|\\bcuantos? creditos? (?:son|tiene|lleva|requiere|necesito)\\b.*\\b(?:el plan|la carrera|recib\\w*|electiv\\w*|obligatori\\w*|cbc)\\b"
                    + "|\\bcuantos? creditos? (?:del|de) (?:trabajo integrador|tesis|tif)\\b.*\\b(?:requiere|necesito|lleva)\\b");

    private static final Pattern PERSONAL_AVERAGE = Pattern.compile(
            "\\b((?:cual es|que|cuanto es|como viene|decime|mostrame|ver|calcular|calcula|calculo)?\\s*mi promedio"
                    + "|que promedio (?:tengo|llevo|me da|tengo cargado)"
                    + "|promedio (?:tengo|llevo|me da|de mis notas|general tengo)"
                    + "|cual es el promedio de mis notas)\\b");

    private static final Pattern PERSONAL_GRADES = Pattern.compile(
            "\\b((?:cuales son|que|mostrame|ver|decime|cual es)\\s+(?:mis notas|mi nota)"
                    + "|mis notas(?:\\s+(?:cargadas|aprobadas|de\\b.*))?"
                    + "|que notas? (?:tengo|saque|me saque|tuve|cargue|aprobe)"
                    + "|cual (?:es|fue) mi nota(?:\\s+(?:en|de)\\b.*)?"
                    + "|con cuanto (?:aprobe|pase|me saque en)\\b.*"
                    + "|como me fue en\\b.*)\\b");

    private static final Pattern NAV_WHERE_OR_HOW = Pattern.compile(
            "\\b(donde|en que seccion|que seccion|como (?:cargo|edito|modifico|actualizo))\\b");

    /**
     * Cuatrimestre del plan (1 a 10) si la consulta pide las materias de un cuatrimestre.
     * Acepta continuaciones como "y para el 4to cuatrimestre?", siempre que no hablen de fechas.
     */
    public static OptionalInt semesterOf(String normalizedQuery) {
        if (normalizedQuery == null) {
            return OptionalInt.empty();
        }
        Matcher matcher = SEMESTER.matcher(normalizedQuery);
        if (!matcher.find()) {
            return OptionalInt.empty();
        }
        boolean pastOrRuleContext = normalizedQuery.matches(
                ".*\\b(ano pasado|anio pasado|cursada de|aprobe la cursada|no rendi|venc\\w*|oportunidades|llamados|combinacion|trabajo \\d+|dura|duracion|semanas|colacion)\\b.*");
        if (pastOrRuleContext) {
            return OptionalInt.empty();
        }
        boolean asksDates = CALENDAR.matcher(normalizedQuery).find()
                || normalizedQuery.contains("receso");
        if (asksDates) {
            return OptionalInt.empty();
        }

        int semester = matcher.group(1) != null
                ? ORDINALS.get(matcher.group(1))
                : Integer.parseInt(matcher.group(2));
        return semester >= 1 && semester <= 10 ? OptionalInt.of(semester) : OptionalInt.empty();
    }

    /** "qué materias habilita tener aprobada X" / "qué materias requieren X". */
    public static boolean isEnabledBySubjectQuery(String normalizedQuery) {
        return normalizedQuery != null && ENABLES.matcher(normalizedQuery).find()
                && !normalizedQuery.matches(".*\\bhabilitad[oa]s?\\b.*")
                && (normalizedQuery.contains("materia") || normalizedQuery.contains("correlativ"));
    }

    /** "cuántos créditos me faltan para terminar la carrera". */
    public static boolean isRemainingCreditsQuery(String normalizedQuery) {
        return normalizedQuery != null && CREDITS_LEFT.matcher(normalizedQuery).find();
    }

    /** "¿Cuál es mi promedio?", "¿Qué promedio llevo?". Excluye preguntas de navegación ("¿Dónde veo mi promedio?"). */
    public static boolean isPersonalAverageQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || NAV_WHERE_OR_HOW.matcher(normalizedQuery).find()) {
            return false;
        }
        return PERSONAL_AVERAGE.matcher(normalizedQuery).find();
    }

    /** "¿Cuáles son mis notas?", "Mostrame mis notas de Álgebra", "¿Con cuánto aprobé Física?". */
    public static boolean isPersonalGradesQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || NAV_WHERE_OR_HOW.matcher(normalizedQuery).find()) {
            return false;
        }
        return PERSONAL_GRADES.matcher(normalizedQuery).find();
    }

    private static final Pattern PROFESSOR = Pattern.compile("\\b(profesor\\w*|docente\\w*|ayudante\\w*)\\b");

    private static final Pattern SECTION = Pattern.compile(
            "\\b(comision\\w*|aula\\w*|horario\\w*|lunes|martes|miercoles|jueves|viernes|sabado)\\b");

    private static final Pattern DAY = Pattern.compile("\\b(lunes|martes|miercoles|jueves|viernes|sabado)\\b");

    /** "¿Quién es mi profesor de Álgebra Lineal?" o "¿quiénes dictan Taller?". */
    public static boolean isProfessorQuery(String normalizedQuery) {
        return normalizedQuery != null && PROFESSOR.matcher(normalizedQuery).find();
    }

    /** "¿En qué aula es la comisión de Taller de Programación del viernes?" */
    public static boolean isSectionScheduleQuery(String normalizedQuery) {
        return normalizedQuery != null && SECTION.matcher(normalizedQuery).find();
    }

    /** Día de la semana normalizado mencionado en la consulta, o null. */
    public static String dayOf(String normalizedQuery) {
        if (normalizedQuery == null) {
            return null;
        }
        Matcher matcher = DAY.matcher(normalizedQuery);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** Nombre ordinal en español para mostrar: 3 -> "tercer", 10 -> "décimo". */
    public static String ordinalLabel(int semester) {
        String[] labels = {"", "primer", "segundo", "tercer", "cuarto", "quinto",
                "sexto", "séptimo", "octavo", "noveno", "décimo"};
        return semester >= 1 && semester < labels.length ? labels[semester] : semester + "°";
    }
}
