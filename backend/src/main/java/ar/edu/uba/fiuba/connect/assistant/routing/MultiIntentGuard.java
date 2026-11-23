package ar.edu.uba.fiuba.connect.assistant.routing;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformAction;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;
import ar.edu.uba.fiuba.connect.assistant.retrieval.CampusMapCatalog;
import ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService;

import java.util.Optional;

/**
 * Detecta consultas que mezclan dominios sin relación entre sí (mapa + cursada, plan + foros, etc.).
 * Responder una sola parte como si fuera toda la consulta induce a error, así que se trata como ambigua,
 * pero conserva la acción sugerida más relevante de la primera parte si existe.
 */
public final class MultiIntentGuard {

    /** Cantidad de dominios distintos a partir de la cual la consulta se considera ambigua. */
    static final int MAX_DOMAINS = 1;

    private MultiIntentGuard() {}

    public static boolean isMultiIntent(String query) {
        return domainCount(AcademicReranker.normalize(query)) > MAX_DOMAINS;
    }

    /**
     * Acción sugerida primaria cuando una consulta es multi-intent pero su intención principal de navegación es clara
     * (p. ej. "qué apuntes tengo guardados en mi biblioteca y qué consultas recientes hubo" -> Ir a Mi biblioteca).
     */
    public static Optional<PlatformAction> primaryActionForMultiIntent(String query) {
        String norm = AcademicReranker.normalize(query);
        if (norm == null || norm.isBlank()) return Optional.empty();
        var nav = JdbcRetrievalService.resolvePlatformNavigation(norm);
        if (nav != null && nav.action() != null) {
            return Optional.of(nav.action());
        }
        if (norm.matches(".*\\b(mi biblioteca|en la biblioteca|biblioteca personal|guardad[oa]s? en (?:mi |la )?biblioteca|guarde en (?:mi |la )?biblioteca|mis favoritos|guardad[oa]s? en favoritos|guarde en favoritos|mis apuntes guardados|materiales? guardados?)\\b.*")) {
            return Optional.of(new PlatformAction(
                    "Ir a Mi biblioteca",
                    "Revisá tus apuntes, archivos, enlaces y publicaciones guardadas.",
                    "/biblioteca",
                    PlatformActionType.VIEW_LIBRARY));
        }
        return Optional.empty();
    }

    static int domainCount(String norm) {
        if (norm == null || norm.isBlank()) {
            return 0;
        }
        // Si la consulta pregunta cómo combinar horarios / comisiones sin que se pisen, es un caso propio del Planificador.
        var nav = JdbcRetrievalService.resolvePlatformNavigation(norm);
        if (nav != null && nav.action() != null && nav.action().actionType() == PlatformActionType.PLAN_SCHEDULE) {
            return 1;
        }
        int count = 0;
        // Biblioteca personal / Actividad / Mensajes privados
        boolean personalSpace = norm.matches(".*\\b(mi biblioteca|en la biblioteca|biblioteca personal|guardad[oa]s? en (?:mi |la )?biblioteca|guarde en (?:mi |la )?biblioteca|mis favoritos|guardad[oa]s? en favoritos|guarde en favoritos|mis apuntes guardados|materiales? guardados?|mi actividad|historial de actividad|mis mensajes|mensajes privados|mis chats)\\b.*");
        if (personalSpace) count++;
        // Notificaciones / espacios seguidos
        boolean notificationsOrFollowed = JdbcRetrievalService.isPersonalNotificationQuery(norm)
                || norm.matches(".*\\b(materias? que sigo|catedras? que sigo|espacios? que sigo|consultas? recientes?.*sigo)\\b.*");
        if (notificationsOrFollowed) count++;
        // Mapa / ubicaciones del edificio
        if (!personalSpace && (CampusMapCatalog.isCampusMapQuery(norm) || norm.matches(".*\\b(en que piso|que piso)\\b.*"))) count++;
        // Situación académica personal y correlativas (con sus horarios/comisiones asociados)
        boolean plan = JdbcRetrievalService.isPersonalAcademicPlanRequiredQuery(norm)
                || AcademicReranker.isCourseEligibilityQuery(norm)
                || JdbcRetrievalService.isPrerequisiteQuery(norm);
        if (plan) count++;
        // Comunidad: reseñas, foros, apuntes (si no están referidos a "guardados en mi biblioteca")
        boolean exchangeOrGroup = JdbcRetrievalService.isCommissionExchangeQuery(norm)
                || JdbcRetrievalService.isWorkGroupIntentQuery(norm);
        if (!personalSpace && ((!exchangeOrGroup && JdbcRetrievalService.isReviewIntentQuery(norm))
                || JdbcRetrievalService.isClearMaterialSearchQuery(norm)
                || norm.matches(".*\\b(apuntes?|resumenes|resumen de|resena\\w*|opinion\\w*|reviews?)\\b.*"))) count++;
        // Conexiones: permutas y grupos de trabajo
        if (exchangeOrGroup) count++;
        // Agenda / calendario
        if (JdbcRetrievalService.isCalendarIntentQuery(norm.replaceAll("\\btaller( de \\w+)?\\b", " "))) count++;
        // Horarios/turnos solo son un dominio propio cuando no acompañan a otro (p. ej. a una permuta o a la elegibilidad)
        if (count == 0 && JdbcRetrievalService.isSchedulesOrModalityQuery(norm)) count++;
        return count;
    }
}
