package ar.edu.uba.fiuba.connect.assistant.application;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantQueryRequest;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantQueryResponse;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PersonFinder;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PersonMatch;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonSearchAssistantTest {

    private static final Long VIEWER_ID = 7L;

    /** Sin recuperación de contenido: si se llama, el test falla. */
    private static final AssistantPorts.RetrievalService NO_RETRIEVAL = (query, history, context) -> {
        throw new AssertionError("no debería consultar el recuperador de contenido");
    };

    private static final AssistantPorts.AnswerGenerator NO_ANSWER = (query, history, context, retrieval) -> {
        throw new AssertionError("no debería generar respuesta de contenido");
    };

    private static final AssistantPorts.ActionRouter NO_ACTIONS = (query, history, context, sources) -> List.of();

    private static final AssistantPorts.SourceRouteResolver ROUTES = new AssistantPorts.SourceRouteResolver() {
        @Override
        public Optional<String> resolve(SourceType type, ResourceKind resourceKind, String id) {
            return Optional.empty();
        }

        @Override
        public boolean isValidRoute(String route) {
            return route != null;
        }
    };

    private static final AssistantPorts.AcademicContextResolver NO_CONTEXT =
            userId -> AcademicContext.empty(userId);

    private static AssistantQueryResponse ask(String query, PersonFinder finder) {
        AssistantService service = new AssistantService(NO_CONTEXT, NO_RETRIEVAL, NO_ANSWER, NO_ACTIONS, ROUTES, finder);
        return service.query(VIEWER_ID, new AssistantQueryRequest(query, List.of()));
    }

    @Test
    void devuelveLasPersonasEncontradasConLinkAlPerfil() {
        List<String> searched = new ArrayList<>();
        PersonFinder finder = (userId, name) -> {
            searched.add(name);
            return List.of(
                    new PersonMatch(11L, "Gonzalo Olmos", "Ingeniería en Informática"),
                    new PersonMatch(12L, "Gonzalo Olmos Ruiz", null));
        };

        AssistantQueryResponse response = ask("Conocí a una persona que se llama Gonzalo Olmos, ayudame a encontrarlo", finder);

        assertEquals(List.of("gonzalo olmos"), searched);
        assertTrue(response.hasSufficientContext());
        assertFalse(response.emptyResultConfirmed());
        assertTrue(response.answer().contains("Encontré 2 estudiantes"));
        assertTrue(response.answer().contains("**Gonzalo Olmos** · Ingeniería en Informática"));
        assertEquals(2, response.suggestedActions().size());
        assertEquals("/perfil/11", response.suggestedActions().get(0).route());
        assertEquals(PlatformActionType.VIEW_PROFILE, response.suggestedActions().get(0).actionType());
    }

    @Test
    void informaCuandoNoHayCoincidencias() {
        AssistantQueryResponse response = ask("buscá a Zacarías Inexistente", (userId, name) -> List.of());

        assertFalse(response.hasSufficientContext());
        assertTrue(response.emptyResultConfirmed());
        assertTrue(response.answer().contains("No encontré estudiantes"));
        assertEquals(PlatformActionType.VIEW_CONNECTIONS, response.suggestedActions().get(0).actionType());
    }

    @Test
    void consultasAcademicasNoPasanPorLaBusquedaDePersonas() {
        AssistantService service = new AssistantService(NO_CONTEXT,
                (query, history, context) -> new RetrievalResult(List.of(), false, false, null),
                (query, history, context, retrieval) -> "respuesta",
                NO_ACTIONS, ROUTES,
                (userId, name) -> { throw new AssertionError("no debería buscar personas"); });

        AssistantQueryResponse response = service.query(VIEWER_ID, new AssistantQueryRequest("¿Qué materias me faltan?", List.of()));

        assertEquals("respuesta", response.answer());
    }
}
