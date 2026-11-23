package ar.edu.uba.fiuba.connect.assistant.retrieval;

/**
 * Plan estructurado de búsqueda generado por {@link LlmQueryPlanner} a partir de la consulta
 * e historial del estudiante (con fallback heurístico cuando no hay LLM disponible).
 */
public record QueryPlan(
        DomainIntent intent,
        String subjectQuery,
        String chairOrProfessorQuery,
        boolean isFollowUp) {

    public enum DomainIntent {
        PROFESSORSHIPS,
        REVIEWS,
        WORK_GROUPS,
        ELIGIBILITY_AND_PREREQUISITES,
        SCHEDULES,
        AGENDA,
        FORUMS_AND_MATERIALS,
        COURSE_EXCHANGES,
        PLATFORM_NAVIGATION,
        PERSONAL_NOTIFICATIONS,
        PERSONAL_CONNECTIONS,
        CAMPUS_MAP,
        OUT_OF_SCOPE
    }

    public static QueryPlan defaultPlan() {
        return new QueryPlan(DomainIntent.FORUMS_AND_MATERIALS, null, null, false);
    }
}
