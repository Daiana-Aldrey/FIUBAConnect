package ar.edu.uba.fiuba.connect.assistant.application;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantQueryRequest;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantQueryResponse;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformAction;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.AcademicContextResolver;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.ActionRouter;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.AnswerGenerator;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.RetrievalService;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import ar.edu.uba.fiuba.connect.assistant.grounding.AssistantPrompts;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;
import ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService;
import ar.edu.uba.fiuba.connect.assistant.routing.FrontendSourceRouteResolver;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Orquestador principal de consultas al asistente académico (HU 28).
 * Coordina validación de consulta/historial (CA 1), perfil académico (CA 4), retrieval (CA 2),
 * validación de rutas internas (CA 3), generación controlada anti-alucinación (CA 5) y acciones (CA 6).
 */
@Service
public class AssistantService {

    private final AcademicContextResolver contextResolver;
    private final RetrievalService retrievalService;
    private final AnswerGenerator answerGenerator;
    private final ActionRouter actionRouter;
    private final SourceRouteResolver routeResolver;

    public AssistantService(AcademicContextResolver contextResolver,
                            RetrievalService retrievalService,
                            AnswerGenerator answerGenerator,
                            ActionRouter actionRouter,
                            SourceRouteResolver routeResolver) {
        this.contextResolver = contextResolver;
        this.retrievalService = retrievalService;
        this.answerGenerator = answerGenerator;
        this.actionRouter = actionRouter;
        this.routeResolver = routeResolver;
    }

    public AssistantQueryResponse query(Long userId, AssistantQueryRequest request) {
        if (request == null || request.query() == null || request.query().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La consulta no puede estar vacía");
        }
        String cleanQuery = request.query().trim();
        if (cleanQuery.length() > AssistantDtos.MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "La consulta no puede superar los " + AssistantDtos.MAX_QUERY_LENGTH + " caracteres"
            );
        }

        List<ChatMessage> history = sanitizeHistory(request.history());

        AcademicContext resolved = contextResolver.resolve(userId);
        AcademicContext context = resolved != null ? resolved : AcademicContext.empty(userId);

        RetrievalResult rawRetrieval = retrievalService.retrieve(cleanQuery, history, context);
        List<AssistantSource> rawSources = rawRetrieval != null && rawRetrieval.sources() != null
                ? rawRetrieval.sources()
                : List.of();

        List<AssistantSource> validSources = rawSources.stream()
                .filter(s -> s != null && routeResolver.isValidRoute(s.route()))
                .toList();

        boolean hasSufficientContext = rawRetrieval != null
                && rawRetrieval.hasSufficientContext()
                && !validSources.isEmpty();

        boolean appliedBoost = hasSufficientContext && (rawRetrieval.appliedAcademicBoost()
                || validSources.stream().anyMatch(AssistantSource::boostedByAcademicContext));

        String resolvedSubjectName = rawRetrieval != null ? rawRetrieval.resolvedSubjectName() : null;
        RetrievalResult safeRetrieval = new RetrievalResult(validSources, hasSufficientContext, appliedBoost, resolvedSubjectName);

