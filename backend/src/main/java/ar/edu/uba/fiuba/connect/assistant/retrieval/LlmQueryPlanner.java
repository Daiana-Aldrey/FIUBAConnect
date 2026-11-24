package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.LlmProvider;
import ar.edu.uba.fiuba.connect.assistant.retrieval.QueryPlan.DomainIntent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Planificador semántico de consultas para el asistente académico (HU 28).
 * Si hay un {@link LlmProvider} disponible (p. ej. Gemini), traduce la pregunta y el historial
 * a un {@link QueryPlan} JSON estructurado; ante ausencia de credenciales o error de parseo,
 * degrada al planificador heurístico determinístico.
 */
@Component
public class LlmQueryPlanner {

    private static final Logger log = LoggerFactory.getLogger(LlmQueryPlanner.class);
    private static final int PLANNER_HISTORY_TURNS = 4;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    static final String PLANNER_SYSTEM_PROMPT = """
            Sos un planificador de búsqueda para FIUBA Connect. Tu única tarea es clasificar la consulta del estudiante
            y devolver EXCLUSIVAMENTE un JSON válido (sin markdown, sin texto extra) con esta estructura exacta:
            {
              "intent": "PROFESSORSHIPS | REVIEWS | WORK_GROUPS | ELIGIBILITY_AND_PREREQUISITES | SCHEDULES | AGENDA | FORUMS_AND_MATERIALS | COURSE_EXCHANGES | PLATFORM_NAVIGATION | PERSONAL_NOTIFICATIONS | PERSONAL_CONNECTIONS | CAMPUS_MAP | OUT_OF_SCOPE",
              "subjectQuery": "nombre o código de la materia mencionada o heredada del historial, o null",
              "chairOrProfessorQuery": "apellido/nombre de cátedra o docente mencionado o heredado, o null",
              "isFollowUp": true o false
            }

            Criterios de intent:
            - PROFESSORSHIPS: listado de cátedras, cursos o comisiones disponibles de una materia ("qué cátedras hay", "qué cursos tiene", "quién da X") sin pedir horarios, modalidad ni opiniones.
            - SCHEDULES: horarios, días, turnos (mañana/tarde/noche), sedes, modalidad (virtual/presencial) o consultas combinadas de cursada (ej. horarios + puntaje).
            - REVIEWS: reseñas, opiniones, puntaje, calificación de la comunidad, qué dicen o recomiendan de un docente o cátedra.
            - WORK_GROUPS: grupos de trabajo, TP, buscar compañeros o integrantes.
            - COURSE_EXCHANGES: cambio de comisión, cambio de curso, permuta o intercambio de horario/comisión entre estudiantes.
            - ELIGIBILITY_AND_PREREQUISITES: qué materias puedo cursar, habilitadas, correlativas, requisitos previos, créditos aprobados, materias aprobadas, materias en curso o avance académico.
            - AGENDA: fechas académicas, inscripciones, calendario, eventos, agenda personal, oportunidades, charlas, talleres, actividades, pasantías o becas.
            - PERSONAL_NOTIFICATIONS: estado personal en tiempo real de notificaciones no leídas o materias/cátedras seguidas por el usuario ("¿Cuántas notificaciones sin leer tengo?", "¿Qué materias sigo?").
            - PERSONAL_CONNECTIONS: estado personal en tiempo real de solicitudes de conexión pendientes o conexiones del usuario ("¿Tengo solicitudes de conexión pendientes?", "¿Cuántas conexiones tengo?").
            - CAMPUS_MAP: ubicación de aulas, laboratorios, gabinetes, biblioteca, comedor, baños, departamentos, salones o pisos dentro del edificio de la facultad (Sede Paseo Colón), ej. "¿Dónde queda el aula 201?", "¿En qué piso está el aula E3?", "¿Dónde quedan las aulas L?".
            - FORUMS_AND_MATERIALS: apuntes, parciales, finales resueltos, resúmenes, guías de ejercicios o dudas/consultas académicas del foro sobre una materia o tema de estudio.
            - PLATFORM_NAVIGATION: preguntas sobre dónde o en qué sección de FIUBA Connect realizar acciones propias de la plataforma (ej. "¿Dónde puedo planificar mi cursada?", "¿Dónde veo mi situación académica?", "¿Dónde subo apuntes o consulto en el foro?", "¿Dónde dejo reviews?", "¿Dónde veo la agenda o las oportunidades/talleres?", "¿Dónde configuro mis notificaciones o sigo materias?", "¿Dónde veo mis conexiones o solicitudes?", "¿Dónde edito mi perfil, carrera, avatar o redes sociales?").
            - OUT_OF_SCOPE: saludos/charla casual ("hola", "gracias", "¿qué podés hacer?"), preguntas externas a la plataforma (clima, deportes, SIU Guaraní, trámites administrativos externos), o consultas sobre datos personales/privados no consultables en el buscador de foros ("¿Cuál es mi padrón?", "¿Qué finales debo?", "¿En qué comisión estoy inscripto?", "¿Tengo mensajes sin leer?"). NUNCA clasifiques preguntas personales de este tipo como FORUMS_AND_MATERIALS.

            Si la pregunta actual es elíptica o repregunta sin nombrar materia ni cátedra (ej. "¿Qué modalidad tiene?", "¿Y horarios?", "¿Qué sede tiene?", "¿Hay parciales resueltos?", "¿Y de esa materia?") y la conversación previa venía tratando una materia o cátedra,
            marcá "isFollowUp": true y completá "subjectQuery" y/o "chairOrProfessorQuery" heredándolos del historial.
            Si la pregunta actual es independiente (ej. "¿Hay grupos de trabajo?" o "¿Cuáles son los próximos eventos?" sin referencia al turno anterior), marcá "isFollowUp": false y dejá null lo que no corresponda.
            """;

