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
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PersonFinder;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PlanAnswerer;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.PersonMatch;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.AcademicContextResolver;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.ActionRouter;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.AnswerGenerator;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.RetrievalService;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import ar.edu.uba.fiuba.connect.assistant.grounding.GroundedAnswerGenerator;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;
import ar.edu.uba.fiuba.connect.assistant.retrieval.CampusMapCatalog;
import ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService;
import ar.edu.uba.fiuba.connect.assistant.routing.FrontendSourceRouteResolver;
import ar.edu.uba.fiuba.connect.assistant.routing.PersonSearchIntent;
import ar.edu.uba.fiuba.connect.assistant.routing.PrivacyGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
    private final PersonFinder personFinder;
    private final PlanAnswerer planAnswerer;

    private static final int MAX_PERSON_RESULTS = 5;

    public AssistantService(AcademicContextResolver contextResolver,
                            RetrievalService retrievalService,
                            AnswerGenerator answerGenerator,
                            ActionRouter actionRouter,
                            SourceRouteResolver routeResolver) {
        this(contextResolver, retrievalService, answerGenerator, actionRouter, routeResolver, null);
    }

    public AssistantService(AcademicContextResolver contextResolver,
                            RetrievalService retrievalService,
                            AnswerGenerator answerGenerator,
                            ActionRouter actionRouter,
                            SourceRouteResolver routeResolver,
                            PersonFinder personFinder) {
        this(contextResolver, retrievalService, answerGenerator, actionRouter, routeResolver, personFinder, null);
    }

    @Autowired
    public AssistantService(AcademicContextResolver contextResolver,
                            RetrievalService retrievalService,
                            AnswerGenerator answerGenerator,
                            ActionRouter actionRouter,
                            SourceRouteResolver routeResolver,
                            PersonFinder personFinder,
                            PlanAnswerer planAnswerer) {
        this.contextResolver = contextResolver;
        this.retrievalService = retrievalService;
        this.answerGenerator = answerGenerator;
        this.actionRouter = actionRouter;
        this.routeResolver = routeResolver;
        this.personFinder = personFinder;
        this.planAnswerer = planAnswerer;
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

        Optional<String> refusal = PrivacyGuard.refusalFor(cleanQuery);
        if (refusal.isPresent()) {
            return new AssistantQueryResponse(refusal.get(), false, List.of(), List.of(), false, false, false);
        }
        if (personFinder != null) {
            Optional<String> namedTarget = PrivacyGuard.extractNamedDataSubject(cleanQuery);
            if (namedTarget.isPresent() && !personFinder.findByName(userId, namedTarget.get()).isEmpty()) {
                return new AssistantQueryResponse(PrivacyGuard.DATA_REFUSAL, false, List.of(), List.of(), false, false, false);
            }
        }

        AcademicContext resolved = contextResolver.resolve(userId);
        AcademicContext context = resolved != null ? resolved : AcademicContext.empty(userId);

        if (personFinder != null) {
            Optional<String> personName = PersonSearchIntent.extractName(cleanQuery);
            if (personName.isPresent()) {
                return personSearchResponse(userId, personName.get(), context);
            }
        }

        if (planAnswerer != null) {
            Optional<String> planAnswer = planAnswerer.answer(userId, cleanQuery);
            if (planAnswer.isPresent()) {
                return new AssistantQueryResponse(
                        planAnswer.get(),
                        true,
                        List.of(),
                        List.of(new PlatformAction(
                                "Ver situación académica",
                                "Revisá tus materias aprobadas, correlativas y cuáles podés cursar.",
                                "/situacion-academica",
                                PlatformActionType.VIEW_ACADEMIC_STATUS)),
                        false,
                        context.complete(),
                        false
                );
            }
        }

        RetrievalResult rawRetrieval = retrievalService.retrieve(cleanQuery, history, context);
        List<AssistantSource> rawSources = rawRetrieval != null && rawRetrieval.sources() != null
                ? rawRetrieval.sources()
                : List.of();

        // Si la consulta de reseñas nombra una materia del plan, solo se usan reseñas de esa materia
        String scopeCode = null;
        if (planAnswerer != null && JdbcRetrievalService.isReviewIntentQuery(AcademicReranker.normalize(cleanQuery))) {
            scopeCode = planAnswerer.subjectCodeIn(userId, cleanQuery).orElse(null);
        }
        final String reviewScope = scopeCode;

        List<AssistantSource> validSources = rawSources.stream()
                .filter(s -> s != null && routeResolver.isValidRoute(s.route()))
                .filter(s -> inSubjectScope(s.route(), reviewScope))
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
        boolean campusMapQuery = CampusMapCatalog.isCampusMapQuery(normQuery);
        boolean personalInstructorQuery = JdbcRetrievalService.isPersonalAssignedInstructorQuery(normQuery);
        boolean personalCommissionQuery = JdbcRetrievalService.isPersonalCommissionEnrollmentQuery(normQuery);
        boolean personalDataGapQuery = JdbcRetrievalService.isPersonalDataGapQuery(normQuery)
                || JdbcRetrievalService.isUnsupportedPersonalOrOutOfContextQuery(normQuery);
        boolean emptyResultConfirmed = !hasSufficientContext && (
                navigation != null
                        || personalInstructorQuery
                        || personalCommissionQuery
                        || personalDataGapQuery
                        || campusMapQuery
                        || JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)
                        || JdbcRetrievalService.isReviewIntentQuery(normQuery)
                        || JdbcRetrievalService.isCommissionExchangeQuery(normQuery)
                        || JdbcRetrievalService.isCalendarIntentQuery(normQuery)
                        || personalAcademicPlanRequired
        );

        String answer = answerGenerator.generate(cleanQuery, history, context, safeRetrieval);
        if (answer == null || answer.isBlank()) {
            answer = GroundedAnswerGenerator.resolveEmptyContextAnswer(normQuery, context, resolvedSubjectName, navigation);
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
            if (campusMapQuery) {
                safeActions = List.of(new PlatformAction(
                        "Ver mapa de la facultad",
                        "Explorá los planos piso por piso de Sede Paseo Colón.",
                        "/vida-universitaria/mapa",
                        PlatformActionType.VIEW_CAMPUS_MAP
                ));
            } else if (JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)) {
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
            } else if (personalCommissionQuery) {
                safeActions = List.of(new PlatformAction(
                        "Armar mi cursada",
                        "Planificá horarios y comisiones del cuatrimestre.",
                        "/planificador",
                        PlatformActionType.PLAN_SCHEDULE
                ));
            } else if (personalDataGapQuery) {
                boolean profileGap = normQuery.matches(".*\\b(padron|legajo|dni|mail|correo|email|telefono|celular|nombre|apellido|usuario|carrera|contrasena|clave|bio|intereses|cuenta|sesion)\\b.*");
                safeActions = List.of(profileGap
                        ? new PlatformAction("Editar mi perfil",
                                "Actualizá tus datos personales, carrera, avatar y redes sociales.",
                                "/perfil/datos-personales",
                                PlatformActionType.EDIT_PROFILE)
                        : new PlatformAction("Ver situación académica",
                                "Revisá tus materias aprobadas, notas y avance.",
                                "/situacion-academica",
                                PlatformActionType.VIEW_ACADEMIC_STATUS));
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

    /**
     * Búsqueda de estudiantes por nombre: devuelve lo que encontraría el buscador de Conexiones,
     * con un link al perfil público de cada uno. No usa el recuperador de contenido.
     */
    private AssistantQueryResponse personSearchResponse(Long userId, String normalizedName, AcademicContext context) {
        String displayName = PersonSearchIntent.toDisplayName(normalizedName);
        List<PersonMatch> matches = personFinder.findByName(userId, normalizedName).stream()
                .limit(MAX_PERSON_RESULTS)
                .toList();

        List<PlatformAction> actions = new ArrayList<>();
        String answer;

        if (matches.isEmpty()) {
            answer = "No encontré estudiantes con un nombre parecido a **" + displayName
                    + "** en FIUBA Connect.\n\n"
                    + "Probá con otra escritura del nombre. También podés buscar en **Conexiones**, "
                    + "que muestra coincidencias por nombre.";
            actions.add(new PlatformAction(
                    "Buscar en Conexiones",
                    "Buscá estudiantes por nombre.",
                    "/conexiones",
                    PlatformActionType.VIEW_CONNECTIONS
            ));
        } else {
            StringBuilder answerBuilder = new StringBuilder("Encontré ")
                    .append(matches.size())
                    .append(matches.size() == 1 ? " estudiante" : " estudiantes")
                    .append(" con un nombre parecido a **").append(displayName).append("**:\n\n");

            for (PersonMatch match : matches) {
                answerBuilder.append("- **").append(match.name()).append("**");
                if (match.careerName() != null && !match.careerName().isBlank()) {
                    answerBuilder.append(" · ").append(match.careerName());
                }
                answerBuilder.append('\n');

                actions.add(new PlatformAction(
                        "Ver perfil de " + match.name(),
                        "Abrí el perfil público de la persona.",
                        "/perfil/" + match.userId(),
                        PlatformActionType.VIEW_PROFILE
                ));
            }
            answer = answerBuilder.toString();
        }

        return new AssistantQueryResponse(
                answer,
                !matches.isEmpty(),
                List.of(),
                List.copyOf(actions),
                false,
                context.complete(),
                matches.isEmpty()
        );
    }

    /** Una fuente de reseñas por materia (route con subjectCode=...) solo entra si es de la materia pedida. */
    public static boolean inSubjectScope(String route, String subjectCode) {
        if (subjectCode == null || route == null || !route.contains("subjectCode=")) {
            return true;
        }
        return route.contains("subjectCode=" + subjectCode + "&")
                || route.endsWith("subjectCode=" + subjectCode);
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
