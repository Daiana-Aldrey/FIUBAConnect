package ar.edu.uba.fiuba.connect.assistant.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Set;

/**
 * HU 28 - Asistente académico. Contratos compartidos entre backend y frontend
 * (espejo TypeScript en frontend/src/types/assistant.ts). Serialización JSON en camelCase.
 *
 * <p>Fuentes de contenido real de FIUBA Connect:
 * <ul>
 *   <li>{@link SourceType#POST}: consultas del foro (posts.type = 'QUESTION') → /foros/p/{postId}</li>
 *   <li>{@link SourceType#MATERIAL}: materiales del foro (posts.type = 'MATERIAL', material_kind) → /foros/p/{postId}</li>
 *   <li>{@link SourceType#SUBJECT}: materias (forum_subjects / academic_subjects) → /foros/m/{subjectCode}</li>
 *   <li>{@link SourceType#RESOURCE}: recursos académicos (cátedras → /foros/c/{id}, eventos del calendario
 *       académico → /agenda, grupos de trabajo → /conexiones/grupos-de-trabajo)</li>
 * </ul>
 */
public final class AssistantDtos {

    private AssistantDtos() {}

    /** Límite de historial conversacional considerado (CA 1). */
    public static final int MAX_HISTORY_MESSAGES = 6;
    public static final int MAX_QUERY_LENGTH = 500;
    public static final int MAX_HISTORY_MESSAGE_LENGTH = 12000;

    // ------------------------------------------------------------------ enums

    public enum SourceType { SUBJECT, MATERIAL, POST, RESOURCE }

    /** Subtipo de RESOURCE; determina la ruta. Null para los demás SourceType. */
    public enum ResourceKind { PROFESSORSHIP, ACADEMIC_EVENT, WORK_GROUP, REVIEW, COURSE_EXCHANGE, ACADEMIC_STATUS, NOTIFICATION, CONNECTION, CAMPUS_MAP, LIBRARY_ITEM }

    public enum ChatRole { USER, ASSISTANT }

    /** Funcionalidades reales de FIUBA Connect a las que el asistente puede derivar (CA 6). */
    public enum PlatformActionType {
        UPLOAD_MATERIAL,        // /foros/m/{subjectCode} o /foros
        ASK_QUESTION,           // /foros/m/{subjectCode} o /foros (crear publicación/consulta)
        BROWSE_FORUMS,          // /foros
        FIND_WORK_GROUP,        // /conexiones/grupos-de-trabajo
        VIEW_ACADEMIC_STATUS,   // /situacion-academica (materias aprobadas, correlativas)
        PLAN_SCHEDULE,          // /planificador
        VIEW_AGENDA,            // /agenda
        COMMISSION_EXCHANGE,    // /conexiones/cambio-comision
        VIEW_REVIEWS,           // /vida-universitaria/reviews
        VIEW_CONNECTIONS,       // /conexiones
        VIEW_NOTIFICATIONS,     // /notificaciones
        EDIT_PROFILE,           // /perfil/datos-personales
        VIEW_CAMPUS_MAP,        // /vida-universitaria/mapa
        VIEW_PROFILE,           // /perfil/{userId} (perfil público de un estudiante)
        VIEW_LIBRARY,           // /biblioteca (Mi biblioteca personal)
        VIEW_ACTIVITY,          // /actividad (Mi actividad / historial)
        VIEW_CHAT               // /conexiones/chat (Mensajes privados)
    }

    // ---------------------------------------------------------------- records

    /** Materia del plan que el estudiante tiene habilitada para cursar según correlativas, créditos y CBC. */
    public record EligibleSubject(
            String code,       // código en academic_subjects
            String name,       // nombre de la materia
            String forumCode   // código en forum_subjects (vía forum_subject_codes), o null si no tiene foro
    ) {
        public EligibleSubject(String code, String name) {
            this(code, name, code);
        }
    }