    private final LlmProvider llmProvider;

    public LlmQueryPlanner() {
        this(null);
    }

    @Autowired
    public LlmQueryPlanner(@Autowired(required = false) LlmProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    public QueryPlan plan(String query, List<ChatMessage> history, AcademicContext context) {
        if (query == null || query.isBlank()) {
            return QueryPlan.defaultPlan();
        }
        QueryPlan heuristic = planHeuristic(query, history);
        if (llmProvider != null && llmProvider.isAvailable() && shouldUseLlmPlanner(query, heuristic)) {
            Optional<QueryPlan> llmPlan = planWithLlm(query, history, context);
            if (llmPlan.isPresent()) {
                return llmPlan.get();
            }
        }
        return heuristic;
    }

    /**
     * Ahorra llamadas al LLM en consultas claras resueltas por heurística (navegación, horarios, reviews,
     * grupos, permutas, agenda, estado personal, elegibilidad/créditos o exámenes/apuntes claros);
     * delega a Gemini solo en consultas muy ambiguas o de seguimiento/elípticas.
     */
    static boolean shouldUseLlmPlanner(String query, QueryPlan heuristic) {
        if (heuristic == null) return true;
        if (heuristic.isFollowUp()) return true;
        if (heuristic.intent() == DomainIntent.OUT_OF_SCOPE) return false;
        if (heuristic.intent() == DomainIntent.FORUMS_AND_MATERIALS) {
            return !JdbcRetrievalService.isClearMaterialSearchQuery(AcademicReranker.normalize(query));
        }
        return false;
    }

    private Optional<QueryPlan> planWithLlm(String query, List<ChatMessage> history, AcademicContext context) {
        try {
            List<ChatMessage> conversation = new ArrayList<>();
            if (history != null && !history.isEmpty()) {
                int start = Math.max(0, history.size() - PLANNER_HISTORY_TURNS);
                for (int i = start; i < history.size(); i++) {
                    ChatMessage msg = history.get(i);
                    if (msg != null && msg.role() != null && msg.content() != null && !msg.content().isBlank()) {
                        conversation.add(msg);
                    }
                }
            }
            String prompt = buildPlannerUserMessage(query, context);
            conversation.add(new ChatMessage(ChatRole.USER, prompt));

            Optional<String> raw = llmProvider.complete(PLANNER_SYSTEM_PROMPT, conversation);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            return parsePlanJson(raw.get());
        } catch (RuntimeException e) {
            log.warn("Error planificando consulta con LLM; se usa fallback heurístico: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private static String buildPlannerUserMessage(String query, AcademicContext context) {
        StringBuilder sb = new StringBuilder();
        if (context != null && context.complete() && context.careerName() != null) {
            sb.append("Carrera del estudiante: ").append(context.careerName());
            if (context.planCode() != null) {
                sb.append(" (Plan ").append(context.planCode()).append(')');
            }
            sb.append('\n');
        }
        sb.append("Consulta actual: ").append(query.trim());
        return sb.toString();
    }

    public static Optional<QueryPlan> parsePlanJson(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return Optional.empty();
        }
        String cleaned = rawText.trim();
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceAll("^```(?:json)?\\s*", "").replaceAll("\\s*```$", "").trim();
        }
        int firstBrace = cleaned.indexOf('{');
        int lastBrace = cleaned.lastIndexOf('}');
        if (firstBrace < 0 || lastBrace <= firstBrace) {
            return Optional.empty();
        }
        String json = cleaned.substring(firstBrace, lastBrace + 1);
        try {
            JsonNode node = MAPPER.readTree(json);
            String intentStr = textOrNull(node.get("intent"));
            if (intentStr == null) {
                return Optional.empty();
            }
            DomainIntent intent = DomainIntent.valueOf(intentStr.trim().toUpperCase(Locale.ROOT));
            String subjectQuery = textOrNull(node.get("subjectQuery"));
            String chairOrProfessor = textOrNull(node.get("chairOrProfessorQuery"));
            boolean isFollowUp = node.has("isFollowUp") && node.get("isFollowUp").asBoolean(false);
            return Optional.of(new QueryPlan(intent, subjectQuery, chairOrProfessor, isFollowUp));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public static QueryPlan planHeuristic(String query, List<ChatMessage> history) {
        String norm = AcademicReranker.normalize(query);
        DomainIntent intent = detectHeuristicIntent(norm);

        List<String> currentThematic = AcademicReranker.extractSubstantiveTerms(
                AcademicReranker.extractThematicTerms(
                        AcademicReranker.extractTerms(query, List.of())));
        boolean startsWithFollowUpY = norm.matches(
                "^y\\s+(?:que|cual(?:es)?|como|donde|cuando|hay|tiene[ns]?|tenes|dicta[ns]?|cursa[ns]?|se|de|en|los|las|para|con|sin)\\b.*");
        boolean isFollowUp = AcademicReranker.isReferential(norm)
                || (allowsImplicitHistoryFollowUp(intent) && hasPreviousUserMessage(history)
                        && (currentThematic.isEmpty() || startsWithFollowUpY));

        String subjectOrEntity = currentThematic.isEmpty() ? null : String.join(" ", currentThematic);
        if (subjectOrEntity == null && isFollowUp) {
            List<String> inherited = extractSubstantiveHistoryFallback(query, history);
            if (!inherited.isEmpty()) {
                subjectOrEntity = String.join(" ", inherited);
            }
        }

        // En fallback heurístico, si hay 1 término simple (ej. apellido) sirve tanto para materia como para cátedra/docente.
        List<DomainIntent> secondary = detectSecondaryIntents(norm, intent);
        return new QueryPlan(intent, subjectOrEntity, subjectOrEntity, isFollowUp, secondary);
    }

    private static List<DomainIntent> detectSecondaryIntents(String norm, DomainIntent primary) {
        if (norm == null || norm.isBlank() || primary == DomainIntent.OUT_OF_SCOPE) {
            return List.of();
        }
        List<DomainIntent> out = new ArrayList<>();
        boolean asksCreditsOrPrereqs = norm.matches(".*\\b(creditos?|correlativ\\w*|requisitos?)\\b.*");
        boolean asksCourseOrSchedule = JdbcRetrievalService.isSchedulesOrModalityQuery(norm)
                || JdbcRetrievalService.mentionsProfessorshipOrCommission(norm)
                || norm.matches(".*\\b(docentes?|profesores?|profes?|que onda la cursada|cursada)\\b.*");
        boolean asksReviewsOrCursada = JdbcRetrievalService.hasExplicitReviewWords(norm)
                || norm.matches(".*\\b(que onda la cursada|como es la cursada|vale la pena)\\b.*");

        if (primary != DomainIntent.ELIGIBILITY_AND_PREREQUISITES && asksCreditsOrPrereqs) {
            out.add(DomainIntent.ELIGIBILITY_AND_PREREQUISITES);
        }
        if (primary != DomainIntent.SCHEDULES && primary != DomainIntent.PROFESSORSHIPS && asksCourseOrSchedule) {
            out.add(DomainIntent.SCHEDULES);
        }
        if (primary != DomainIntent.REVIEWS && asksReviewsOrCursada) {
            out.add(DomainIntent.REVIEWS);
        }
        return List.copyOf(out);
    }

    private static DomainIntent detectHeuristicIntent(String norm) {
        if (norm.isBlank()) {
            return DomainIntent.OUT_OF_SCOPE;
        }
        if (JdbcRetrievalService.isExternalOutOfScopeQuery(norm)) {
            return DomainIntent.OUT_OF_SCOPE;
        }
        if (JdbcRetrievalService.isPlatformNavigationQuery(norm)) {
            return DomainIntent.PLATFORM_NAVIGATION;
        }
        if (JdbcRetrievalService.isConversationalOrMetaQuery(norm)) {
            return DomainIntent.OUT_OF_SCOPE;
        }
        if (JdbcRetrievalService.isPersonalNotificationQuery(norm)) {
            return DomainIntent.PERSONAL_NOTIFICATIONS;
        }
        if (JdbcRetrievalService.isPersonalConnectionQuery(norm)) {
            return DomainIntent.PERSONAL_CONNECTIONS;
        }
        if (JdbcRetrievalService.isPersonalLibraryQuery(norm)) {
            return DomainIntent.PERSONAL_LIBRARY;
        }
        if (CampusMapCatalog.isCampusMapQuery(norm)) {
            return DomainIntent.CAMPUS_MAP;
        }
        if (JdbcRetrievalService.isWorkGroupIntentQuery(norm)) {
            return DomainIntent.WORK_GROUPS;
        }
        if (JdbcRetrievalService.isCommissionExchangeQuery(norm)) {
            return DomainIntent.COURSE_EXCHANGES;
        }
        if (JdbcRetrievalService.isCalendarIntentQuery(norm)) {
            return DomainIntent.AGENDA;
        }
        if (AcademicReranker.isCourseEligibilityQuery(norm)
                || JdbcRetrievalService.isPrerequisiteQuery(norm)
                || JdbcRetrievalService.isAcademicProfileStatusQuery(norm)
                || norm.matches(".*\\bcuantos? creditos? (?:suma|da|otorga|aporta|vale|tiene)\\b.*")) {
            return DomainIntent.ELIGIBILITY_AND_PREREQUISITES;
        }
        if (JdbcRetrievalService.isSchedulesOrModalityQuery(norm)) {
            return DomainIntent.SCHEDULES;
        }
        if (asksExplicitReviews(norm)) {
            return DomainIntent.REVIEWS;
        }
        if (JdbcRetrievalService.mentionsProfessorshipOrCommission(norm)
                || norm.replaceAll("\\bcursos? de verano\\b", "").matches(".*\\b(cursos?|quien(?:es)? (?:da|dan|dicta|dictan))\\b.*")) {
            return DomainIntent.PROFESSORSHIPS;
        }
        if (JdbcRetrievalService.isUnsupportedPersonalOrOutOfContextQuery(norm)) {
            return DomainIntent.OUT_OF_SCOPE;
        }
        return DomainIntent.FORUMS_AND_MATERIALS;
    }

    private static boolean asksExplicitReviews(String norm) {
        return JdbcRetrievalService.hasExplicitReviewWords(norm) || norm.contains("que dicen");
    }

    private static boolean allowsImplicitHistoryFollowUp(DomainIntent intent) {
        return intent == DomainIntent.PROFESSORSHIPS
                || intent == DomainIntent.SCHEDULES
                || intent == DomainIntent.REVIEWS
                || intent == DomainIntent.FORUMS_AND_MATERIALS;
    }

    private static List<String> extractSubstantiveHistoryFallback(String query, List<ChatMessage> history) {
        List<String> direct = AcademicReranker.extractSubstantiveTerms(
                AcademicReranker.extractThematicTerms(
                        AcademicReranker.extractHistoryTerms(query, history)));
        if (!direct.isEmpty()) {
            return direct;
        }
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        for (int i = history.size() - 1; i >= 0; i--) {
            ChatMessage msg = history.get(i);
            if (msg != null && msg.role() == ChatRole.USER && msg.content() != null && !msg.content().isBlank()) {
                List<String> sub = AcademicReranker.extractSubstantiveTerms(
                        AcademicReranker.extractThematicTerms(
                                AcademicReranker.extractTerms(msg.content(), List.of())));
                if (!sub.isEmpty()) {
                    return sub;
                }
            }
        }
        return List.of();
    }

    private static boolean hasPreviousUserMessage(List<ChatMessage> history) {
        if (history == null || history.isEmpty()) return false;
        for (ChatMessage msg : history) {
            if (msg != null && msg.role() == ChatRole.USER && msg.content() != null && !msg.content().isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) return null;
        String text = node.asText();
        if (text == null || text.isBlank() || "null".equalsIgnoreCase(text.trim())) {
            return null;
        }
        return text.trim();
    }
}
