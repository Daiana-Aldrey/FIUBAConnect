package ar.edu.uba.fiuba.connect.assistant.retrieval;

import java.util.List;

/**
 * Plan estructurado de búsqueda generado por {@link LlmQueryPlanner} a partir de la consulta
 * e historial del estudiante (con fallback heurístico cuando no hay LLM disponible).
 */
public record QueryPlan(
        DomainIntent intent,
        String subjectQuery,
        String chairOrProfessorQuery,
        boolean isFollowUp,
        List<DomainIntent> secondaryIntents) {

    public QueryPlan {
        secondaryIntents = secondaryIntents == null ? List.of() : List.copyOf(secondaryIntents);
    }

    public QueryPlan(DomainIntent intent, String subjectQuery, String chairOrProfessorQuery, boolean isFollowUp) {
        this(intent, subjectQuery, chairOrProfessorQuery, isFollowUp, List.of());
    }

    public boolean hasSecondaryIntent(DomainIntent candidate) {
        return secondaryIntents != null && secondaryIntents.contains(candidate);
    }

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
        PERSONAL_LIBRARY,
        CAMPUS_MAP,
        OUT_OF_SCOPE
    }

    public static QueryPlan defaultPlan() {
        return new QueryPlan(DomainIntent.FORUMS_AND_MATERIALS, null, null, false, List.of());
    }
}
