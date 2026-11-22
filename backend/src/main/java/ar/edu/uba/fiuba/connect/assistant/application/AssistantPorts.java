package ar.edu.uba.fiuba.connect.assistant.application;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformAction;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;

import java.util.List;
import java.util.Optional;

/**
 * Puertos internos del asistente (HU 28). Cada interfaz tiene un único dueño de implementación:
 * <ul>
 *   <li>{@link RetrievalService}, {@link AnswerGenerator}, {@link LlmProvider} → retrieval/grounding (paquetes
 *       assistant.retrieval, assistant.grounding, assistant.llm)</li>
 *   <li>{@link SourceRouteResolver}, {@link AcademicContextResolver}, {@link ActionRouter} → backend API
 *       (paquetes assistant.api, assistant.routing, assistant.context, AssistantService)</li>
 * </ul>
 */
public final class AssistantPorts {

    private AssistantPorts() {}

    /** Búsqueda unificada + re-ranking académico + umbral de relevancia (CA 2, 4, 5). */
    public interface RetrievalService {
        RetrievalResult retrieve(String query, List<ChatMessage> history, AcademicContext context);
    }

    /**
     * Genera la respuesta en lenguaje natural citando SOLO las fuentes de {@code retrieval}.
     * Si {@code retrieval.hasSufficientContext()} es false debe devolver el mensaje controlado de
     * "no hay información en FIUBA Connect" (CA 5). Nunca lanza por fallas del LLM: degrada al fallback.
     */
    public interface AnswerGenerator {
        String generate(String query, List<ChatMessage> history, AcademicContext context, RetrievalResult retrieval);
    }

    /** Proveedor de LLM desacoplado. Implementaciones: real (HTTP, si hay API key) y determinística. */
    public interface LlmProvider {
        /** @return texto generado, o Optional.empty() si el proveedor no está disponible / falló. */
        Optional<String> complete(String systemPrompt, List<ChatMessage> conversation);

        boolean isAvailable();

        String name();
    }

    /** Construye y valida rutas internas reales del frontend (CA 3). */
    public interface SourceRouteResolver {
        /** @return ruta interna, o Optional.empty() si el id/tipo no es resoluble (la fuente se descarta). */
        Optional<String> resolve(SourceType type, ResourceKind resourceKind, String id);

        /**
         * Variante enriquecida con metadatos de la fuente (materia/badge) para armar deep-links internos
         * cuando la pantalla destino admite preselección por query params.
         */
        default Optional<String> resolve(SourceType type,
                                         ResourceKind resourceKind,
                                         String id,
                                         String subjectCode,
                                         String subjectName,
                                         String badge) {
            return resolve(type, resourceKind, id);
        }

        /** true si la ruta corresponde a una ruta registrada en frontend/src/App.tsx. */
        boolean isValidRoute(String route);
    }

    /** Extrae el contexto académico del usuario autenticado; nunca lanza por perfil incompleto (CA 4). */
    public interface AcademicContextResolver {
        AcademicContext resolve(Long userId);
    }

    /** Detecta intención hacia funcionalidades de la plataforma (CA 6). */
    public interface ActionRouter {
        List<PlatformAction> suggest(String query, List<ChatMessage> history, AcademicContext context,
                                     List<AssistantSource> sources);
    }

    /**
     * Responde consultas estructuradas del plan (cuatrimestre, correlativas, créditos) desde la base.
     * Devuelve vacío si la consulta no es de ese tipo.
     */
    public interface PlanAnswerer {
        Optional<String> answer(Long userId, String query);

        /** Código de la materia del plan que nombra la consulta, o vacío si no nombra ninguna. */
        default Optional<String> subjectCodeIn(Long userId, String query) {
            return Optional.empty();
        }
    }

    /** Búsqueda de estudiantes por nombre con las mismas reglas de privacidad del buscador de Conexiones. */
    public interface PersonFinder {
        List<PersonMatch> findByName(Long userId, String name);
    }

    /** Estudiante encontrado: solo los datos que muestra el buscador de Conexiones. */
    public record PersonMatch(Long userId, String name, String careerName) {}
}