    /**
     * Contexto académico del estudiante autenticado (CA 4). Nunca null: si el perfil está incompleto
     * se usa {@link #empty(Long)} y {@code complete == false}.
     * Los códigos son de academic_subjects (plan); la correspondencia con foros es forum_subject_codes.
     */
    public record AcademicContext(
            Long userId,
            String careerCode,
            String careerName,
            String planCode,
            Set<String> materiasCursando,     // academic_subject_courses.state = 'IN_PROGRESS'
            Set<String> materiasAprobadas,    // academic_approved_subjects
            Set<String> forumSubjectsCursando, // forum_subject_codes mapeados desde materiasCursando
            List<EligibleSubject> materiasHabilitadas,
            boolean complete,
            int creditosAprobados) {

        public AcademicContext(
                Long userId,
                String careerCode,
                String careerName,
                String planCode,
                Set<String> materiasCursando,
                Set<String> materiasAprobadas,
                Set<String> forumSubjectsCursando,
                List<EligibleSubject> materiasHabilitadas,
                boolean complete) {
            this(userId, careerCode, careerName, planCode,
                    materiasCursando, materiasAprobadas, forumSubjectsCursando, materiasHabilitadas, complete, 0);
        }

        public AcademicContext(
                Long userId,
                String careerCode,
                String careerName,
                String planCode,
                Set<String> materiasCursando,
                Set<String> materiasAprobadas,
                Set<String> forumSubjectsCursando,
                boolean complete) {
            this(userId, careerCode, careerName, planCode,
                    materiasCursando, materiasAprobadas, forumSubjectsCursando, List.of(), complete, 0);
        }

        public static AcademicContext empty(Long userId) {
            return new AcademicContext(userId, null, null, null, Set.of(), Set.of(), Set.of(), List.of(), false, 0);
        }

        public boolean hasCurrentCourses() {
            return materiasCursando != null && !materiasCursando.isEmpty();
        }

        public boolean hasEligibleSubjects() {
            return materiasHabilitadas != null && !materiasHabilitadas.isEmpty();
        }
    }

    /** Fuente citada en la respuesta (CA 3). {@code route} siempre es una ruta interna real del frontend. */
    public record AssistantSource(
            String id,               // id real (postId, subjectCode, professorshipId, eventId, workGroupId)
            SourceType type,
            ResourceKind resourceKind, // solo para RESOURCE
            String title,
            String snippet,
            String route,
            double relevanceScore,   // 0..1 tras re-ranking
            String subjectCode,      // forum subject code, si aplica
            String subjectName,
            String badge,            // etiqueta corta, ej. "Apunte", "Ejercicio resuelto", "Cátedra"
            boolean boostedByAcademicContext) {}

    public record PlatformAction(
            String label,
            String description,
            String route,
            PlatformActionType actionType) {}

    public record ChatMessage(
            @NotNull ChatRole role,
            @NotBlank @Size(max = MAX_HISTORY_MESSAGE_LENGTH) String content) {}

    public record AssistantQueryRequest(
            @NotBlank @Size(max = MAX_QUERY_LENGTH) String query,
            @Valid @Size(max = 20) List<ChatMessage> history) {}

    public record AssistantQueryResponse(
            String answer,                 // Markdown simple
            boolean hasSufficientContext,
            List<AssistantSource> sources,
            List<PlatformAction> suggestedActions,
            boolean appliedAcademicBoost,
            boolean academicProfileComplete,
            boolean emptyResultConfirmed) {

        public AssistantQueryResponse(
                String answer,
                boolean hasSufficientContext,
                List<AssistantSource> sources,
                List<PlatformAction> suggestedActions,
                boolean appliedAcademicBoost,
                boolean academicProfileComplete) {
            this(answer, hasSufficientContext, sources, suggestedActions,
                    appliedAcademicBoost, academicProfileComplete, false);
        }
    }

    /** Resultado de la capa de retrieval (Agente 1) consumido por AssistantService (Agente 2). */
    public record RetrievalResult(
            List<AssistantSource> sources,  // ordenadas por relevanceScore desc, ya filtradas por umbral
            boolean hasSufficientContext,
            boolean appliedAcademicBoost,
            String resolvedSubjectName) {

        public RetrievalResult(
                List<AssistantSource> sources,
                boolean hasSufficientContext,
                boolean appliedAcademicBoost) {
            this(sources, hasSufficientContext, appliedAcademicBoost, null);
        }

        public boolean hasResolvedSubjectName() {
            return resolvedSubjectName != null && !resolvedSubjectName.isBlank();
        }
    }
}