        String normQuery = AcademicReranker.normalize(cleanQuery);
        JdbcRetrievalService.PlatformNavigationTarget navigation = JdbcRetrievalService.resolvePlatformNavigation(normQuery);
        boolean personalAcademicPlanRequired = JdbcRetrievalService.isPersonalAcademicPlanRequiredQuery(normQuery);
        boolean emptyResultConfirmed = !hasSufficientContext && (
                navigation != null
                        || JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)
                        || JdbcRetrievalService.isReviewIntentQuery(normQuery)
                        || JdbcRetrievalService.isCommissionExchangeQuery(normQuery)
                        || JdbcRetrievalService.isCalendarIntentQuery(normQuery)
                        || personalAcademicPlanRequired
        );

        String answer = answerGenerator.generate(cleanQuery, history, context, safeRetrieval);
        if (answer == null || answer.isBlank()) {
            boolean procedural = JdbcRetrievalService.isProceduralUsageQuery(normQuery);
            boolean hasCurrentCourses = context.hasCurrentCourses();
            if (navigation != null) {
                answer = navigation.answer();
            } else if (JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)) {
                answer = AssistantPrompts.buildWorkGroupsEmptyAnswer(resolvedSubjectName, hasCurrentCourses, procedural);
            } else if (JdbcRetrievalService.isReviewIntentQuery(normQuery)) {
                answer = AssistantPrompts.NO_REVIEWS_ANSWER;
            } else if (JdbcRetrievalService.isCommissionExchangeQuery(normQuery)) {
                answer = AssistantPrompts.buildCommissionExchangeEmptyAnswer(resolvedSubjectName, hasCurrentCourses, procedural);
            } else if (JdbcRetrievalService.isOpportunityIntentQuery(normQuery)) {
                answer = AssistantPrompts.NO_OPPORTUNITIES_ANSWER;
            } else if (JdbcRetrievalService.isCalendarIntentQuery(normQuery)) {
                answer = AssistantPrompts.NO_UPCOMING_EVENTS_ANSWER;
            } else if (personalAcademicPlanRequired) {
                answer = (context.complete() && AcademicReranker.isCourseEligibilityQuery(normQuery)
                        && !JdbcRetrievalService.isPrerequisiteQuery(normQuery)
                        && !context.hasEligibleSubjects())
                        ? AssistantPrompts.NO_ELIGIBLE_SUBJECTS_ANSWER
                        : AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER;
            } else {
                answer = AssistantPrompts.NO_CONTEXT_ANSWER;
            }
        }

        List<PlatformAction> suggested = actionRouter.suggest(cleanQuery, history, context, validSources);
        List<PlatformAction> safeActions = suggested == null ? List.of() : suggested.stream()
                .filter(a -> a != null && routeResolver.isValidRoute(a.route()))
                .toList();

        if (!hasSufficientContext && navigation != null && navigation.action() != null
                && routeResolver.isValidRoute(navigation.action().route())) {
            boolean alreadyIncluded = safeActions.stream()
                    .anyMatch(a -> a.actionType() == navigation.action().actionType());
            if (!alreadyIncluded) {
                List<PlatformAction> merged = new ArrayList<>();
                merged.add(navigation.action());
                merged.addAll(safeActions);
                safeActions = List.copyOf(merged);
            }
        }

        if (!hasSufficientContext && safeActions.isEmpty()) {
            if (JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)) {
                safeActions = List.of(new PlatformAction(
                        "Buscar grupo de trabajo",
                        "Encontrá compañeros para armar un grupo de TP.",
                        "/conexiones/grupos-de-trabajo",
                        PlatformActionType.FIND_WORK_GROUP
                ));
            } else if (JdbcRetrievalService.isReviewIntentQuery(normQuery)) {
                safeActions = List.of(new PlatformAction(
                        "Ver reviews de docentes y cátedras",
                        "Leé las opiniones de otros estudiantes sobre docentes y cátedras.",
                        "/vida-universitaria/reviews",
                        PlatformActionType.VIEW_REVIEWS
                ));
            } else if (JdbcRetrievalService.isCommissionExchangeQuery(normQuery)) {
                safeActions = List.of(new PlatformAction(
                        "Cambio de comisión",
                        "Buscá a alguien con quien intercambiar tu comisión.",
                        "/conexiones/cambio-comision",
                        PlatformActionType.COMMISSION_EXCHANGE
                ));
            } else if (JdbcRetrievalService.isCalendarIntentQuery(normQuery)) {
                boolean opportunities = JdbcRetrievalService.isOpportunityIntentQuery(normQuery);
                safeActions = List.of(new PlatformAction(
                        opportunities ? "Ver oportunidades académicas" : "Ver agenda académica",
                        opportunities
                                ? "Explorá charlas, talleres, pasantías y actividades disponibles."
                                : "Consultá fechas, inscripciones y eventos del calendario.",
                        FrontendSourceRouteResolver.agendaRoute(opportunities, false),
                        PlatformActionType.VIEW_AGENDA
                ));
            } else if (personalAcademicPlanRequired) {
                safeActions = List.of(new PlatformAction(
                        !context.complete() ? "Cargar plan y situación académica" : "Ver situación académica",
                        !context.complete()
                                ? "Seleccioná tu carrera, plan y materias aprobadas para ver qué podés cursar."
                                : "Cargá tu carrera, materias aprobadas y cursadas en Situación Académica.",
                        "/situacion-academica",
                        PlatformActionType.VIEW_ACADEMIC_STATUS
                ));
            } else {
                safeActions = defaultNoContextActions();
            }
        }

        if (!hasSufficientContext && !context.hasCurrentCourses()
                && (JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)
                || JdbcRetrievalService.isCommissionExchangeQuery(normQuery))
                && routeResolver.isValidRoute("/situacion-academica")
                && safeActions.stream().noneMatch(a -> a.actionType() == PlatformActionType.VIEW_ACADEMIC_STATUS)) {
            List<PlatformAction> enriched = new ArrayList<>(safeActions);
            enriched.add(new PlatformAction(
                    "Cargar materias en curso",
                    "Indicá tus materias en curso en Situación Académica para filtrar grupos y permutas.",
                    "/situacion-academica",
                    PlatformActionType.VIEW_ACADEMIC_STATUS
            ));
            safeActions = List.copyOf(enriched);
        }

        return new AssistantQueryResponse(
                answer,
                hasSufficientContext,
                validSources,
                safeActions,
                appliedBoost,
                context.complete(),
                emptyResultConfirmed
        );
    }

    static List<ChatMessage> sanitizeHistory(List<ChatMessage> rawHistory) {
        if (rawHistory == null || rawHistory.isEmpty()) {
            return List.of();
        }
        List<ChatMessage> filtered = new ArrayList<>();
        for (ChatMessage msg : rawHistory) {
            if (msg == null || msg.role() == null || msg.content() == null || msg.content().isBlank()) {
                continue;
            }
            String content = msg.content().trim();
            if (content.length() > AssistantDtos.MAX_HISTORY_MESSAGE_LENGTH) {
                content = content.substring(0, AssistantDtos.MAX_HISTORY_MESSAGE_LENGTH);
            }
            filtered.add(new ChatMessage(msg.role(), content));
        }
        int size = filtered.size();
        if (size <= AssistantDtos.MAX_HISTORY_MESSAGES) {
            return List.copyOf(filtered);
        }
        return List.copyOf(filtered.subList(size - AssistantDtos.MAX_HISTORY_MESSAGES, size));
    }

    private List<PlatformAction> defaultNoContextActions() {
        List<PlatformAction> defaults = new ArrayList<>();
        if (routeResolver.isValidRoute("/foros")) {
            defaults.add(new PlatformAction(
                    "Explorar foros",
                    "Buscá directamente por materia o cátedra en los foros.",
                    "/foros",
                    PlatformActionType.BROWSE_FORUMS
            ));
            defaults.add(new PlatformAction(
                    "Subir material",
                    "Compartí apuntes o exámenes para ayudar a otros estudiantes.",
                    "/foros",
                    PlatformActionType.UPLOAD_MATERIAL
            ));
        }
        return List.copyOf(defaults);
    }
}
