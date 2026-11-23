package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.EligibleSubject;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformAction;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.PlatformActionType;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.RetrievalService;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker.CandidateDocument;
import ar.edu.uba.fiuba.connect.assistant.routing.FrontendSourceRouteResolver;
import ar.edu.uba.fiuba.connect.reviews.community.CommunityGuideSource;
import ar.edu.uba.fiuba.connect.reviews.community.GuideModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Búsqueda unificada en PostgreSQL sobre el contenido real de FIUBA Connect (CA 2):
 * consultas del foro, materiales, materias, cátedras, eventos académicos y grupos de trabajo.
 */
@Service
public class JdbcRetrievalService implements RetrievalService {

    private static final Logger log = LoggerFactory.getLogger(JdbcRetrievalService.class);

    private static final String ACCENTS = "áéíóúüàèìòùâêîôûäëïöñ";
    private static final String PLAIN   = "aeiouuaeiouaeiouaeion";
    private static final int CANDIDATE_LIMIT_PER_KIND = 15;
    private static final int EXTENDED_MAX_RESULTS = 12;
    private static final int COMMUNITY_GUIDE_MAX_TEXT_LENGTH = 650;
    private static final double COMMUNITY_GUIDE_EXACT_CHAIR_SCORE = 0.96;
    private static final long STATIC_CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final String POST_NET_VOTES_SQL =
            "(SELECT COUNT(*) FROM content_ratings cr WHERE cr.content_type IN ('POST_QUESTION', 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'LIKE') "
            + "- (SELECT COUNT(*) FROM content_ratings cr WHERE cr.content_type IN ('POST_QUESTION', 'POST_MATERIAL') AND cr.content_id = p.id AND cr.vote_type = 'DISLIKE') AS net_votes ";

    private record NormalizedSubjectEntry(
            String code,
            String name,
            String normName,
            String normCode,
            Set<String> normNameTokens) {}

    private record SubjectCatalogCache(
            Map<String, String> subjectNames,
            List<NormalizedSubjectEntry> normalizedEntries,
            long expiresAtMillis) {}

    private record SubjectAliasesCache(
            Map<String, Set<String>> aliases,
            long expiresAtMillis) {}

    private final JdbcTemplate jdbc;
    private final AcademicReranker reranker;
    private final SourceRouteResolver routeResolver;
    private final LlmQueryPlanner queryPlanner;
    private CommunityGuideSource communityGuideSource;
    private volatile SubjectCatalogCache subjectCatalogCache;
    private volatile SubjectAliasesCache subjectAliasesCache;

    public JdbcRetrievalService(JdbcTemplate jdbc,
                                AcademicReranker reranker,
                                SourceRouteResolver routeResolver) {
        this(jdbc, reranker, routeResolver, new LlmQueryPlanner(null));
    }

    @Autowired
    public JdbcRetrievalService(JdbcTemplate jdbc,
                                AcademicReranker reranker,
                                SourceRouteResolver routeResolver,
                                @Autowired(required = false) LlmQueryPlanner queryPlanner) {
        this.jdbc = jdbc;
        this.reranker = reranker;
        this.routeResolver = routeResolver;
        this.queryPlanner = queryPlanner != null ? queryPlanner : new LlmQueryPlanner(null);
    }

    /** Inyección opcional: sin la guía comunitaria el retrieval sigue funcionando solo con section_reviews. */
    @Autowired(required = false)
    public void setCommunityGuideSource(CommunityGuideSource communityGuideSource) {
        this.communityGuideSource = communityGuideSource;
    }

    public RetrievalResult retrieve(String query, AcademicContext context) {
        return retrieve(query, List.of(), context);
    }

    @Override
    public RetrievalResult retrieve(String query, List<ChatMessage> history, AcademicContext context) {
        if (query == null || query.isBlank()) {
            return new RetrievalResult(List.of(), false, false);
        }

        AcademicContext safeContext = context == null ? AcademicContext.empty(null) : context;
        String normalizedQuery = AcademicReranker.normalize(query);
        QueryPlan plan = queryPlanner.plan(query, history, safeContext);
        QueryPlan.DomainIntent intent = plan.intent() != null
                ? plan.intent()
                : QueryPlan.DomainIntent.FORUMS_AND_MATERIALS;

        boolean navigationIntent = intent == QueryPlan.DomainIntent.PLATFORM_NAVIGATION
                || isPlatformNavigationQuery(normalizedQuery);
        if (navigationIntent
                || intent == QueryPlan.DomainIntent.OUT_OF_SCOPE
                || isPersonalAssignedInstructorQuery(normalizedQuery)
                || isPersonalCommissionEnrollmentQuery(normalizedQuery)
                || normalizedQuery.matches(".*\\b(?:borrar|eliminar|editar|modificar|sacar|quitar)\\b.*\\b(?:mi|mis|un|una|el|lo|la)\\b.*\\b(?:apunte|apuntes|publicacion|publicaciones|post|posts|material|resumen|comentario|comentarios)\\b.*\\b(?:subi|publique|escribi|cargue|hice|mio|mia)\\b.*")) {
            return new RetrievalResult(List.of(), false, false);
        }

        boolean eligibilityQuery = intent == QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES
                || AcademicReranker.isCourseEligibilityQuery(normalizedQuery);
        boolean academicProfileStatusQuery = isAcademicProfileStatusQuery(normalizedQuery);
        boolean personalNotificationQuery = intent == QueryPlan.DomainIntent.PERSONAL_NOTIFICATIONS
                || isPersonalNotificationQuery(normalizedQuery);
        boolean personalConnectionQuery = intent == QueryPlan.DomainIntent.PERSONAL_CONNECTIONS
                || isPersonalConnectionQuery(normalizedQuery);
        boolean personalLibraryQuery = intent == QueryPlan.DomainIntent.PERSONAL_LIBRARY
                || isPersonalLibraryQuery(normalizedQuery);
        boolean calendarIntent = intent == QueryPlan.DomainIntent.AGENDA || isCalendarIntentQuery(normalizedQuery);
        boolean workGroupIntent = intent == QueryPlan.DomainIntent.WORK_GROUPS || isWorkGroupIntentQuery(normalizedQuery);
        boolean reviewIntent = intent == QueryPlan.DomainIntent.REVIEWS || isReviewIntentQuery(normalizedQuery);
        boolean ambiguous = AcademicReranker.isAmbiguousAcademicQuery(normalizedQuery);

        List<String> terms = AcademicReranker.extractTerms(query, history);
        List<String> historyTerms = AcademicReranker.extractHistoryTerms(query, history);
        List<String> thematicTerms = AcademicReranker.extractThematicTerms(terms);
        List<String> substantiveTerms = AcademicReranker.extractSubstantiveTerms(thematicTerms);
        List<String> effectiveThematicTerms = !substantiveTerms.isEmpty() ? substantiveTerms : thematicTerms;
        List<String> searchTerms = expandAcademicSynonyms(terms);
        boolean prerequisiteQuery = isPrerequisiteQuery(normalizedQuery);
        boolean guideIntent = intent == QueryPlan.DomainIntent.SCHEDULES
                || intent == QueryPlan.DomainIntent.PROFESSORSHIPS
                || isGuideIntentQuery(normalizedQuery);

        List<String> planTerms = extractPlanTerms(plan);

        boolean canFallbackToProfile = (ambiguous && safeContext.hasCurrentCourses())
                || (eligibilityQuery && safeContext.complete() && safeContext.hasEligibleSubjects())
                || academicProfileStatusQuery
                || personalNotificationQuery
                || personalConnectionQuery
                || personalLibraryQuery
                || intent == QueryPlan.DomainIntent.CAMPUS_MAP
                || calendarIntent
                || workGroupIntent
                || reviewIntent
                || guideIntent
                || !planTerms.isEmpty();
        if (searchTerms.isEmpty() && !canFallbackToProfile) {
            return new RetrievalResult(List.of(), false, false);
        }

        List<CandidateDocument> candidates = new ArrayList<>();

        boolean asksForProfessorships = intent == QueryPlan.DomainIntent.PROFESSORSHIPS
                || intent == QueryPlan.DomainIntent.SCHEDULES
                || mentionsProfessorshipOrCommission(normalizedQuery);

        // Cruce nombre de materia <-> código (academic_subjects): "ciencia de datos" -> TA047.
        boolean skipSubjectCatalog = intent == QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES
                && plan.subjectQuery() == null && !prerequisiteQuery && !academicProfileStatusQuery;
        SubjectCatalogCache subjectCatalog = skipSubjectCatalog ? null : loadSubjectCatalog();
        Map<String, String> subjectNames = subjectCatalog != null ? subjectCatalog.subjectNames() : Map.of();
        List<NormalizedSubjectEntry> subjectEntries = subjectCatalog != null ? subjectCatalog.normalizedEntries() : List.of();
        Map<String, String> resolvedSubjects = resolveSubjectsFromEntries(normalizedQuery, subjectEntries);
        if (isModifiedUncataloguedSubjectQuery(normalizedQuery, resolvedSubjects)) {
            resolvedSubjects = Map.of();
        }
        if (intent != QueryPlan.DomainIntent.CAMPUS_MAP
                && resolvedSubjects.isEmpty()
                && (hasExplicitUncataloguedSubjectMention(normalizedQuery)
                        || hasUncataloguedSubjectCodeMention(normalizedQuery, resolvedSubjects)
                        || hasUncataloguedModifiedSubject(normalizedQuery, subjectEntries))) {
            return new RetrievalResult(List.of(), false, false);
        }
        boolean subjectFollowUpContext = plan.isFollowUp()
                || AcademicReranker.isReferential(normalizedQuery)
                || (effectiveThematicTerms.isEmpty() && (intent == QueryPlan.DomainIntent.SCHEDULES
                        || intent == QueryPlan.DomainIntent.PROFESSORSHIPS
                        || intent == QueryPlan.DomainIntent.REVIEWS
                        || intent == QueryPlan.DomainIntent.FORUMS_AND_MATERIALS));
        if (resolvedSubjects.isEmpty() && subjectFollowUpContext && history != null && !history.isEmpty()) {
            for (int i = history.size() - 1; i >= 0; i--) {
                ChatMessage msg = history.get(i);
                if (msg == null || msg.role() != ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole.USER
                        || msg.content() == null || msg.content().isBlank()) {
                    continue;
                }
                String prevNorm = AcademicReranker.normalize(msg.content());
                Map<String, String> prevResolved = resolveSubjectsFromEntries(prevNorm, subjectEntries);
                if (isExternalOutOfScopeQuery(prevNorm)
                        || isModifiedUncataloguedSubjectQuery(prevNorm, prevResolved)
                        || (prevResolved.isEmpty() && hasExplicitUncataloguedSubjectMention(prevNorm))
                        || hasUncataloguedSubjectCodeMention(prevNorm, prevResolved)
                        || (prevResolved.isEmpty() && hasUncataloguedModifiedSubject(prevNorm, subjectEntries))) {
                    return new RetrievalResult(List.of(), false, false);
                }
                break;
            }
        }
        if (resolvedSubjects.isEmpty() && plan.isFollowUp() && plan.subjectQuery() != null
                && !isModifiedUncataloguedSubjectQuery(normalizedQuery, resolvedSubjects)
                && !hasExplicitUncataloguedSubjectMention(normalizedQuery)
                && !hasUncataloguedSubjectCodeMention(normalizedQuery, resolvedSubjects)
                && !hasUncataloguedModifiedSubject(normalizedQuery, subjectEntries)) {
            resolvedSubjects = resolveSubjectsFromEntries(AcademicReranker.normalize(plan.subjectQuery()), subjectEntries);
        }
        if (isModifiedUncataloguedSubjectQuery(normalizedQuery, resolvedSubjects)) {
            resolvedSubjects = Map.of();
        }

        // Si la consulta es puramente referencial ("¿Y qué dicen de esa?", "¿Y esa cátedra?") pero NO hay historial previo,
        // no debe inventar resultados listando todo el catálogo de cátedras o reseñas.
        boolean orphanReferential = AcademicReranker.isReferential(normalizedQuery)
                && resolvedSubjects.isEmpty()
                && effectiveThematicTerms.isEmpty()
                && (history == null || history.isEmpty());
        if (orphanReferential) {
            return new RetrievalResult(List.of(), false, false);
        }

        // Si la consulta es elíptica/referencial sin materia ni términos propios (ej. "Que modalidad tiene?", "Hay parciales resueltos?"),
        // heredamos la materia o términos temáticos del historial cuando el dominio corresponde a materias/cátedras/materiales.
        boolean explicitReferentialSubjectPronoun = normalizedQuery.matches(
                ".*\\b(esa materia|esa|ese|ella|el|misma|mismo|de la misma|del mismo|de esa|de ese|esa catedra)\\b.*");
        boolean asksSubjectAttributeFollowUp = normalizedQuery.matches(
                ".*\\b(horarios?|sedes?|modalidad|reviews?|resenas?|opiniones?|promocion\\w*|apuntes?|parciales?|finales?|material\\w*)\\b.*");
        boolean namesIndependentEntityOnY = normalizedQuery.startsWith("y ")
                && !explicitReferentialSubjectPronoun
                && !effectiveThematicTerms.isEmpty()
                && !asksSubjectAttributeFollowUp;
        boolean allowsImplicitHistorySubject = intent == QueryPlan.DomainIntent.SCHEDULES
                || intent == QueryPlan.DomainIntent.PROFESSORSHIPS
                || intent == QueryPlan.DomainIntent.REVIEWS
                || intent == QueryPlan.DomainIntent.FORUMS_AND_MATERIALS;
        boolean startsWithFollowUpY = normalizedQuery.matches(
                "^y\\s+(?:que|cual(?:es)?|como|donde|cuando|hay|tiene[ns]?|tenes|dicta[ns]?|cursa[ns]?|se|de|en|los|las|para|con|sin)\\b.*");
        boolean explicitFollowUp = (!namesIndependentEntityOnY || startsWithFollowUpY)
                && (plan.isFollowUp() || AcademicReranker.isReferential(normalizedQuery)
                        || (allowsImplicitHistorySubject && startsWithFollowUpY));
        boolean currentIsExamMaterial = isExamMaterialQuery(normalizedQuery);
        if (resolvedSubjects.isEmpty()
                && (explicitFollowUp || (effectiveThematicTerms.isEmpty() && allowsImplicitHistorySubject))
                && history != null) {
            int lastUserIdx = -1;
            boolean blockedByTopicChange = false;
            boolean capturedPrevTerms = false;
            for (int i = history.size() - 1; i >= 0; i--) {
                ChatMessage msg = history.get(i);
                if (msg == null || msg.role() != ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole.USER
                        || msg.content() == null || msg.content().isBlank()) {
                    continue;
                }
                if (lastUserIdx < 0) {
                    lastUserIdx = i;
                }
                String prevNorm = AcademicReranker.normalize(msg.content());
                Map<String, String> prevResolved = resolveSubjectsFromEntries(prevNorm, subjectEntries);
                if (isExternalOutOfScopeQuery(prevNorm)
                        || isModifiedUncataloguedSubjectQuery(prevNorm, prevResolved)
                        || (prevResolved.isEmpty() && hasExplicitUncataloguedSubjectMention(prevNorm))
                        || hasUncataloguedSubjectCodeMention(prevNorm, prevResolved)) {
                    blockedByTopicChange = true;
                    break;
                }
                if (!prevResolved.isEmpty()) {
                    resolvedSubjects = prevResolved;
                    break;
                }
                boolean unrelatedTopicTurn = isPlatformNavigationQuery(prevNorm)
                        || isCalendarIntentQuery(prevNorm)
                        || isUpcomingEventsQuery(prevNorm)
                        || isCommissionExchangeQuery(prevNorm)
                        || isWorkGroupIntentQuery(prevNorm)
                        || isPersonalNotificationQuery(prevNorm)
                        || isPersonalConnectionQuery(prevNorm)
                        || isAcademicProfileStatusQuery(prevNorm)
                        || isOpportunityIntentQuery(prevNorm)
                        || isPrerequisiteQuery(prevNorm)
                        || isProceduralUsageQuery(prevNorm)
                        || (!explicitFollowUp && currentIsExamMaterial && isExamMaterialQuery(prevNorm));
                if (unrelatedTopicTurn) {
                    // Stop at the most recent user turn when it belongs to an unrelated flow or a
                    // previous generic exam query without a subject, so stale history never overrides
                    // newly enrolled courses.
                    blockedByTopicChange = true;
                    break;
                }
                if (!capturedPrevTerms && effectiveThematicTerms.isEmpty() && !currentIsExamMaterial) {
                    List<String> prevTerms = AcademicReranker.extractThematicTerms(
                            AcademicReranker.extractTerms(msg.content(), List.of()));
                    if (!prevTerms.isEmpty()) {
                        thematicTerms = prevTerms;
                        substantiveTerms = AcademicReranker.extractSubstantiveTerms(prevTerms);
                        effectiveThematicTerms = !substantiveTerms.isEmpty() ? substantiveTerms : prevTerms;
                        capturedPrevTerms = true;
                    }
                }
                // Si este turno previo fue otro seguimiento elíptico sin materia (p. ej. "¿y parciales resueltos?"),
                // seguimos hacia atrás para recuperar la materia de la conversación.
            }
            if (resolvedSubjects.isEmpty() && !blockedByTopicChange) {
                int minAssistantIdx = lastUserIdx >= 0 ? lastUserIdx + 1 : 0;
                for (int i = history.size() - 1; i >= minAssistantIdx; i--) {
                    ChatMessage msg = history.get(i);
                    if (msg == null || msg.role() != ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole.ASSISTANT
                            || msg.content() == null || msg.content().isBlank()) {
                        continue;
                    }
                    Map<String, String> assistantResolved = resolveSubjectsFromEntries(
                            AcademicReranker.normalize(msg.content()), subjectEntries);
                    if (assistantResolved.size() == 1) {
                        resolvedSubjects = assistantResolved;
                        break;
                    }
                }
            }
        }

        List<String> combinedThematic = new ArrayList<>(effectiveThematicTerms);
        for (String pt : planTerms) {
            if (!combinedThematic.contains(pt)) combinedThematic.add(pt);
        }
        List<String> focusTerms = resolvedSubjects.isEmpty()
                ? null
                : buildFocusTerms(resolvedSubjects, combinedThematic);
        List<String> entityTerms = focusTerms != null
                ? focusTerms
                : (!planTerms.isEmpty() ? planTerms : (!substantiveTerms.isEmpty() ? substantiveTerms : searchTerms));
        List<String> rankTerms = focusTerms != null
                ? focusTerms
                : (!planTerms.isEmpty() ? planTerms : terms);

        final Map<String, String> targetSubjects = resolvedSubjects;
        final String resolvedSubjectName = formatResolvedSubjectName(resolvedSubjects);
        List<String> guideNeedles = focusTerms != null
                ? focusTerms.stream().filter(t -> !targetSubjects.containsKey(t.toUpperCase(java.util.Locale.ROOT))).toList()
                : (!planTerms.isEmpty() ? planTerms : effectiveThematicTerms);
        Set<String> resolvedAliasTokens = collectResolvedAliasTokens(targetSubjects, subjectEntries);
        List<String> extraTopicTerms = extractExtraTopicTerms(targetSubjects, combinedThematic, resolvedAliasTokens);
        if (extraTopicTerms.isEmpty()
                && !targetSubjects.isEmpty()
                && !isExamMaterialQuery(normalizedQuery)
                && !isClearMaterialSearchQuery(normalizedQuery)
                && !isWorkGroupIntentQuery(normalizedQuery)
                && !isCommissionExchangeQuery(normalizedQuery)
                && !isReviewIntentQuery(normalizedQuery)
                && !asksForProfessorships
                && !prerequisiteQuery
                && normalizedQuery.matches(".*\\b(cuantos?|cuantas?|regimen|evaluacion|evalua|evaluan|se aprueba|obligatorio|obligatorios)\\b.*")) {
            extraTopicTerms = extractExtraTopicTerms(targetSubjects, terms, resolvedAliasTokens);
        }
        List<String> chairTerms = extractChairFilterTerms(plan, resolvedSubjects, resolvedAliasTokens, normalizedQuery);
        boolean strictChairFilter = !resolvedSubjects.isEmpty()
                || (plan.chairOrProfessorQuery() != null && !plan.chairOrProfessorQuery().equals(plan.subjectQuery()));

        switch (intent) {
            case PLATFORM_NAVIGATION, OUT_OF_SCOPE -> {
                return new RetrievalResult(List.of(), false, false);
            }
            case WORK_GROUPS -> {
                boolean explicitSubject = hasExplicitSubjectFilter(targetSubjects, plan);
                List<String> wgTerms = explicitSubject
                        ? (focusTerms != null ? focusTerms : (!planTerms.isEmpty() ? planTerms : thematicTerms))
                        : List.of();
                AcademicContext filterContext = (explicitSubject || !safeContext.hasCurrentCourses()) ? null : safeContext;
                candidates.addAll(fetchOpenWorkGroups(
                        wgTerms, explicitSubject ? targetSubjects : Map.of(), filterContext));
                RetrievalResult ranked = reranker.rankAndFilter(
                        candidates, rankTerms, historyTerms, safeContext, routeResolver, ambiguous);
                return withResolvedSubject(ranked, resolvedSubjectName);
            }
            case COURSE_EXCHANGES -> {
                boolean explicitSubject = hasExplicitSubjectFilter(targetSubjects, plan);
                List<String> exTerms = explicitSubject
                        ? (focusTerms != null ? focusTerms : (!planTerms.isEmpty() ? planTerms : thematicTerms))
                        : List.of();
                AcademicContext filterContext = (explicitSubject || !safeContext.hasCurrentCourses()) ? null : safeContext;
                candidates.addAll(fetchActiveCourseExchanges(
                        exTerms, explicitSubject ? targetSubjects : Map.of(), filterContext));
                RetrievalResult ranked = reranker.rankAndFilter(
                        candidates, rankTerms, historyTerms, safeContext, routeResolver, ambiguous, EXTENDED_MAX_RESULTS);
                return withResolvedSubject(ranked, resolvedSubjectName);
            }
            case PERSONAL_NOTIFICATIONS -> {
                candidates.addAll(fetchPersonalNotificationsSummary(safeContext.userId()));
                rankTerms = List.of();
            }
            case PERSONAL_CONNECTIONS -> {
                candidates.addAll(fetchPersonalConnectionsSummary(safeContext.userId()));
                rankTerms = List.of();
            }
            case PERSONAL_LIBRARY -> {
                candidates.addAll(fetchPersonalLibraryItems(safeContext.userId(), targetSubjects, extraTopicTerms));
                rankTerms = List.of();
            }
            case CAMPUS_MAP -> {
                CampusMapCatalog.MapSearchResult mapResult = CampusMapCatalog.defaultCatalog().search(query);
                if (mapResult.kind() == CampusMapCatalog.MatchKind.NOT_FOUND
                        || mapResult.kind() == CampusMapCatalog.MatchKind.MAP_NAVIGATION
                        || mapResult.candidates().isEmpty()) {
                    return new RetrievalResult(List.of(), false, false, mapResult.missingRoomCode());
                }
                RetrievalResult mapRanked = reranker.rankAndFilter(
                        mapResult.candidates(), List.of(), historyTerms, safeContext, routeResolver, false, 20);
                return withResolvedSubject(mapRanked, mapResult.seriesLabel());
            }
            case ELIGIBILITY_AND_PREREQUISITES -> {
                boolean personalEligibilityQuestion = normalizedQuery.matches(
                        ".*\\b(me faltan|me quedan|puedo cursar|puede cursar|me puedo anotar|puedo anotarme|me puedo inscribir|puedo inscribir|habilitad\\w*|disponibles para cursar|que cursar|que me conviene)\\b.*");
                boolean subjectEnablesQuestion = normalizedQuery.matches(
                        ".*\\b(habilita|destraba|permite cursar|abre)\\b.*") && !personalEligibilityQuestion;
                boolean subjectCreditsQuestion = !academicProfileStatusQuery && !personalEligibilityQuestion
                        && normalizedQuery.contains("credito") && !resolvedSubjects.isEmpty();
                boolean specificSubjectPrereq = (prerequisiteQuery || subjectCreditsQuestion)
                        && !resolvedSubjects.isEmpty()
                        && !personalEligibilityQuestion;
                if (academicProfileStatusQuery) {
                    if (safeContext.complete()) {
                        candidates.addAll(buildAcademicProfileStatusCandidates(safeContext,
                        withAcademicNames(safeContext, subjectNames)));
                        rankTerms = List.of();
                    }
                } else if (isPersonalAcademicPlanRequiredQuery(normalizedQuery) && !safeContext.complete()) {
                    // Sin plan ni situación académica cargados no se puede calcular qué materias puede cursar.
                    return new RetrievalResult(List.of(), false, false);
                } else if (isPersonalAcademicPlanRequiredQuery(normalizedQuery)
                        && !safeContext.hasEligibleSubjects()
                        && resolvedSubjects.isEmpty()) {
                    return new RetrievalResult(List.of(), false, false);
                } else if (specificSubjectPrereq) {
                    List<String> targetCodes = targetSubjects.keySet().stream()
                            .map(c -> c.toLowerCase(java.util.Locale.ROOT))
                            .toList();
                    candidates.addAll(fetchSubjectPrerequisitesByCodes(targetSubjects.keySet(), safeContext));
                    rankTerms = targetCodes;
                    List<CandidateDocument> matchedSections = List.of();
                    if (asksForProfessorships || plan.hasSecondaryIntent(QueryPlan.DomainIntent.SCHEDULES)) {
                        ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                                normalizedQuery, safeContext, false, 0.75, 0.74);
                        matchedSections = bundle.unified();
                    }
                    if (plan.hasSecondaryIntent(QueryPlan.DomainIntent.REVIEWS)) {
                        List<CandidateDocument> guideDocs = enrichGuideCandidatesWithSections(
                                fetchCommunityGuideReviews(guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.80, chairTerms.isEmpty()),
                                matchedSections);
                        List<CandidateDocument> reviews = fetchReviewsForSubjectAndChair(
                                entityTerms, targetSubjects, chairTerms, safeContext, 0.78);
                        NegationFilteredChairs filteredChairs = applyChairScheduleAndNegationFilters(
                                matchedSections, guideDocs, reviews, normalizedQuery);
                        candidates.addAll(filteredChairs.primary());
                        candidates.addAll(filteredChairs.guide());
                        candidates.addAll(filteredChairs.reviews());
                    } else if (!matchedSections.isEmpty()) {
                        candidates.addAll(filterByNegations(matchedSections, normalizedQuery));
                    }
                } else if (subjectEnablesQuestion && resolvedSubjects.isEmpty()) {
                    return new RetrievalResult(List.of(), false, false);
                } else if (prerequisiteQuery && !personalEligibilityQuestion) {
                    if (hasExplicitUncataloguedSubjectMention(normalizedQuery)) {
                        return new RetrievalResult(List.of(), false, false);
                    }
                    List<String> prereqSubjectTerms = extractPrerequisiteSubjectTerms(effectiveThematicTerms);
                    if (prereqSubjectTerms.isEmpty()) {
                        return new RetrievalResult(List.of(), false, false);
                    }
                    candidates.addAll(fetchSubjectPrerequisites(prereqSubjectTerms, safeContext, prereqSubjectTerms.size() >= 2));
                    rankTerms = prereqSubjectTerms;
                } else {
                    if (safeContext.complete() && safeContext.hasEligibleSubjects()) {
                        candidates.addAll(buildEligibleSubjectCandidates(safeContext));
                        if (AcademicReranker.isCourseEligibilityQuery(normalizedQuery)) {
                            rankTerms = List.of();
                        }
                        if (asksForProfessorships) {
                            candidates.addAll(unifyProfessorshipsAndSections(
                                    fetchProfessorshipsForEligibleSubjects(safeContext.materiasHabilitadas()),
                                    fetchCourseSectionsForEligibleSubjects(safeContext.materiasHabilitadas())));
                        }
                    } else {
                        candidates.addAll(fetchSubjects(!substantiveTerms.isEmpty() ? substantiveTerms : entityTerms, safeContext, true, targetSubjects));
                        if (asksForProfessorships) {
                            ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                                    normalizedQuery, safeContext, false, 0.75, 0.74);
                            candidates.addAll(bundle.unified());
                        }
                        if (prerequisiteQuery || plan.subjectQuery() != null) {
                            candidates.addAll(fetchSubjectPrerequisites(entityTerms, safeContext));
                        }
                    }
                }
            }
            case PROFESSORSHIPS -> {
                boolean hasDayOrShiftFilter = hasScheduleDayOrShiftOrNegationFilter(normalizedQuery);
                boolean mentionsCampusOrModality = normalizedQuery.matches(
                        ".*\\b(paseo colon|las heras|sede|virtual\\w*|presencial\\w*|hibrid\\w*)\\b.*");
                boolean conciseListing = chairTerms.isEmpty() && !hasDayOrShiftFilter && !mentionsCampusOrModality;
                ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                        normalizedQuery, safeContext, ambiguous, 0.85, 0.84, conciseListing);
                boolean hasNegations = !extractNegatedTerms(normalizedQuery).isEmpty();
                if (!hasDayOrShiftFilter || !asksExplicitDayWithoutMatch(normalizedQuery, bundle.sections())) {
                    List<CandidateDocument> primaryDocs = toReviewsResources(bundle.unified());
                    List<CandidateDocument> guideDocs = (!conciseListing || hasNegations)
                            ? enrichGuideCandidatesWithSections(
                                    fetchCommunityGuideReviews(guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.86, chairTerms.isEmpty()),
                                    bundle.sections())
                            : List.of();
                    List<CandidateDocument> reviews = hasNegations
                            ? fetchReviewsForSubjectAndChair(entityTerms, targetSubjects, chairTerms, safeContext, 0.82)
                            : List.of();
                    NegationFilteredChairs filtered = applyChairScheduleAndNegationFilters(
                            primaryDocs, guideDocs, reviews, normalizedQuery);
                    candidates.addAll(filtered.primary());
                    if (!conciseListing) {
                        candidates.addAll(filtered.guide());
                        if (candidates.isEmpty() && !hasNegations) {
                            candidates.addAll(filterByNegations(fetchReviewsForSubjectAndChair(
                                    entityTerms, targetSubjects, chairTerms, safeContext, 0.82), normalizedQuery));
                        }
                    }
                }
                if (plan.hasSecondaryIntent(QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES) && !targetSubjects.isEmpty()) {
                    candidates.addAll(fetchSubjectPrerequisitesByCodes(targetSubjects.keySet(), safeContext));
                }
            }
            case SCHEDULES -> {
                boolean schedulesOnly = isStrictSchedulesOnlyQuery(normalizedQuery);
                ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                        normalizedQuery, safeContext, ambiguous, 0.85, 0.84, false, schedulesOnly);
                if (schedulesOnly) {
                    List<CandidateDocument> primaryDocs = toReviewsResources(bundle.unified());
                    boolean hasNegations = !extractNegatedTerms(normalizedQuery).isEmpty();
                    List<CandidateDocument> guideDocs = hasNegations
                            ? fetchCommunityGuideReviews(guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.86, chairTerms.isEmpty())
                            : List.of();
                    List<CandidateDocument> reviews = hasNegations
                            ? fetchReviewsForSubjectAndChair(entityTerms, targetSubjects, chairTerms, safeContext, 0.84)
                            : List.of();
                    candidates.addAll(applyChairScheduleAndNegationFilters(primaryDocs, guideDocs, reviews, normalizedQuery).primary());
                } else if (!bundle.unified().isEmpty() || !asksExplicitDayWithoutMatch(normalizedQuery, bundle.sections())) {
                    List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                            guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.86, chairTerms.isEmpty());
                    List<CandidateDocument> enrichedGuide = enrichGuideCandidatesWithSections(guideDocs, bundle.sections());
                    List<CandidateDocument> reviews = fetchReviewsForSubjectAndChair(
                            entityTerms, targetSubjects, chairTerms, safeContext, 0.84);
                    NegationFilteredChairs filtered = applyChairScheduleAndNegationFilters(
                            toReviewsResources(bundle.unified()), enrichedGuide, reviews, normalizedQuery);
                    List<CandidateDocument> unified = filtered.primary();
                    enrichedGuide = filtered.guide();
                    reviews = filtered.reviews();
                    if (reviews.isEmpty() && (!unified.isEmpty() || !enrichedGuide.isEmpty())) {
                        unified = appendMissingCommunityRatingNote(unified);
                        if (unified.isEmpty()) {
                            enrichedGuide = appendMissingCommunityRatingNote(enrichedGuide);
                        }
                    }
                    candidates.addAll(unified);
                    candidates.addAll(enrichedGuide);
                    candidates.addAll(reviews);
                }
                if (plan.hasSecondaryIntent(QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES) && !targetSubjects.isEmpty()) {
                    candidates.addAll(fetchSubjectPrerequisitesByCodes(targetSubjects.keySet(), safeContext));
                }
            }
            case REVIEWS -> {
                boolean topReviews = targetSubjects.isEmpty()
                        && (plan.chairOrProfessorQuery() == null || plan.chairOrProfessorQuery().isBlank())
                        && thematicTerms.isEmpty();
                List<CandidateDocument> reviews = new ArrayList<>(
                        fetchReviewsForSubjectAndChair(entityTerms, targetSubjects, chairTerms, safeContext, 0.85));
                if (topReviews) {
                    reviews.addAll(fetchTopReviews(safeContext));
                }
                ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                        normalizedQuery, safeContext, ambiguous, 0.80, 0.78, false);
                List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                        guideNeedles, chairTerms, targetSubjects, subjectNames, topReviews, 0.84, chairTerms.isEmpty());
                List<CandidateDocument> enrichedGuide = enrichGuideCandidatesWithSections(guideDocs, bundle.sections());
                NegationFilteredChairs filtered = applyChairScheduleAndNegationFilters(
                        toReviewsResources(bundle.unified()), enrichedGuide, reviews, normalizedQuery);
                List<CandidateDocument> unified = filtered.primary();
                enrichedGuide = filtered.guide();
                reviews = filtered.reviews();
                if (reviews.isEmpty() && (!unified.isEmpty() || !enrichedGuide.isEmpty())) {
                    unified = appendMissingCommunityRatingNote(unified);
                    if (unified.isEmpty()) {
                        enrichedGuide = appendMissingCommunityRatingNote(enrichedGuide);
                    }
                }
                candidates.addAll(reviews);
                candidates.addAll(enrichedGuide);
                candidates.addAll(unified);
                if (plan.hasSecondaryIntent(QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES) && !targetSubjects.isEmpty()) {
                    List<String> targetCodes = targetSubjects.keySet().stream()
                            .map(c -> c.toLowerCase(java.util.Locale.ROOT))
                            .toList();
                    candidates.addAll(fetchSubjectPrerequisites(targetCodes, safeContext));
                }
            }
            case AGENDA -> {
                if (isOpportunityIntentQuery(normalizedQuery)) {
                    java.util.OptionalInt oppMonth = extractCalendarMonth(normalizedQuery);
                    List<String> oppTerms = AcademicReranker.extractSubstantiveTerms(effectiveThematicTerms).stream()
                            .filter(t -> !CALENDAR_MONTH_WORDS.contains(t))
                            .toList();
                    candidates.addAll(fetchOpportunities(oppTerms, oppMonth));
                    if (oppTerms.isEmpty()) {
                        rankTerms = List.of();
                    }
                } else if (isPersonalAgendaQuery(normalizedQuery)) {
                    candidates.addAll(fetchUserEvents(safeContext.userId(), List.of(), false));
                    rankTerms = List.of();
                } else {
                    java.util.OptionalInt requestedMonth = extractCalendarMonth(normalizedQuery);
                    boolean explicitQuarterOrPeriodQuery = normalizedQuery.matches(
                            ".*\\b(?:cuatrimestre|cuatri|1c|2c|inscripcion\\w*|desinscripcion\\w*|prorroga\\w*|excepcion\\w*|parcial\\w*|integradora\\w*|recuperatori\\w*|encuesta\\w*|certificado\\w*|mesa\\w*|receso|feriado|baja)\\b.*");
                    boolean upcomingWindowQuery = requestedMonth.isEmpty()
                            && !explicitQuarterOrPeriodQuery
                            && (isUpcomingEventsQuery(normalizedQuery)
                                || (entityTerms.isEmpty() && targetSubjects.isEmpty()));
                    if (requestedMonth.isPresent()) {
                        candidates.addAll(fetchCalendarEventsByMonth(requestedMonth.getAsInt(), safeContext.userId()));
                        rankTerms = List.of();
                    } else if (upcomingWindowQuery) {
                        candidates.addAll(fetchUpcomingAcademicEvents());
                        candidates.addAll(fetchUserEvents(safeContext.userId(), List.of(), true));
                        rankTerms = List.of();
                    } else if (!targetSubjects.isEmpty()) {
                        // Consulta de fecha específica de una materia (ej. "¿Cuándo es el parcial de Ciencia de Datos?"):
                        // solo busca eventos personales guardados de esa materia, sin inventar ni devolver calendario genérico.
                        candidates.addAll(fetchUserEvents(safeContext.userId(),
                                focusTerms != null ? focusTerms : entityTerms, false));
                    } else {
                        List<String> calendarTerms = extractCalendarSearchTerms(effectiveThematicTerms, normalizedQuery);
                        candidates.addAll(fetchCalendarPeriodEvents(calendarTerms, normalizedQuery));
                        candidates.addAll(fetchUserEvents(safeContext.userId(), calendarTerms, false));
                        rankTerms = calendarTerms;
                    }
                }
            }
            case FORUMS_AND_MATERIALS -> {
                if (isExamMaterialQuery(normalizedQuery)) {
                    if (!targetSubjects.isEmpty()) {
                        candidates.addAll(fetchExamMaterialsForSubjects(targetSubjects.keySet(), normalizedQuery));
                        rankTerms = buildFocusTerms(targetSubjects, List.of());
                    } else if (!effectiveThematicTerms.isEmpty()) {
                        candidates.addAll(fetchExamMaterialsByTerms(effectiveThematicTerms, normalizedQuery));
                    } else if (safeContext.hasCurrentCourses()) {
                        Set<String> currentCodes = new LinkedHashSet<>();
                        if (safeContext.forumSubjectsCursando() != null) currentCodes.addAll(safeContext.forumSubjectsCursando());
                        if (safeContext.materiasCursando() != null) currentCodes.addAll(safeContext.materiasCursando());
                        candidates.addAll(fetchExamMaterialsForSubjects(currentCodes, normalizedQuery));
                    } else {
                        candidates.addAll(fetchExamMaterialsForSubjects(Set.of(), normalizedQuery));
                    }
                } else if (isClearMaterialSearchQuery(normalizedQuery)) {
                    if (!targetSubjects.isEmpty()) {
                        candidates.addAll(fetchStudyMaterialsForSubjects(targetSubjects.keySet(), normalizedQuery, extraTopicTerms));
                        rankTerms = buildFocusTerms(targetSubjects, List.of());
                    } else if (!effectiveThematicTerms.isEmpty()) {
                        candidates.addAll(fetchStudyMaterialsByTerms(effectiveThematicTerms, normalizedQuery));
                    } else if (safeContext.hasCurrentCourses()) {
                        Set<String> currentCodes = new LinkedHashSet<>();
                        if (safeContext.forumSubjectsCursando() != null) currentCodes.addAll(safeContext.forumSubjectsCursando());
                        if (safeContext.materiasCursando() != null) currentCodes.addAll(safeContext.materiasCursando());
                        candidates.addAll(fetchStudyMaterialsForSubjects(currentCodes, normalizedQuery));
                    } else {
                        candidates.addAll(fetchStudyMaterialsForSubjects(Set.of(), normalizedQuery));
                    }
                } else if (!targetSubjects.isEmpty() && !extraTopicTerms.isEmpty()) {
                    // Consulta específica sobre una materia (ej. "¿Se puede promocionar Ciencia de Datos?", "¿Hay algo de Kaggle?"):
                    // busca EXCLUSIVAMENTE contenido de esa materia que coincida con el tema pedido.
                    List<String> expandedTopic = expandTopicSearchTerms(extraTopicTerms);
                    candidates.addAll(fetchPostsAndMaterials(expandedTopic, safeContext, false, targetSubjects));
                    candidates.addAll(fetchReviews(expandedTopic, safeContext, 0.75, targetSubjects));
                    List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                            expandedTopic, chairTerms, targetSubjects, subjectNames, false, 0.78, false);
                    candidates.addAll(guideDocs);
                    if (prerequisiteQuery || (normalizedQuery.contains("credito") && !academicProfileStatusQuery)) {
                        candidates.addAll(fetchSubjectPrerequisitesByCodes(targetSubjects.keySet(), safeContext));
                    }
                    rankTerms = expandedTopic;
                    if (!explicitFollowUp) {
                        historyTerms = List.of();
                    }
                } else {
                    boolean allowAmbiguousCourseFill = ambiguous && targetSubjects.isEmpty() && extraTopicTerms.isEmpty();
                    List<String> postTerms = focusTerms != null ? focusTerms : searchTerms;
                    candidates.addAll(fetchPostsAndMaterials(postTerms, safeContext, allowAmbiguousCourseFill, targetSubjects));
                    candidates.addAll(fetchSubjects(entityTerms, safeContext, allowAmbiguousCourseFill, targetSubjects));
                    ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                            normalizedQuery, safeContext, allowAmbiguousCourseFill, 0.75, 0.74);
                    candidates.addAll(bundle.unified());
                    candidates.addAll(fetchReviews(focusTerms != null ? focusTerms : effectiveThematicTerms, safeContext, 0.75, targetSubjects));
                    if (!targetSubjects.isEmpty() || isGuideIntentQuery(normalizedQuery)) {
                        List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                                guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.78, targetSubjects.isEmpty() || extraTopicTerms.isEmpty());
                        candidates.addAll(enrichGuideCandidatesWithSections(guideDocs, bundle.sections()));
                    }
                    if (prerequisiteQuery && !effectiveThematicTerms.isEmpty()) {
                        candidates.addAll(fetchSubjectPrerequisites(entityTerms, safeContext));
                    }
                    if (targetSubjects.isEmpty() || normalizedQuery.matches(".*\\b(fecha|fechas|evento|eventos|parcial|parciales|examen|examenes|calendario|agenda)\\b.*")) {
                        candidates.addAll(fetchAcademicEvents(focusTerms != null ? focusTerms : searchTerms));
                    }
                    candidates.addAll(fetchWorkGroups(focusTerms != null ? focusTerms : searchTerms, safeContext, targetSubjects));
                }
            }
        }

        if (!targetSubjects.isEmpty()
                && intent != QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES
                && intent != QueryPlan.DomainIntent.AGENDA
                && intent != QueryPlan.DomainIntent.CAMPUS_MAP) {
            candidates = filterCandidatesToSubjects(candidates, targetSubjects, loadSubjectCodeAliases());
        }

        int maxResults = switch (intent) {
            case CAMPUS_MAP -> 20;
            case PROFESSORSHIPS, SCHEDULES, REVIEWS, COURSE_EXCHANGES -> EXTENDED_MAX_RESULTS;
            default -> (plan.hasSecondaryIntent(QueryPlan.DomainIntent.SCHEDULES)
                    || plan.hasSecondaryIntent(QueryPlan.DomainIntent.REVIEWS)
                    || plan.hasSecondaryIntent(QueryPlan.DomainIntent.PROFESSORSHIPS))
                    ? EXTENDED_MAX_RESULTS
                    : AcademicReranker.MAX_RESULTS;
        };
        RetrievalResult ranked = reranker.rankAndFilter(
                candidates, rankTerms, historyTerms, safeContext, routeResolver, ambiguous, maxResults);
        return withResolvedSubject(ranked, resolvedSubjectName);
    }

    private static String formatResolvedSubjectName(Map<String, String> resolvedSubjects) {
        if (resolvedSubjects == null || resolvedSubjects.isEmpty()) {
            return null;
        }
        Map<String, String> uniqueNames = new java.util.LinkedHashMap<>();
        for (String name : resolvedSubjects.values()) {
            if (name != null && !name.isBlank()) {
                uniqueNames.putIfAbsent(AcademicReranker.normalize(name), name.trim());
            }
        }
        return uniqueNames.isEmpty() ? null : String.join(", ", uniqueNames.values());
    }

    private static RetrievalResult withResolvedSubject(RetrievalResult result, String resolvedSubjectName) {
        if (resolvedSubjectName == null || resolvedSubjectName.isBlank()) {
            return result;
        }
        if (result == null) {
            return new RetrievalResult(List.of(), false, false, resolvedSubjectName);
        }
        return new RetrievalResult(
                result.sources(),
                result.hasSufficientContext(),
                result.appliedAcademicBoost(),
                resolvedSubjectName
        );
    }

    private static boolean hasExplicitSubjectFilter(Map<String, String> targetSubjects, QueryPlan plan) {
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            return true;
        }
        if (plan == null || plan.subjectQuery() == null || plan.subjectQuery().isBlank()) {
            return false;
        }
        List<String> subjectTerms = AcademicReranker.extractSubstantiveTerms(
                AcademicReranker.extractThematicTerms(
                        AcademicReranker.extractTerms(plan.subjectQuery(), List.of())));
        return !subjectTerms.isEmpty();
    }

    private record ChairBundle(List<CandidateDocument> unified, List<CandidateDocument> sections) {}

    private ChairBundle fetchChairBundle(List<String> entityTerms,
                                         Map<String, String> targetSubjects,
                                         List<String> chairTerms,
                                         boolean strictChairFilter,
                                         String normalizedQuery,
                                         AcademicContext context,
                                         boolean ambiguous,
                                         double profBaseScore,
                                         double sectionBaseScore) {
        return fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                normalizedQuery, context, ambiguous, profBaseScore, sectionBaseScore, false);
    }

    private ChairBundle fetchChairBundle(List<String> entityTerms,
                                         Map<String, String> targetSubjects,
                                         List<String> chairTerms,
                                         boolean strictChairFilter,
                                         String normalizedQuery,
                                         AcademicContext context,
                                         boolean ambiguous,
                                         double profBaseScore,
                                         double sectionBaseScore,
                                         boolean conciseListing) {
        return fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                normalizedQuery, context, ambiguous, profBaseScore, sectionBaseScore, conciseListing, false);
    }

    private ChairBundle fetchChairBundle(List<String> entityTerms,
                                         Map<String, String> targetSubjects,
                                         List<String> chairTerms,
                                         boolean strictChairFilter,
                                         String normalizedQuery,
                                         AcademicContext context,
                                         boolean ambiguous,
                                         double profBaseScore,
                                         double sectionBaseScore,
                                         boolean conciseListing,
                                         boolean schedulesOnly) {
        List<CandidateDocument> profs;
        List<CandidateDocument> sections;
        if (!chairTerms.isEmpty()) {
            profs = fetchProfessorships(entityTerms, targetSubjects, chairTerms, context, ambiguous, profBaseScore);
            sections = fetchCourseSections(entityTerms, targetSubjects, chairTerms, context, sectionBaseScore);
        } else {
            profs = fetchProfessorships(entityTerms, targetSubjects, List.of(), context, ambiguous, profBaseScore);
            sections = fetchCourseSections(entityTerms, targetSubjects, List.of(), context, sectionBaseScore);
        }
        boolean hasScheduleFilter = extractRequestedWeekdayLabel(normalizedQuery) != null
                || extractRequestedShiftLabel(normalizedQuery) != null;
        if (hasScheduleFilter) {
            List<CandidateDocument> matchedSections = filterSectionsByRequestedDay(sections, normalizedQuery);
            if (matchedSections.isEmpty()) {
                return new ChairBundle(List.of(), List.of());
            }
            List<CandidateDocument> unified = unifyProfessorshipsAndSections(profs, matchedSections, conciseListing, schedulesOnly);
            if (!profs.isEmpty()) {
                Set<String> matchedProfKeys = new LinkedHashSet<>();
                for (CandidateDocument sec : matchedSections) {
                    matchedProfKeys.addAll(extractSectionProfessorTokens(sec));
                }
                List<CandidateDocument> filteredUnified = new ArrayList<>();
                for (CandidateDocument doc : unified) {
                    if (doc == null) continue;
                    if (doc.resourceKind() == ResourceKind.PROFESSORSHIP) {
                        Set<String> chairSurnames = extractChairSurnameTokens(doc);
                        boolean hasSectionDetail = doc.bodyOrSnippet() != null && doc.bodyOrSnippet().contains("Comisión ");
                        if (hasSectionDetail || chairSurnames.stream().anyMatch(matchedProfKeys::contains)) {
                            filteredUnified.add(doc);
                        }
                    } else {
                        filteredUnified.add(doc);
                    }
                }
                unified = filteredUnified;
            }
            return new ChairBundle(unified, matchedSections);
        }
        return new ChairBundle(unifyProfessorshipsAndSections(profs, sections, conciseListing, schedulesOnly), sections);
    }

    private static List<String> extractChairFilterTerms(QueryPlan plan,
                                                        Map<String, String> resolvedSubjects,
                                                        Set<String> resolvedAliasTokens,
                                                        String normalizedQuery) {
        Set<String> subjectTokens = collectSubjectNameTokens(resolvedSubjects);
        if (resolvedAliasTokens != null) {
            subjectTokens.addAll(resolvedAliasTokens);
        }
        Set<String> ignoredQueryWords = new LinkedHashSet<>(Set.of(
                "hoy", "ayer", "ahora", "dicta", "dictan", "cursa", "cursan", "tiene", "tienen",
                "suma", "suman", "vale", "valen", "otorga", "otorgan", "creditos", "credito",
                "atiende", "atienden", "consultas", "consulta", "fuera", "clase", "clases",
                "manana", "mananas", "tarde", "tardes", "noche", "noches",
                "nocturno", "nocturnos", "nocturna", "nocturnas",
                "matutino", "matutinos", "matutina", "matutinas",
                "vespertino", "vespertinos", "vespertina", "vespertinas",
                "virtual", "virtuales", "presencial", "presenciales",
                "hibrido", "hibrida", "hibridos", "hibridas", "online", "distancia",
                "paseo", "colon", "heras", "sede", "sedes", "campus",
                "teoria", "teorica", "teoricas", "teorico", "teoricos",
                "practica", "practicas", "practico", "practicos",
                "obligatoria", "obligatorio", "obligatorias", "obligatorios",
                "grabada", "grabadas", "grabado", "grabados",
                "puntaje", "calificacion", "estrellas", "dificultad", "carga", "horaria",
                "buen", "buena", "buenos", "buenas", "mejor", "mejores", "peor", "peores",
                "facil", "faciles", "dificil", "dificiles", "recomendable", "recomendables",
                "cursada", "cursadas", "modalidad", "modalidades",
                "pide", "piden", "usa", "usan", "toma", "toman", "ven", "ve",
                "hace", "hacen", "incluye", "incluyen", "requiere", "requieren",
                "correlativa", "correlativas", "correlatividad", "correlatividades",
                "lunes", "martes", "miercoles", "jueves", "viernes", "sabado", "sabados", "domingo", "domingos"));
        ignoredQueryWords.addAll(extractNegatedTerms(normalizedQuery));
        Set<String> phraseStopTokens = Set.of(
                "de", "del", "en", "y", "o", "sobre", "con", "sin", "los", "las", "el", "la",
                "para", "por", "que", "a", "al", "se");
        List<String> out = new ArrayList<>();
        if (normalizedQuery != null && !normalizedQuery.isBlank()) {
            var explicitChair = java.util.regex.Pattern.compile(
                    "\\b(?:catedras?|profesor(?:a|es)?|profe|docentes?)\\s+(?:de\\s+|del\\s+|el\\s+|la\\s+)?"
                            + "([a-z]{2,}(?:\\s+[a-z]{2,}){0,3})")
                    .matcher(normalizedQuery);
            Set<String> generic = Set.of(
                    "mas", "mejor", "mejores", "virtual", "virtuales", "presencial", "presenciales",
                    "recomendada", "recomendadas", "recomendas", "recomiendas", "disponible", "disponibles",
                    "conviene", "convienen", "elijo", "elegir", "anoto", "anotar", "valen", "vale", "son");
            while (explicitChair.find()) {
                String[] rawTokens = explicitChair.group(1).split("\\s+");
                for (String rawTok : rawTokens) {
                    if (phraseStopTokens.contains(rawTok) || generic.contains(rawTok)
                            || ignoredQueryWords.contains(rawTok)
                            || matchesSubjectTokenOrTypo(rawTok, subjectTokens)
                            || isSubjectCodeLike(rawTok)) {
                        break;
                    }
                    List<String> valid = AcademicReranker.extractSubstantiveTerms(
                            AcademicReranker.extractThematicTerms(
                                    AcademicReranker.extractTerms(rawTok, List.of())));
                    if (valid.isEmpty()) {
                        break;
                    }
                    for (String term : valid) {
                        if (!generic.contains(term) && !ignoredQueryWords.contains(term)
                                && !matchesSubjectTokenOrTypo(term, subjectTokens)
                                && !isSubjectCodeLike(term) && !out.contains(term)) {
                            out.add(term);
                        }
                    }
                }
            }
        }
        if (out.isEmpty() && plan != null && plan.chairOrProfessorQuery() != null && !plan.chairOrProfessorQuery().isBlank()) {
            List<String> extracted = AcademicReranker.extractSubstantiveTerms(
                    AcademicReranker.extractThematicTerms(
                            AcademicReranker.extractTerms(plan.chairOrProfessorQuery(), List.of())));
            for (String term : extracted) {
                if (!matchesSubjectTokenOrTypo(term, subjectTokens) && !ignoredQueryWords.contains(term)
                        && !isSubjectCodeLike(term) && !out.contains(term)) {
                    out.add(term);
                }
            }
        }
        return List.copyOf(out);
    }

    private static boolean matchesSubjectTokenOrTypo(String token, Set<String> subjectTokens) {
        if (token == null || subjectTokens == null || subjectTokens.isEmpty()) {
            return false;
        }
        if (subjectTokens.contains(token)) {
            return true;
        }
        if (token.length() < 5) {
            return false;
        }
        for (String sTok : subjectTokens) {
            if (sTok.length() >= 5 && SubjectFuzzyMatcher.damerauLevenshtein(sTok, token, 2) <= 2) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSubjectCodeLike(String token) {
        return token != null && (token.matches("^(?:ta|tb|tc|cb|td)\\d{2,4}$")
                || token.matches("^p23\\w*$")
                || token.matches("^\\d{2}\\.\\d{2}$"));
    }

    private static boolean hasUncataloguedSubjectCodeMention(String normalizedQuery, Map<String, String> resolvedSubjects) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        var m = java.util.regex.Pattern.compile("\\b((?:ta|tb|tc|cb|td)\\d{2,4}|p23(?:[-\\s]+[a-z0-9]+|[a-z0-9]+)|(?:6[0-9]|7[0-9]|8[0-9]|9[0-9])\\.\\d{2})\\b").matcher(normalizedQuery);
        while (m.find()) {
            String raw = m.group(1).toUpperCase(java.util.Locale.ROOT);
            String normalizedCode = raw.replaceAll("\\s+", "-");
            if (resolvedSubjects == null
                    || (!resolvedSubjects.containsKey(raw) && !resolvedSubjects.containsKey(normalizedCode))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasUncataloguedModifiedSubject(String normalizedQuery, List<NormalizedSubjectEntry> entries) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || entries == null || entries.isEmpty()) {
            return false;
        }
        List<SubjectFuzzyMatcher.Entry> fuzzyEntries = entries.stream()
                .map(e -> new SubjectFuzzyMatcher.Entry(e.code(), e.name(), e.normName(), e.normCode(), e.normNameTokens()))
                .toList();
        return SubjectFuzzyMatcher.hasUncataloguedModifiedSubject(normalizedQuery, fuzzyEntries);
    }

    private static Set<String> collectSubjectNameTokens(Map<String, String> resolved) {
        Set<String> tokens = new LinkedHashSet<>();
        if (resolved == null || resolved.isEmpty()) return tokens;
        for (Map.Entry<String, String> e : resolved.entrySet()) {
            tokens.add(e.getKey().toLowerCase(java.util.Locale.ROOT));
            for (String tok : AcademicReranker.normalize(e.getValue()).split("\\s+")) {
                if (!tok.isBlank()) tokens.add(tok);
            }
            for (String tok : AcademicReranker.normalize(e.getKey()).split("\\s+")) {
                if (!tok.isBlank()) tokens.add(tok);
            }
        }
        return tokens;
    }

    private static List<String> extractPlanTerms(QueryPlan plan) {
        if (plan == null) return List.of();
        Set<String> out = new LinkedHashSet<>();
        if (plan.subjectQuery() != null && !plan.subjectQuery().isBlank()) {
            out.addAll(AcademicReranker.extractThematicTerms(
                    AcademicReranker.extractTerms(plan.subjectQuery(), List.of())));
        }
        if (plan.chairOrProfessorQuery() != null && !plan.chairOrProfessorQuery().isBlank()) {
            out.addAll(AcademicReranker.extractThematicTerms(
                    AcademicReranker.extractTerms(plan.chairOrProfessorQuery(), List.of())));
        }
        List<String> list = List.copyOf(out);
        List<String> sub = AcademicReranker.extractSubstantiveTerms(list);
        return sub.isEmpty() ? list : sub;
    }

    /** Todas las materias (código -> nombre) para cruzar nombres mencionados con códigos como TA047. */
    private Map<String, String> loadSubjectNames() {
        return loadSubjectCatalog().subjectNames();
    }

    private SubjectCatalogCache loadSubjectCatalog() {
        long now = System.currentTimeMillis();
        SubjectCatalogCache cached = subjectCatalogCache;
        if (cached != null && now < cached.expiresAtMillis()) {
            return cached;
        }
        try {
            List<Map.Entry<String, String>> rows = jdbc.query(
                    "SELECT DISTINCT code, name FROM academic_subjects",
                    (rs, i) -> Map.entry(rs.getString("code"), rs.getString("name")));
            Map<String, String> out = new java.util.LinkedHashMap<>();
            if (rows != null) {
                for (Map.Entry<String, String> row : rows) {
                    if (row != null && row.getKey() != null && row.getValue() != null) {
                        out.putIfAbsent(row.getKey(), row.getValue());
                    }
                }
            }
            List<NormalizedSubjectEntry> entries = new ArrayList<>(buildNormalizedSubjectEntries(out));
            try {
                List<NormalizedSubjectEntry> aliasEntries = jdbc.query(
                        "SELECT fsc.code AS alias_code, COALESCE(s.code, fsc.forum_subject_code) AS canonical_code, "
                                + "COALESCE(s.name, fs.name) AS subject_name "
                                + "FROM forum_subject_codes fsc "
                                + "LEFT JOIN academic_subjects s ON upper(s.code) = upper(fsc.forum_subject_code) "
                                + "LEFT JOIN forum_subjects fs ON upper(fs.code) = upper(fsc.forum_subject_code)",
                        (rs, i) -> {
                            String aliasCode = rs.getString("alias_code");
                            String canonical = rs.getString("canonical_code");
                            String subjectName = rs.getString("subject_name");
                            if (aliasCode == null || canonical == null || subjectName == null) return null;
                            String normName = AcademicReranker.normalize(subjectName);
                            String normCode = AcademicReranker.normalize(aliasCode);
                            Set<String> tokens = normName.isBlank()
                                    ? Set.of()
                                    : Set.copyOf(java.util.Arrays.asList(normName.split("\\s+")));
                            return new NormalizedSubjectEntry(canonical, subjectName, normName, normCode, tokens);
                        });
                if (aliasEntries != null) {
                    for (NormalizedSubjectEntry entry : aliasEntries) {
                        if (entry != null) entries.add(entry);
                    }
                }
            } catch (Exception ignored) {
            }
            SubjectCatalogCache fresh = new SubjectCatalogCache(Map.copyOf(out), List.copyOf(entries), now + STATIC_CACHE_TTL_MS);
            if (!out.isEmpty()) {
                subjectCatalogCache = fresh;
            }
            return fresh;
        } catch (Exception e) {
            log.warn("Error cargando materias para el asistente: {}", e.getMessage());
            return new SubjectCatalogCache(Map.of(), List.of(), 0L);
        }
    }

    private static List<NormalizedSubjectEntry> buildNormalizedSubjectEntries(Map<String, String> subjectNames) {
        if (subjectNames == null || subjectNames.isEmpty()) {
            return List.of();
        }
        List<NormalizedSubjectEntry> entries = new ArrayList<>(subjectNames.size());
        for (Map.Entry<String, String> e : subjectNames.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            addNormalizedSubjectEntry(entries, e.getKey(), e.getValue(), e.getValue());
            String shortName = SubjectFuzzyMatcher.shortNameWithoutParentheses(e.getValue());
            if (shortName != null) {
                addNormalizedSubjectEntry(entries, e.getKey(), e.getValue(), shortName);
            }
            for (String alias : SubjectFuzzyMatcher.colloquialAliasesFor(e.getValue())) {
                addNormalizedSubjectEntry(entries, e.getKey(), e.getValue(), alias);
            }
        }
        return List.copyOf(entries);
    }

    private static void addNormalizedSubjectEntry(List<NormalizedSubjectEntry> entries,
                                                  String code,
                                                  String displayName,
                                                  String matchName) {
        String normName = AcademicReranker.normalize(matchName);
        String normCode = AcademicReranker.normalize(code);
        Set<String> tokens = normName.isBlank()
                ? Set.of()
                : Set.copyOf(java.util.Arrays.asList(normName.split("\\s+")));
        entries.add(new NormalizedSubjectEntry(code, displayName, normName, normCode, tokens));
    }

    /**
     * Materias cuyo nombre completo (o código) aparece en la consulta. Si un nombre contiene a otro
     * (p. ej. "Análisis Matemático" dentro de "Análisis Matemático II") se conserva el más específico.
     */
    static Map<String, String> resolveSubjectsByName(String normalizedQuery, Map<String, String> subjectNames) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || subjectNames == null || subjectNames.isEmpty()) {
            return Map.of();
        }
        return resolveSubjectsFromEntries(normalizedQuery, buildNormalizedSubjectEntries(subjectNames));
    }

    private static Map<String, String> resolveSubjectsFromEntries(
            String normalizedQuery,
            List<NormalizedSubjectEntry> entries) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || entries == null || entries.isEmpty()) {
            return Map.of();
        }
        List<SubjectFuzzyMatcher.Entry> fuzzyEntries = entries.stream()
                .map(e -> new SubjectFuzzyMatcher.Entry(e.code(), e.name(), e.normName(), e.normCode(), e.normNameTokens()))
                .toList();
        if (hasExplicitUncataloguedSubjectMention(normalizedQuery)
                || hasUncataloguedSubjectCodeMention(normalizedQuery, Map.of())) {
            // Permite resolver otras materias reales en consultas mixtas (p. ej. "TA099 y CB002"),
            // pero bloquea si el resultado hubiera sido solo el match falso del nombre no catalogado.
            Map<String, String> exactOnly = SubjectFuzzyMatcher.resolveSubjects(normalizedQuery, fuzzyEntries);
            return exactOnly;
        }
        return SubjectFuzzyMatcher.resolveSubjects(normalizedQuery, fuzzyEntries);
    }

    /** Códigos de materia resueltos (en minúscula) + términos que no forman parte del nombre de la materia. */
    private static List<String> buildFocusTerms(Map<String, String> resolved, List<String> thematicTerms) {
        Set<String> nameTokens = new LinkedHashSet<>();
        Set<String> out = new LinkedHashSet<>();
        for (Map.Entry<String, String> e : resolved.entrySet()) {
            out.add(e.getKey().toLowerCase(java.util.Locale.ROOT));
            nameTokens.addAll(List.of(AcademicReranker.normalize(e.getValue()).split("\\s+")));
            nameTokens.addAll(List.of(AcademicReranker.normalize(e.getKey()).split("\\s+")));
        }
        for (String term : thematicTerms) {
            if (term != null && !nameTokens.contains(term)) out.add(term);
        }
        return List.copyOf(out);
    }

    public record PlatformNavigationTarget(String answer, PlatformAction action) {}

    private static PlatformNavigationTarget buildProfileNavigationTarget(String normalizedQuery) {
        boolean mentionsPersonalInfo = normalizedQuery.matches(".*\\b(datos personales|mis datos|informacion personal|mi informacion|mi contexto|contexto personal|contexto|perfil|carrera|padron|telefono|nombre|apellido|redes?|bio|biografia|sobre mi)\\b.*");
        boolean mentionsAvatar = normalizedQuery.matches(".*\\b(avatar|foto)\\b.*");
        boolean mentionsInterests = normalizedQuery.matches(".*\\b(intereses?|preferencias?)\\b.*");

        String answer;
        if (mentionsInterests && !mentionsPersonalInfo && !mentionsAvatar) {
            answer = "Podés editar tus intereses y preferencias desde la sección **Datos personales** de tu perfil en **FIUBA Connect**: "
                    + "bajá hasta el bloque **Intereses y preferencias**, hacé clic en **Editar**, ajustá tus temas y presioná **Guardar cambios**.";
        } else if (mentionsAvatar && !mentionsPersonalInfo && !mentionsInterests) {
            answer = "Podés cambiar tu avatar o subir una foto propia desde la sección **Datos personales** de tu perfil en **FIUBA Connect**: "
                    + "bajá hasta el bloque **Mi avatar**, hacé clic en **Editar**, elegí un estilo o subí una imagen desde tu dispositivo y presioná **Guardar cambios**.";
        } else {
            answer = "Podés editar tu información personal, avatar e intereses desde la sección **Datos personales** de tu perfil en **FIUBA Connect**:\n\n"
                    + "- **Información personal y redes**: en el bloque superior hacé clic en **Editar** para actualizar nombre, apellido, padrón, carrera, teléfono, descripción (**Sobre mí**) y **Redes sociales**.\n"
                    + "- **Intereses y preferencias**: bajá al bloque **Intereses y preferencias**, hacé clic en **Editar**, ajustá tus selecciones y presioná **Guardar cambios**.\n"
                    + "- **Avatar o foto**: bajá al bloque **Mi avatar**, hacé clic en **Editar**, personalizá tu avatar o subí una foto desde tu dispositivo y presioná **Guardar cambios**.";
        }
        return new PlatformNavigationTarget(
                answer,
                new PlatformAction("Editar perfil y datos personales", "Actualizá tu información personal, avatar, intereses y redes.", "/perfil/datos-personales", PlatformActionType.EDIT_PROFILE)
        );
    }

        private static final String MATERIAL_WORD =
            "(?:material|materiales|apuntes?|parcial|parciales|final|finales|resumen|resumenes|guias?|archivos?|pdf|machetes?|zip|codigo|codigos|ejercicios?)";

    /** Intención de aportar material a la plataforma, con distintas redacciones ("pasar un apunte a la página"). */
    public static boolean isUploadMaterialIntent(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        if (normalizedQuery.matches(".*\\b(?:subir|subo|sube|cargar|cargo|compartir|comparto|aportar|aporto|adjuntar|adjunto|publicar|publico)\\b.*\\b"
                + MATERIAL_WORD + "\\b.*")) {
            return true;
        }
        if (normalizedQuery.matches(".*\\b(?:pasar|paso|mandar|mando|enviar|envio|dejar|dejo|poner|pongo|agregar|agrego|sumar|sumo)\\b.*\\b"
                + MATERIAL_WORD + "\\b.*\\b(?:pagina|plataforma|sitio|web|app|foro|foros|connect|demas|otros|comunidad|companeros)\\b.*")) {
            return true;
        }
        if (normalizedQuery.matches(".*\\b" + MATERIAL_WORD + "\\b.*\\b(?:pasar|paso|mandar|mando|enviar|envio|dejar|dejo|poner|pongo|agregar|agrego|sumar|sumo|subir|subo|compartir|comparto|aportar|aporto)\\b.*\\b(?:pagina|plataforma|sitio|web|app|foro|foros|connect|demas|otros|comunidad|companeros)\\b.*")) {
            return true;
        }
        if (normalizedQuery.matches(".*\\b" + MATERIAL_WORD + "\\b.*")
                && normalizedQuery.matches(".*\\bpara que\\b.*\\b(?:vean|usen|accedan|puedan|lean)\\b.*")) {
            return true;
        }
        return normalizedQuery.matches(".*\\bpara que (?:otros|otras|los demas|todos|mis companeros|la comunidad|los companeros)\\b.*\\b(?:vean|usen|accedan|puedan|tengan|lean)\\b.*")
                && normalizedQuery.matches(".*\\b" + MATERIAL_WORD + "\\b.*")
                || normalizedQuery.matches(".*\\b(?:otros|otras|los demas|todos|mis companeros|la comunidad)\\b.*\\b(?:vean|usen|accedan|puedan ver)\\b.*\\b"
                + MATERIAL_WORD + "\\b.*");
    }

    public static PlatformNavigationTarget resolvePlatformNavigation(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isExternalOutOfScopeQuery(normalizedQuery)) {
            return null;
        }
        if (normalizedQuery.matches(".*\\b(planificador|combin(?:ar|o|acion)\\b.*\\b(?:horarios?|comision\\w*|materias?|cursada)|planific\\w*.*\\b(cursada|cuatrimestre|horarios?|materias?)\\b|(?:armar|armo|armamos) (?:mis? |las? |los? |la |el )?(?:cursada|cuatrimestre|horarios?)|\\b(donde|como)\\b.*\\bplanific\\w*|(?:no )?se (?:me )?(?:pise[ns]?|superponga[ns]?|choque[ns]?)\\b.*\\b(?:ninguna |alguna |las |los |mis )?(?:clase\\w*|comision\\w*|horario\\w*|teorica\\w*|practica\\w*|materia\\w*)|(?:clase\\w*|comision\\w*|horario\\w*|teorica\\w*|practica\\w*)\\b.*\\b(?:no )?se (?:me )?(?:pise[ns]?|superponga[ns]?|choque[ns]?))\\b.*")
                && !isCommissionExchangeQuery(normalizedQuery)) {
            return new PlatformNavigationTarget(
                    "Podés planificar tu cursada, combinar horarios y elegir comisiones sin superposiciones desde la sección **Planificador** de FIUBA Connect.",
                    new PlatformAction("Armar mi cursada", "Planificá horarios y comisiones del cuatrimestre.", "/planificador", PlatformActionType.PLAN_SCHEDULE)
            );
        }
        if (normalizedQuery.matches(".*\\b(mi biblioteca|en la biblioteca|biblioteca personal|guardad[oa]s? en (?:mi |la )?biblioteca|guarde en (?:mi |la )?biblioteca|mis favoritos|guardad[oa]s? en favoritos|guarde en favoritos|mis apuntes guardados|materiales? guardados?)\\b.*")
                && !isPersonalLibraryQuery(normalizedQuery)
                && !CampusMapCatalog.isCampusMapQuery(normalizedQuery.replaceAll("\\b(?:mi|la) biblioteca\\b", ""))) {
            return new PlatformNavigationTarget(
                    "Podés consultar, organizar y subir tus apuntes propios, enlaces y publicaciones guardadas del foro desde la sección **Mi biblioteca** de FIUBA Connect.",
                    new PlatformAction("Ir a Mi biblioteca", "Revisá tus apuntes, archivos, enlaces y publicaciones guardadas.", "/biblioteca", PlatformActionType.VIEW_LIBRARY)
            );
        }
        if (normalizedQuery.matches(".*\\b(mi actividad|historial de actividad|mis publicaciones|mis posts|que publique|(?:publicaciones|posts) (?:que )?hice(?: en el foro)?|mis comentarios|mis aportes)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés consultar el historial cronológico de tus publicaciones, comentarios, archivos subidos e intercambios desde la sección **Mi actividad** de FIUBA Connect.",
                    new PlatformAction("Ver mi actividad", "Consultá tu historial de publicaciones, comentarios e intercambios.", "/actividad", PlatformActionType.VIEW_ACTIVITY)
            );
        }
        if (normalizedQuery.matches(".*\\b(mis mensajes|mensajes privados|mensajes sin leer|tengo mensajes|alguien me (?:escribio|mando(?: un)? mensaje)|me mandaron(?: un)? mensaje|mis chats|bandeja de mensajes)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés revisar y responder tus conversaciones privadas con otros estudiantes desde la sección **Mensajes** en **Conexiones** de FIUBA Connect.",
                    new PlatformAction("Ir a Mensajes", "Revisá tus conversaciones privadas con otros estudiantes.", "/conexiones/chat", PlatformActionType.VIEW_CHAT)
            );
        }
        if (normalizedQuery.matches(".*\\b(configur\\w*|preferencias?|desactiv\\w*|activ\\w*|silenci\\w*|pausar).*\\b(notificacion\\w*|alertas?|avisos?|espacios? seguidos?)\\b.*")
                || normalizedQuery.matches(".*\\b(notificacion\\w*|espacios? seguidos?)\\b.*\\b(configur\\w*|preferencias?|donde|como|activar|desactivar|silenciar)\\b.*")
                || normalizedQuery.matches(".*\\b(dejar de )?seguir (una? )?(materia|catedra|foro)\\b.*\\b(donde|como)\\b.*")
                || normalizedQuery.matches(".*\\b(donde|como)\\b.*\\b(dejar de )?seguir (una? )?(materia|catedra|foro)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés configurar tus notificaciones y administrar las materias y cátedras que seguís desde la sección **Notificaciones** de FIUBA Connect.",
                    new PlatformAction("Ir a Notificaciones", "Configurá tus notificaciones y espacios seguidos.", FrontendSourceRouteResolver.notificationsRoute(true), PlatformActionType.VIEW_NOTIFICATIONS)
            );
        }
        if (!normalizedQuery.matches(".*\\b(notificacion\\w*|alertas?|avisos?)\\b.*")
                && (normalizedQuery.matches(".*\\b(edito|editar|edita|modifico|modificar|modifica|actualizo|actualizar|actualiza|cambio|cambiar|cambia|completo|completar|personalizo|personalizar)\\b.*\\b(perfil|datos personales|mis datos|informacion personal|mi informacion|mi contexto|contexto personal|contexto|foto|avatar|intereses?|preferencias?|redes?|bio|biografia|carrera|padron|telefono|nombre|apellido)\\b.*")
                || normalizedQuery.matches(".*\\b(datos personales|mis datos|informacion personal|mi informacion|mi contexto|contexto personal|mi perfil|avatar|intereses?)\\b.*\\b(donde|como|edito|editar|modifico|modificar|actualizo|actualizar|cambio|cambiar|veo|ver|consulto|consultar|subo|subir)\\b.*")
                || normalizedQuery.matches("^(datos personales|mi perfil|mi informacion|mis datos|mi contexto|contexto personal|mi avatar|mis intereses|intereses y preferencias)$"))) {
            return buildProfileNavigationTarget(normalizedQuery);
        }
        if (CampusMapCatalog.isCampusMapOnboardingQuery(normalizedQuery)) {
            return new PlatformNavigationTarget(
                    "Podés buscar aulas, laboratorios, departamentos y servicios de Sede Paseo Colón desde la sección **Mapa de la facultad** en **Vida universitaria** de FIUBA Connect.\n\n"
                            + "Ahí vas a encontrar los planos interactivos piso por piso con buscador inteligente, filtros por categoría y selector vertical de niveles.",
                    new PlatformAction(
                            "Ver mapa de la facultad",
                            "Explorá los planos piso por piso y buscá aulas, laboratorios o departamentos.",
                            "/vida-universitaria/mapa",
                            PlatformActionType.VIEW_CAMPUS_MAP
                    )
            );
        }
        if (normalizedQuery.matches(".*\\b(encontrar|buscar|busco|conocer|ver|donde|como)\\b.*\\b(companer\\w*|gente|estudiantes?)\\b.*")
                && !isCommissionExchangeQuery(normalizedQuery)
                && !isWorkGroupIntentQuery(normalizedQuery)
                && !normalizedQuery.matches(".*\\b(llamad[oa]|se llama)\\b.*")
                && !normalizedQuery.matches(".*\\b(telefono|mail|correo|email|dni|padron|notas?|promedio|solicitud\\w*)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Para encontrar compañeros en **FIUBA Connect** podés usar dos secciones según lo que necesites:\n\n"
                            + "- **Conexiones**: explorá compañeros sugeridos o buscá estudiantes por nombre, carrera o intereses.\n"
                            + "- **Grupos de Trabajo**: si buscás armar equipo para el TP de una materia puntual.\n\n"
                            + "También podés pedirme directamente por un nombre (por ejemplo, *\"buscá a Lucía Gómez\"*) y te paso su perfil.",
                    new PlatformAction("Ir a Conexiones", "Explorá compañeros sugeridos y buscá estudiantes.", "/conexiones", PlatformActionType.VIEW_CONNECTIONS)
            );
        }
        boolean asksWhereOrHowToUse = normalizedQuery.matches(".*\\b(donde|en que seccion|que seccion|pasos para|como (hago|puedo|veo|miro|consulto|reviso|agrego|sumo|anoto|armo|busco|encuentro|subo|cargo|comparto|aporto|publico|dejo|escribo|creo|edito|modifico|actualizo|cambio|personalizo|califico|realizo|gestiono|uso)|como se (crea|publica|sube|carga|comparte|edita|cambia|actualiza|hace|usa)|hay alguna seccion|tiene alguna seccion|(?:quiero|queria|quisiera|necesito|me gustaria|puedo|podria|voy a|quiero poder|tengo ganas de|como hago para|hay forma de) (?:subir|compartir|aportar|cargar|adjuntar|publicar|pasar|mandar|enviar|dejar|poner|agregar|sumar)\\b.*\\b(?:material\\w*|apuntes?|resumen\\w*|parciales?|finales?|guias?|archivos?|pdf))\\b.*")
                && !normalizedQuery.contains("donde se cursa")
                && !normalizedQuery.contains("donde cursa");
        asksWhereOrHowToUse = asksWhereOrHowToUse || isUploadMaterialIntent(normalizedQuery)
                || normalizedQuery.matches(".*\\b(?:quiero|necesito|puedo|podria|como hago para|donde)\\b.*\\b(?:cargar|agregar|registrar|marcar|actualizar|completar)\\b.*\\bmaterias?\\b.*");
        if (!asksWhereOrHowToUse) {
            return null;
        }
        if (normalizedQuery.matches(".*\\b(notificacion\\w*|alertas?|avisos?|espacios? seguidos?)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés ver tus avisos recientes, configurar tus notificaciones y administrar las materias o cátedras que seguís desde la sección **Notificaciones** de FIUBA Connect.",
                    new PlatformAction("Ir a Notificaciones", "Configurá tus notificaciones y espacios seguidos.", FrontendSourceRouteResolver.notificationsRoute(true), PlatformActionType.VIEW_NOTIFICATIONS)
            );
        }
        if (normalizedQuery.matches(".*\\b(mi perfil|perfil|datos personales|mis datos|informacion personal|mi informacion|mi contexto|contexto personal|foto de perfil|avatar|intereses?|redes sociales)\\b.*")) {
            return buildProfileNavigationTarget(normalizedQuery);
        }
        if (normalizedQuery.matches(".*\\b(conexiones?|solicitudes? de conexion|companeros? sugeridos?|matches?|red de contactos?)\\b.*")
                && !isCommissionExchangeQuery(normalizedQuery)
                && !normalizedQuery.matches(".*\\b(grupos?|tp|tps|trabajo)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés gestionar tus solicitudes de conexión, ver compañeros sugeridos y explorar tus contactos desde la sección **Conexiones** de FIUBA Connect.",
                    new PlatformAction("Ir a Conexiones", "Gestioná tus solicitudes y descubrí nuevos compañeros.", "/conexiones", PlatformActionType.VIEW_CONNECTIONS)
            );
        }
        if (normalizedQuery.matches(".*\\b(situacion academica|(mi )?plan( de estudios)?|materias? aprobadas?|materias? (?:que )?(?:ya )?(?:aprobe|curse|rendi)|avance de (la )?carrera|historial academico|creditos aprobados?|correlativas|mi promedio|mis notas|promedio de notas)\\b.*")
                && !normalizedQuery.matches(".*\\bque correlativas (necesito|tiene|requiere)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés revisar tu avance de carrera, materias aprobadas, créditos y correlativas desde la sección **Situación Académica** de FIUBA Connect.",
                    new PlatformAction("Ver situación académica", "Revisá tus materias aprobadas, correlativas y cuáles podés cursar.", "/situacion-academica", PlatformActionType.VIEW_ACADEMIC_STATUS)
            );
        }
        if (normalizedQuery.matches(".*\\b(reviews?|resenas?|opiniones?|puntajes?|calificar.*(catedra|docente|profe))\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés leer calificaciones de otros estudiantes y dejar tu opinión desde la sección **Reviews de docentes y cátedras** en Vida Universitaria de FIUBA Connect.",
                    new PlatformAction("Ver reviews de docentes y cátedras", "Leé las opiniones de otros estudiantes sobre docentes y cátedras.", "/vida-universitaria/reviews", PlatformActionType.VIEW_REVIEWS)
            );
        }
        if (normalizedQuery.matches(".*\\b(mapa( de la facultad)?|plano(s)?( de la facultad)?)\\b.*")
                && !normalizedQuery.matches(".*\\b(aula|aulas|gabinete|biblioteca|comedor|departamento|salon|banos?|bano|[1-5]\\d{2}|e\\d{1,2}|l\\d{1,2})\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés consultar los planos piso por piso y buscar aulas, laboratorios y espacios de la sede Paseo Colón desde la sección **Mapa de la facultad** en Vida Universitaria de FIUBA Connect.",
                    new PlatformAction("Ver mapa de la facultad", "Explorá los planos piso por piso de Sede Paseo Colón.", "/vida-universitaria/mapa", PlatformActionType.VIEW_CAMPUS_MAP)
            );
        }
        if (normalizedQuery.matches(".*\\b(oportunidades?|talleres?|taller|charlas?|actividades?|pasantias?|becas?|ferias?|seminarios?|jornadas?)\\b.*")
                && !isWorkGroupIntentQuery(normalizedQuery)
                && !normalizedQuery.contains("taller de mecanica")
                && !CampusMapCatalog.isCampusMapQuery(normalizedQuery)) {
            return new PlatformNavigationTarget(
                    "Podés consultar las oportunidades, charlas, talleres y actividades vigentes desde la solapa **Oportunidades** de la sección **Agenda académica** en FIUBA Connect.",
                    new PlatformAction("Ver oportunidades en Agenda", "Explorá charlas, talleres y actividades vigentes.", FrontendSourceRouteResolver.agendaRoute(true, false), PlatformActionType.VIEW_AGENDA)
            );
        }
        if (normalizedQuery.matches(".*\\b(agenda|calendario( academico)?|eventos?( (importantes|academicos|personales|de la facultad))?|fechas?( (importantes|academicas|de inscripcion|del calendario))?|recordatorios?)\\b.*")) {
            boolean personal = normalizedQuery.matches(".*\\b(mi agenda|agenda personal|mis eventos|mis recordatorios|recordatorios? personales?)\\b.*");
            return new PlatformNavigationTarget(
                    "Podés consultar las fechas académicas, eventos importantes y sumar tus propios recordatorios desde la sección **Agenda académica** de FIUBA Connect.",
                    new PlatformAction(
                            personal ? "Ver mi agenda personal" : "Ver agenda académica",
                            personal
                                    ? "Revisá tus eventos y recordatorios personales."
                                    : "Consultá fechas, inscripciones y eventos del calendario.",
                            FrontendSourceRouteResolver.agendaRoute(false, personal),
                            PlatformActionType.VIEW_AGENDA)
            );
        }
        if (!isWorkGroupIntentQuery(normalizedQuery) && !isCommissionExchangeQuery(normalizedQuery)) {
            boolean asksHowToUploadMaterial = isUploadMaterialIntent(normalizedQuery) || normalizedQuery.matches(".*\\b((subir|subo|sube|cargar|cargo|compartir|comparto|aportar|aporto|adjuntar|adjunto|publicar|publico|publica)\\b.*\\b(material|materiales|apunte|apuntes|parcial|parciales|final|finales|resumen|resumenes|guia|guias|archivo|archivos|pdf)\\b|\\b(material|materiales|apunte|apuntes)\\b.*\\b(subir|sube|cargar|carga|compartir|comparte|aportar|publicar|publica))\\b.*");
            if (asksHowToUploadMaterial) {
                return new PlatformNavigationTarget(
                        "Para subir material en **FIUBA Connect**, seguí estos pasos:\n\n"
                                + "1. Entrá a la sección **Foros** y seleccioná la materia correspondiente (o una de sus cátedras).\n"
                                + "2. Hacé clic en **Nueva publicación**.\n"
                                + "3. En **Etiquetas**, elegí **Material**, completá el **Título** y el **Cuerpo de la publicación**, y adjuntá tus archivos (PDF, imágenes, Word o ZIP de hasta 15 MB) o enlaces.\n"
                                + "4. Presioná **Publicar**.",
                        new PlatformAction("Subir material", "Compartí un apunte, resumen o ejercicio resuelto en el foro de la materia.", "/foros", PlatformActionType.UPLOAD_MATERIAL)
                );
            }
            boolean asksHowToCreatePost = normalizedQuery.matches(".*\\b((creo|crear|crea|publico|publicar|publica|hago|hacer|hace|armo|armar|escribo|escribir|subo|subir)\\b.*\\b(publicacion|publicaciones|post|posts|consulta|consultas|pregunta|preguntas|duda|dudas|hilo|tema)\\b|\\bnueva publicacion\\b)\\b.*");
            if (asksHowToCreatePost) {
                return new PlatformNavigationTarget(
                        "Para crear una publicación en **FIUBA Connect**, seguí estos pasos:\n\n"
                                + "1. Entrá a la sección **Foros** y seleccioná la materia (o la cátedra) donde querés participar.\n"
                                + "2. Hacé clic en **Nueva publicación**.\n"
                                + "3. Completá el **Título**, elegí el tipo (**Consulta** o **Material**) y las etiquetas de tema, y redactá el **Cuerpo de la publicación** (opcionalmente podés adjuntar archivos o enlaces).\n"
                                + "4. Presioná **Publicar**.",
                        new PlatformAction("Crear publicación en Foros", "Entrá al foro de una materia y seleccioná Nueva publicación.", "/foros", PlatformActionType.ASK_QUESTION)
                );
            }
            if (normalizedQuery.matches(".*\\b(foros?|apuntes?)\\b.*")) {
                return new PlatformNavigationTarget(
                        "Podés explorar publicaciones por materia, hacer consultas y compartir apuntes o parciales desde la sección **Foros** de FIUBA Connect.",
                        new PlatformAction("Explorar foros", "Recorré los foros de materias y cátedras.", "/foros", PlatformActionType.BROWSE_FORUMS)
                );
            }
        }
        return null;
    }

    public static boolean isPlatformNavigationQuery(String normalizedQuery) {
        return resolvePlatformNavigation(normalizedQuery) != null;
    }

    public static boolean isStrictSchedulesOnlyQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        if (isPrerequisiteQuery(normalizedQuery) || normalizedQuery.contains("credito")) {
            return false;
        }
        String withoutGreeting = normalizedQuery.replaceAll("\\b(buen dia|buenos dias)\\b", "").trim();
        boolean asksSchedules = withoutGreeting.contains("horario")
                || withoutGreeting.contains("turno")
                || withoutGreeting.matches(".*\\b(dia|dias)\\b.*");
        if (!asksSchedules) return false;
        boolean mentionsOtherDetails = normalizedQuery.contains("modalidad")
                || normalizedQuery.contains("virtual")
                || normalizedQuery.contains("presencial")
                || normalizedQuery.contains("hibrid")
                || normalizedQuery.contains("sede")
                || normalizedQuery.contains("donde se cursa")
                || normalizedQuery.contains("donde cursa")
                || normalizedQuery.contains("paseo colon")
                || normalizedQuery.contains("las heras")
                || normalizedQuery.contains("docente")
                || normalizedQuery.contains("profesor")
                || normalizedQuery.contains("profe")
                || normalizedQuery.contains("ayudante")
                || normalizedQuery.contains("puntaje")
                || normalizedQuery.contains("calificacion")
                || normalizedQuery.contains("rating")
                || normalizedQuery.contains("estrellas")
                || normalizedQuery.contains("review")
                || normalizedQuery.contains("resena")
                || normalizedQuery.contains("opinion")
                || normalizedQuery.contains("recom")
                || normalizedQuery.contains("que dicen");
        return !mentionsOtherDetails;
    }

    static boolean isGuideIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("modalidad")
                || normalizedQuery.contains("sede")
                || normalizedQuery.contains("cursada")
                || normalizedQuery.contains("guia")
                || normalizedQuery.contains("promocion")
                || normalizedQuery.contains("parcial")
                || normalizedQuery.matches(".*\\b(tp|tps)\\b.*");
    }

    public static boolean isExamMaterialQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        boolean mentionsExam = normalizedQuery.contains("parcial")
                || normalizedQuery.contains("final")
                || normalizedQuery.contains("examen")
                || normalizedQuery.contains("recuperatorio")
                || normalizedQuery.contains("coloquio");
        if (!mentionsExam) return false;
        if (normalizedQuery.matches(".*\\b(debo|pendientes?|me faltan|me quedan|rendi|desaprobe|aprobe|anoto|anotarme|inscribo|inscribirme|mesa|mesas|donde rindo|en que aula rindo)\\b.*")) {
            return false;
        }
        if (normalizedQuery.matches(".*\\b(trabajo|proyecto|nota|promedio|calificacion)\\s+final\\b.*")) {
            return false;
        }
        if (normalizedQuery.matches(".*\\b(cuando|cuantos?|cuantas?|regimen|promocion\\w*|asistencia|libre|programa|temario)\\b.*")) {
            return false;
        }
        return !isWorkGroupIntentQuery(normalizedQuery)
                && !isCalendarIntentQuery(normalizedQuery)
                && !isReviewIntentQuery(normalizedQuery)
                && !isCommissionExchangeQuery(normalizedQuery)
                && !mentionsProfessorshipOrCommission(normalizedQuery)
                && !normalizedQuery.matches(".*\\b(grupo|grupos|evento|eventos|fecha|fechas|horario|horarios|sede|modalidad)\\b.*");
    }

    public static boolean isClearMaterialSearchQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        if (isExamMaterialQuery(normalizedQuery)) return true;
        return normalizedQuery.matches(".*\\b(apunte|apuntes|resumen|resumenes|ejercicio resuelto|ejercicios resueltos|guia resuelta|bibliografia|material de)\\b.*")
                && !isWorkGroupIntentQuery(normalizedQuery)
                && !isCalendarIntentQuery(normalizedQuery)
                && !isReviewIntentQuery(normalizedQuery)
                && !isCommissionExchangeQuery(normalizedQuery);
    }

    public static boolean isSchedulesOrModalityQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        if (isExternalOutOfScopeQuery(normalizedQuery) || isConversationalOrMetaQuery(normalizedQuery)) {
            return false;
        }
        // "¿Dónde queda la sede Las Heras?" pregunta por la ubicación física de un edificio, no por horarios de cursada.
        if (normalizedQuery.matches(".*\\b(donde queda|donde esta|ubicacion de)\\b.*\\bsede\\b.*")
                && !normalizedQuery.contains("donde se cursa")
                && !normalizedQuery.contains("donde cursa")) {
            return false;
        }
        String withoutGreeting = normalizedQuery.replaceAll("\\b(buen dia|buenos dias)\\b", "").trim();
        return withoutGreeting.contains("horario")
                || withoutGreeting.contains("sede")
                || withoutGreeting.contains("modalidad")
                || withoutGreeting.contains("turno")
                || withoutGreeting.contains("virtual")
                || withoutGreeting.contains("presencial")
                || withoutGreeting.contains("donde se cursa")
                || withoutGreeting.contains("donde cursa")
                || withoutGreeting.matches(".*\\b(dia|dias)\\b.*");
    }

    public static boolean isUpcomingEventsQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()
                || extractCalendarMonth(normalizedQuery).isPresent()) {
            return false;
        }
        if ((normalizedQuery.contains("calendario") || normalizedQuery.contains("fechas importantes")
                || normalizedQuery.contains("fechas del calendario") || normalizedQuery.contains("proximas fechas"))
                && !normalizedQuery.contains("inscripcion")) {
            return true;
        }
        return normalizedQuery.contains("evento")
                && (normalizedQuery.contains("proximo")
                || normalizedQuery.contains("proxima")
                || normalizedQuery.contains("semana")
                || normalizedQuery.contains("cercano")
                || normalizedQuery.contains("7 dias")
                || normalizedQuery.contains("siete dias")
                || normalizedQuery.contains("se vienen")
                || normalizedQuery.contains("hay"));
    }

    private static List<CandidateDocument> buildEligibleSubjectCandidates(AcademicContext context) {
        List<CandidateDocument> eligibleCandidates = new ArrayList<>();
        for (EligibleSubject subject : context.materiasHabilitadas()) {
            if (subject == null) continue;
            String forumCode = (subject.forumCode() != null && !subject.forumCode().isBlank())
                    ? subject.forumCode()
                    : subject.code();
            if (forumCode == null || forumCode.isBlank()) continue;
            eligibleCandidates.add(new CandidateDocument(
                    forumCode,
                    SourceType.SUBJECT,
                    null,
                    subject.name() + " (" + subject.code() + ")",
                    "Materia habilitada para cursar según tus materias aprobadas y correlativas del plan.",
                    forumCode,
                    subject.name(),
                    "Materia habilitada",
                    false,
                    0,
                    0.74
            ));
        }
        return eligibleCandidates;
    }

    private static List<CandidateDocument> buildAcademicProfileStatusCandidates(AcademicContext context,
                                                                                Map<String, String> subjectNames) {
        if (context == null || !context.complete()) {
            return List.of();
        }
        StringBuilder title = new StringBuilder("Tu situación académica");
        if (context.careerName() != null && !context.careerName().isBlank()) {
            title.append(" — ").append(context.careerName());
            if (context.planCode() != null && !context.planCode().isBlank()) {
                title.append(" (Plan ").append(context.planCode()).append(")");
            }
        }

        Set<String> approved = context.materiasAprobadas() == null ? Set.of() : context.materiasAprobadas();
        Set<String> current = context.materiasCursando() == null ? Set.of() : context.materiasCursando();
        int eligibleCount = context.materiasHabilitadas() == null ? 0 : context.materiasHabilitadas().size();

        StringBuilder snippet = new StringBuilder();
        snippet.append("Créditos aprobados: ").append(context.creditosAprobados()).append(". ");
        snippet.append("Materias aprobadas (").append(approved.size()).append("): ")
                .append(approved.isEmpty() ? "ninguna cargada" : formatSubjectCodesWithNames(approved, subjectNames))
                .append(". ");
        snippet.append("Materias en curso (").append(current.size()).append("): ")
                .append(current.isEmpty() ? "ninguna cargada" : formatSubjectCodesWithNames(current, subjectNames))
                .append(". ");
        snippet.append("Materias habilitadas para cursar: ").append(eligibleCount).append(".");

        return List.of(new CandidateDocument(
                String.valueOf(context.userId() != null ? context.userId() : 0L),
                SourceType.RESOURCE,
                ResourceKind.ACADEMIC_STATUS,
                title.toString(),
                snippet.toString(),
                null,
                null,
                "Situación académica",
                false,
                0,
                0.95
        ));
    }

    /**
     * Nombres de las materias del plan del estudiante. Las materias académicas (códigos del plan)
     * pisan a las del catálogo de foros, que usan otros códigos.
     */
    private Map<String, String> withAcademicNames(AcademicContext context, Map<String, String> base) {
        Map<String, String> merged = new HashMap<>(base == null ? Map.of() : base);
        jdbc.query("SELECT code, name FROM academic_subjects WHERE career_code = ? AND plan_code = ?",
                (rs, i) -> {
                    merged.put(rs.getString("code"), rs.getString("name"));
                    return null;
                }, context.careerCode(), context.planCode());
        return merged;
    }

    private static String formatSubjectCodesWithNames(Set<String> codes, Map<String, String> subjectNames) {
        List<String> formatted = new ArrayList<>();
        for (String code : codes) {
            if (code == null || code.isBlank()) continue;
            String name = subjectNames == null ? null : subjectNames.get(code);
            formatted.add((name != null && !name.isBlank()) ? name + " (" + code + ")" : code);
        }
        return String.join(", ", formatted);
    }

    private List<CandidateDocument> fetchPersonalNotificationsSummary(Long userId) {
        if (userId == null) {
            return List.of();
        }
        int unreadCount = queryIntOrZero("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL", userId);
        List<String> unreadTitles = queryStringList(
                "SELECT title FROM notifications WHERE user_id = ? AND read_at IS NULL ORDER BY created_at DESC LIMIT 5",
                rs -> rs.getString("title"),
                userId);
        List<String> followedSubjects = queryStringList(
                "SELECT fsub.name, fs.subject_code FROM followed_subjects fs "
                        + "JOIN forum_subjects fsub ON fsub.code = fs.subject_code "
                        + "WHERE fs.user_id = ? ORDER BY fsub.name",
                rs -> rs.getString("name") + " (" + rs.getString("subject_code") + ")",
                userId);
        List<String> followedChairs = queryStringList(
                "SELECT pr.name, fsub.name AS subject_name FROM followed_professorships fp "
                        + "JOIN professorships pr ON pr.id = fp.professorship_id "
                        + "LEFT JOIN forum_subjects fsub ON fsub.code = pr.subject_code "
                        + "WHERE fp.user_id = ? ORDER BY pr.name",
                rs -> {
                    String chair = rs.getString("name");
                    String sub = rs.getString("subject_name");
                    return (sub != null && !sub.isBlank()) ? chair + " (" + sub + ")" : chair;
                },
                userId);

        StringBuilder snippet = new StringBuilder();
        snippet.append("Notificaciones sin leer: ").append(unreadCount).append(". ");
        if (!unreadTitles.isEmpty()) {
            snippet.append("Últimos avisos sin leer: ").append(String.join("; ", unreadTitles)).append(". ");
        }
        snippet.append("Materias seguidas (").append(followedSubjects.size()).append("): ")
                .append(followedSubjects.isEmpty() ? "ninguna" : String.join(", ", followedSubjects)).append(". ");
        snippet.append("Cátedras seguidas (").append(followedChairs.size()).append("): ")
                .append(followedChairs.isEmpty() ? "ninguna" : String.join(", ", followedChairs)).append(".");

        String title = unreadCount == 0
                ? "Tus notificaciones (0 sin leer)"
                : "Tus notificaciones (" + unreadCount + " sin leer)";
        return List.of(new CandidateDocument(
                String.valueOf(userId),
                SourceType.RESOURCE,
                ResourceKind.NOTIFICATION,
                title,
                snippet.toString(),
                null,
                null,
                "Notificaciones",
                false,
                0,
                0.95
        ));
    }

    private List<CandidateDocument> fetchPersonalConnectionsSummary(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<String> pendingSenders = queryStringList(
                "SELECT pd.first_name, pd.last_name FROM connection_requests cr "
                        + "LEFT JOIN personal_data pd ON pd.user_id = cr.from_user_id "
                        + "WHERE cr.to_user_id = ? AND cr.status = 'PENDING' "
                        + "ORDER BY cr.created_at DESC LIMIT 10",
                rs -> {
                    String first = rs.getString("first_name");
                    String last = rs.getString("last_name");
                    String full = ((first == null ? "" : first.trim()) + " " + (last == null ? "" : last.trim())).trim();
                    return full.isEmpty() ? "Estudiante" : full;
                },
                userId);
        int sentPendingCount = queryIntOrZero(
                "SELECT COUNT(*) FROM connection_requests WHERE from_user_id = ? AND status = 'PENDING'",
                userId);
        int acceptedCount = queryIntOrZero(
                "SELECT COUNT(*) FROM user_connections WHERE user_a_id = ? OR user_b_id = ?",
                userId, userId);

        StringBuilder snippet = new StringBuilder();
        snippet.append("Conexiones activas: ").append(acceptedCount).append(". ");
        snippet.append("Solicitudes recibidas pendientes: ").append(pendingSenders.size());
        if (!pendingSenders.isEmpty()) {
            snippet.append(" (de: ").append(String.join(", ", pendingSenders)).append(")");
        }
        snippet.append(". ");
        snippet.append("Solicitudes enviadas pendientes: ").append(sentPendingCount).append(".");

        String title = "Tus conexiones (" + acceptedCount + " · " + pendingSenders.size()
                + (pendingSenders.size() == 1 ? " solicitud pendiente)" : " solicitudes pendientes)");
        return List.of(new CandidateDocument(
                String.valueOf(userId),
                SourceType.RESOURCE,
                ResourceKind.CONNECTION,
                title,
                snippet.toString(),
                null,
                null,
                "Conexiones",
                false,
                0,
                0.95
        ));
    }

    private List<CandidateDocument> fetchPersonalLibraryItems(Long userId,
                                                              Map<String, String> targetSubjects,
                                                              List<String> extraTopicTerms) {
        if (userId == null) {
            return List.of();
        }
        List<Object> params = new ArrayList<>();
        params.add(userId);
        StringBuilder where = new StringBuilder("li.owner_id = ?");
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "coalesce(li.subject_code, p.subject_code)", true, targetSubjects.keySet());
            if (codeFilter != null) {
                where.append(" AND ").append(codeFilter);
            }
        }
        if (extraTopicTerms != null && !extraTopicTerms.isEmpty()) {
            Set<String> ignoreWords = Set.of(
                    "biblioteca", "personal", "favorito", "favoritos", "guardado", "guardados", "guardada", "guardadas",
                    "guarde", "tengo", "apunte", "apuntes", "hilo", "hilos", "foro", "foros", "material", "materiales",
                    "post", "posts", "publicacion", "publicaciones", "archivo", "archivos", "nota", "notas", "enlace", "enlaces");
            List<String> strictTopics = extraTopicTerms.stream()
                    .filter(t -> t != null && t.length() >= 3 && !ignoreWords.contains(t))
                    .toList();
            if (!strictTopics.isEmpty()) {
                String titleNorm = normalizeSql("coalesce(li.title, '')");
                String bodyNorm = normalizeSql("coalesce(li.body, '')");
                String srcTitleNorm = normalizeSql("coalesce(li.source_title, p.title, '')");
                List<String> topicClauses = new ArrayList<>();
                for (String topic : expandTopicSearchTerms(strictTopics)) {
                    String like = "%" + AcademicReranker.normalize(topic) + "%";
                    topicClauses.add("(" + titleNorm + " LIKE ? OR " + bodyNorm + " LIKE ? OR " + srcTitleNorm + " LIKE ?)");
                    params.add(like);
                    params.add(like);
                    params.add(like);
                }
                where.append(" AND (").append(String.join(" OR ", topicClauses)).append(')');
            }
        }
        String sql = "SELECT li.id, li.kind, li.origin, li.title, li.body, li.url, li.file_name, li.material_kind, "
                + "coalesce(li.subject_code, p.subject_code) AS subject_code, "
                + "coalesce(fs.name, ps.name) AS subject_name, "
                + "coalesce(p.title, li.source_title) AS source_post_title "
                + "FROM library_items li "
                + "LEFT JOIN forum_subjects fs ON fs.code = li.subject_code "
                + "LEFT JOIN posts p ON p.id = li.source_post_id "
                + "LEFT JOIN forum_subjects ps ON ps.code = p.subject_code "
                + "WHERE " + where + " "
                + "ORDER BY li.updated_at DESC, li.created_at DESC LIMIT 12";
        try {
            return jdbc.query(sql, (rs, i) -> {
                long id = rs.getLong("id");
                String title = rs.getString("title");
                String body = rs.getString("body");
                String origin = rs.getString("origin");
                String materialKind = rs.getString("material_kind");
                String fileName = rs.getString("file_name");
                String url = rs.getString("url");
                String subjectCode = rs.getString("subject_code");
                String subjectName = rs.getString("subject_name");
                String sourcePostTitle = rs.getString("source_post_title");

                StringBuilder snippet = new StringBuilder();
                snippet.append("COMMUNITY".equalsIgnoreCase(origin) ? "Guardado de la comunidad" : "Material propio");
                if (materialKind != null && !materialKind.isBlank()) {
                    snippet.append(" · ").append(formatMaterialBadge(materialKind));
                }
                if (body != null && !body.isBlank()) {
                    snippet.append(". ").append(body.trim());
                } else if (sourcePostTitle != null && !sourcePostTitle.isBlank() && !sourcePostTitle.equalsIgnoreCase(title)) {
                    snippet.append(". Publicación: ").append(sourcePostTitle.trim());
                } else if (fileName != null && !fileName.isBlank()) {
                    snippet.append(". Archivo: ").append(fileName.trim());
                } else if (url != null && !url.isBlank()) {
                    snippet.append(". Enlace: ").append(url.trim());
                }
                String badge = materialKind != null && !materialKind.isBlank()
                        ? formatMaterialBadge(materialKind)
                        : "Mi biblioteca";
                return new CandidateDocument(
                        String.valueOf(id),
                        SourceType.RESOURCE,
                        ResourceKind.LIBRARY_ITEM,
                        title,
                        snippet.toString(),
                        subjectCode,
                        subjectName,
                        badge,
                        false,
                        0,
                        0.94
                );
            }, params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando biblioteca personal para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private int queryIntOrZero(String sql, Object... args) {
        try {
            Integer val = jdbc.queryForObject(sql, Integer.class, args);
            return val == null ? 0 : val;
        } catch (DataAccessException e) {
            log.warn("Error consultando conteo personal para el asistente: {}", e.getMessage());
            return 0;
        }
    }

    @FunctionalInterface
    private interface SqlStringExtractor {
        String extract(java.sql.ResultSet rs) throws java.sql.SQLException;
    }

    private List<String> queryStringList(String sql, SqlStringExtractor extractor, Object... args) {
        try {
            List<String> rows = jdbc.query(sql, (rs, i) -> extractor.extract(rs), args);
            return rows == null ? List.of() : rows.stream()
                    .filter(s -> s != null && !s.isBlank())
                    .toList();
        } catch (DataAccessException e) {
            log.warn("Error consultando detalle personal para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchPostsAndMaterials(List<String> terms,
                                                           AcademicContext context,
                                                           boolean ambiguous,
                                                           Map<String, String> targetSubjects) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        String titleNorm = normalizeSql("p.title");
        String bodyNorm = normalizeSql("p.body");
        String subjectNorm = normalizeSql("fs.name");
        String commentNorm = normalizeSql("c.body");
        String topicNorm = normalizeSql("coalesce(t.name, '')");
        String profNameNorm = normalizeSql("p_chair.name");
        String teacherNameNorm = normalizeSql("coalesce(pp.professor_name, '')");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + titleNorm + " LIKE ? OR " + bodyNorm + " LIKE ? OR " + topicNorm + " LIKE ? OR " + subjectNorm + " LIKE ? OR lower(p.subject_code) LIKE ?"
                    + " OR EXISTS (SELECT 1 FROM posts c WHERE c.root_id = p.id AND " + commentNorm + " LIKE ?)"
                    + " OR EXISTS (SELECT 1 FROM professorships p_chair LEFT JOIN professorship_professors pp ON pp.professorship_id = p_chair.id"
                    + " WHERE p_chair.id = p.professorship_id AND (" + profNameNorm + " LIKE ? OR " + teacherNameNorm + " LIKE ?)))");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        if (ambiguous && context.hasCurrentCourses() && !context.forumSubjectsCursando().isEmpty()) {
            String placeholders = String.join(",", context.forumSubjectsCursando().stream().map(s -> "?").toList());
            clauses.add("p.subject_code IN (" + placeholders + ")");
            params.addAll(context.forumSubjectsCursando());
        }

        if (clauses.isEmpty()) {
            return List.of();
        }

        String subjectFilterSql = "";
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "p.subject_code", true, targetSubjects.keySet());
            if (codeFilter != null) {
                subjectFilterSql = " AND " + codeFilter;
            }
        }

        String sql = "SELECT p.id, p.type, p.material_kind, p.title, p.body, p.subject_code, fs.name AS subject_name, t.name AS topic_name, p.outdated, "
                + POST_NET_VOTES_SQL
                + "FROM posts p "
                + "JOIN forum_subjects fs ON fs.code = p.subject_code "
                + "LEFT JOIN topics t ON t.id = p.topic_id "
                + "WHERE p.parent_id IS NULL AND (" + String.join(" OR ", clauses) + ")" + subjectFilterSql + " "
                + "ORDER BY p.outdated ASC, net_votes DESC, p.created_at DESC "
                + "LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        try {
            return jdbc.query(sql, (rs, i) -> mapPostOrMaterialRow(rs, 0.0), params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando posts/materiales para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchStudyMaterialsForSubjects(java.util.Collection<String> subjectCodes,
                                                                   String normalizedQuery) {
        return fetchStudyMaterialsForSubjects(subjectCodes, normalizedQuery, List.of());
    }

    private List<CandidateDocument> fetchStudyMaterialsForSubjects(java.util.Collection<String> subjectCodes,
                                                                   String normalizedQuery,
                                                                   List<String> extraTopicTerms) {
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder("p.type = 'MATERIAL' AND ").append(buildStudyMaterialClause(normalizedQuery));
        if (subjectCodes != null && !subjectCodes.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "p.subject_code", true, subjectCodes);
            if (codeFilter == null) {
                return List.of();
            }
            where.append(" AND ").append(codeFilter);
        }
        if (extraTopicTerms != null && !extraTopicTerms.isEmpty()) {
            Set<String> genericMaterialRequestWords = Set.of(
                    "repasar", "estudiar", "practicar", "recordas", "recordar", "acordas", "formula", "formulas",
                    "teorema", "teoremas", "tema", "temas", "subida", "subidas", "subido", "subidos",
                    "plataforma", "pagina", "resuelta", "resueltas", "resuelto", "resueltos",
                    "guias", "guia", "apuntes", "apunte", "resumen", "resumenes", "material", "materiales");
            List<String> strictTopics = extraTopicTerms.stream()
                    .filter(t -> t != null && t.length() >= 4 && !genericMaterialRequestWords.contains(t))
                    .toList();
            if (!strictTopics.isEmpty()) {
                String titleNorm = normalizeSql("p.title");
                String bodyNorm = normalizeSql("p.body");
                List<String> topicClauses = new ArrayList<>();
                for (String topic : expandTopicSearchTerms(strictTopics)) {
                    String like = "%" + AcademicReranker.normalize(topic) + "%";
                    topicClauses.add("(" + titleNorm + " LIKE ? OR " + bodyNorm + " LIKE ?)");
                    params.add(like);
                    params.add(like);
                }
                where.append(" AND (").append(String.join(" OR ", topicClauses)).append(')');
            }
        }
        return queryStudyMaterials(where.toString(), params, normalizedQuery);
    }

    private List<CandidateDocument> fetchStudyMaterialsByTerms(List<String> terms, String normalizedQuery) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String titleNorm = normalizeSql("p.title");
        String bodyNorm = normalizeSql("p.body");
        String subjectNorm = normalizeSql("fs.name");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + titleNorm + " LIKE ? OR " + bodyNorm + " LIKE ? OR " + subjectNorm + " LIKE ? OR lower(p.subject_code) LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        String where = "p.type = 'MATERIAL' AND " + buildStudyMaterialClause(normalizedQuery)
                + " AND (" + String.join(" OR ", clauses) + ")";
        return queryStudyMaterials(where, params, normalizedQuery);
    }

    private List<CandidateDocument> queryStudyMaterials(String whereClause, List<Object> params, String normalizedQuery) {
        String preferredKind = normalizedQuery != null && normalizedQuery.contains("resumen")
                ? "RESUMEN"
                : (normalizedQuery != null && normalizedQuery.contains("ejercicio") ? "EJERCICIO_RESUELTO" : "APUNTE");
        String sql = "SELECT p.id, p.type, p.material_kind, p.title, p.body, p.subject_code, fs.name AS subject_name, p.outdated, "
                + POST_NET_VOTES_SQL
                + "FROM posts p "
                + "JOIN forum_subjects fs ON fs.code = p.subject_code "
                + "WHERE p.parent_id IS NULL AND (" + whereClause + ") "
                + "ORDER BY p.outdated ASC, "
                + "CASE WHEN p.material_kind = ? THEN 0 ELSE 1 END ASC, "
                + "net_votes DESC, p.created_at DESC "
                + "LIMIT " + CANDIDATE_LIMIT_PER_KIND;
        List<Object> allParams = new ArrayList<>(params);
        allParams.add(preferredKind);
        try {
            return jdbc.query(sql, (rs, i) -> mapPostOrMaterialRow(rs, 0.85), allParams.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando materiales de estudio para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private static String buildStudyMaterialClause(String normalizedQuery) {
        String titleNorm = normalizeSql("p.title");
        String bodyNorm = normalizeSql("p.body");
        if (normalizedQuery != null && normalizedQuery.contains("resumen")) {
            return "(p.material_kind = 'RESUMEN' OR " + titleNorm + " LIKE '%resumen%' OR " + bodyNorm + " LIKE '%resumen%')";
        }
        if (normalizedQuery != null && normalizedQuery.contains("ejercicio")) {
            return "(p.material_kind = 'EJERCICIO_RESUELTO' OR " + titleNorm + " LIKE '%ejercicio%' OR " + bodyNorm + " LIKE '%ejercicio%')";
        }
        if (normalizedQuery != null && normalizedQuery.contains("bibliografia")) {
            return "(" + titleNorm + " LIKE '%bibliograf%' OR " + bodyNorm + " LIKE '%bibliograf%' OR " + titleNorm + " LIKE '%libro%' OR " + bodyNorm + " LIKE '%libro%')";
        }
        return "(p.material_kind IN ('APUNTE', 'RESUMEN', 'EJERCICIO_RESUELTO', 'EXAMEN_RESUELTO', 'OTRO') OR "
                + titleNorm + " LIKE '%apunte%' OR " + titleNorm + " LIKE '%resumen%' OR " + titleNorm + " LIKE '%guia%')";
    }

    private List<CandidateDocument> fetchExamMaterialsForSubjects(java.util.Collection<String> subjectCodes,
                                                                  String normalizedQuery) {
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder("(p.type = 'MATERIAL' OR p.type IS NULL) AND ").append(buildExamMaterialClause(normalizedQuery));
        if (subjectCodes != null && !subjectCodes.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "p.subject_code", true, subjectCodes);
            if (codeFilter == null) {
                return List.of();
            }
            where.append(" AND ").append(codeFilter);
        }
        return queryExamMaterials(where.toString(), params, normalizedQuery);
    }

    private List<CandidateDocument> fetchExamMaterialsByTerms(List<String> terms, String normalizedQuery) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String titleNorm = normalizeSql("p.title");
        String bodyNorm = normalizeSql("p.body");
        String subjectNorm = normalizeSql("fs.name");
        String profNameNorm = normalizeSql("p_chair.name");
        String teacherNameNorm = normalizeSql("coalesce(pp.professor_name, '')");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + titleNorm + " LIKE ? OR " + bodyNorm + " LIKE ? OR " + subjectNorm + " LIKE ? OR lower(p.subject_code) LIKE ?"
                    + " OR EXISTS (SELECT 1 FROM professorships p_chair LEFT JOIN professorship_professors pp ON pp.professorship_id = p_chair.id"
                    + " WHERE p_chair.id = p.professorship_id AND (" + profNameNorm + " LIKE ? OR " + teacherNameNorm + " LIKE ?)))");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        String where = "(p.type = 'MATERIAL' OR p.type IS NULL) AND " + buildExamMaterialClause(normalizedQuery)
                + " AND (" + String.join(" OR ", clauses) + ")";
        return queryExamMaterials(where, params, normalizedQuery);
    }

    private List<CandidateDocument> queryExamMaterials(String whereClause, List<Object> params, String normalizedQuery) {
        boolean prefersSolved = normalizedQuery != null && normalizedQuery.contains("resuelt");
        String sql = "SELECT p.id, p.type, p.material_kind, p.title, p.body, p.subject_code, fs.name AS subject_name, p.outdated, "
                + POST_NET_VOTES_SQL
                + "FROM posts p "
                + "JOIN forum_subjects fs ON fs.code = p.subject_code "
                + "WHERE p.parent_id IS NULL AND (" + whereClause + ") "
                + "ORDER BY p.outdated ASC, "
                + "CASE WHEN p.material_kind = 'EXAMEN_RESUELTO' THEN 0 WHEN p.material_kind = 'EJERCICIO_RESUELTO' THEN 1 ELSE 2 END ASC, "
                + "net_votes DESC, p.created_at DESC "
                + "LIMIT " + CANDIDATE_LIMIT_PER_KIND;
        try {
            return jdbc.query(sql, (rs, i) -> {
                String materialKind = rs.getString("material_kind");
                String title = AcademicReranker.normalize(rs.getString("title"));
                String body = AcademicReranker.normalize(rs.getString("body"));
                boolean isSolvedExam = "EXAMEN_RESUELTO".equalsIgnoreCase(materialKind)
                        || "EJERCICIO_RESUELTO".equalsIgnoreCase(materialKind)
                        || title.contains("resuelt")
                        || body.contains("resuelt");
                double score = prefersSolved ? (isSolvedExam ? 0.90 : 0.78) : 0.85;
                return mapPostOrMaterialRow(rs, score);
            }, params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando parciales/exámenes para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private static String buildExamMaterialClause(String normalizedQuery) {
        String titleNorm = normalizeSql("p.title");
        String bodyNorm = normalizeSql("p.body");
        boolean asksParcial = normalizedQuery != null && normalizedQuery.contains("parcial");
        boolean asksFinal = normalizedQuery != null && normalizedQuery.contains("final");
        if (asksParcial && !asksFinal) {
            return "(p.material_kind = 'EXAMEN_RESUELTO' OR "
                    + titleNorm + " LIKE '%parcial%' OR " + bodyNorm + " LIKE '%parcial%' OR "
                    + titleNorm + " LIKE '%recuperatorio%' OR " + bodyNorm + " LIKE '%recuperatorio%')";
        }
        if (asksFinal && !asksParcial) {
            return "(p.material_kind = 'EXAMEN_RESUELTO' OR "
                    + titleNorm + " LIKE '%final%' OR " + bodyNorm + " LIKE '%final%' OR "
                    + titleNorm + " LIKE '%coloquio%' OR " + bodyNorm + " LIKE '%coloquio%')";
        }
        return "(p.material_kind = 'EXAMEN_RESUELTO' OR "
                + titleNorm + " LIKE '%parcial%' OR " + bodyNorm + " LIKE '%parcial%' OR "
                + titleNorm + " LIKE '%final%' OR " + titleNorm + " LIKE '%examen%' OR "
                + titleNorm + " LIKE '%recuperatorio%' OR " + titleNorm + " LIKE '%coloquio%')";
    }

    private static CandidateDocument mapPostOrMaterialRow(java.sql.ResultSet rs, double baseScore)
            throws java.sql.SQLException {
        String typeStr = rs.getString("type");
        String materialKind = rs.getString("material_kind");
        SourceType type = "MATERIAL".equalsIgnoreCase(typeStr) ? SourceType.MATERIAL : SourceType.POST;
        String badge = type == SourceType.MATERIAL ? formatMaterialBadge(materialKind) : "Consulta";
        String topicName = safeColumn(rs, "topic_name");
        String body = rs.getString("body");
        if (topicName != null && !topicName.isBlank() && !"General".equalsIgnoreCase(topicName.trim())) {
            body = "[" + topicName.trim() + "] " + (body == null ? "" : body);
        }
        return new CandidateDocument(
                String.valueOf(rs.getLong("id")),
                type,
                null,
                rs.getString("title"),
                body,
                rs.getString("subject_code"),
                rs.getString("subject_name"),
                badge,
                rs.getBoolean("outdated"),
                rs.getInt("net_votes"),
                baseScore
        );
    }

    private List<CandidateDocument> fetchSubjects(List<String> terms,
                                                  AcademicContext context,
                                                  boolean ambiguous,
                                                  Map<String, String> targetSubjects) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String nameNorm = normalizeSql("fs.name");

        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "fs.code", true, targetSubjects.keySet());
            if (codeFilter != null) {
                clauses.add(codeFilter);
            }
        } else {
            for (String term : terms) {
                String like = "%" + term + "%";
                clauses.add("(" + nameNorm + " LIKE ? OR lower(fs.code) LIKE ?)");
                params.add(like);
                params.add(like);
            }
        }

        if (ambiguous && context.hasCurrentCourses() && !context.forumSubjectsCursando().isEmpty()) {
            String placeholders = String.join(",", context.forumSubjectsCursando().stream().map(s -> "?").toList());
            clauses.add("fs.code IN (" + placeholders + ")");
            params.addAll(context.forumSubjectsCursando());
        }

        if (clauses.isEmpty()) {
            return List.of();
        }

        String sql = "SELECT fs.code, fs.name "
                + "FROM forum_subjects fs "
                + "WHERE " + String.join(" OR ", clauses) + " "
                + "ORDER BY fs.name ASC LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        try {
            return jdbc.query(sql, (rs, i) -> {
                String code = rs.getString("code");
                String name = rs.getString("name");
                return new CandidateDocument(
                        code,
                        SourceType.SUBJECT,
                        null,
                        name + " (" + code + ")",
                        "Foro y materiales de la materia " + name + " (" + code + ").",
                        code,
                        name,
                        "Materia",
                        false,
                        0,
                        0.0
                );
            }, params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando materias para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchProfessorships(List<String> terms,
                                                        Map<String, String> targetSubjects,
                                                        List<String> chairTerms,
                                                        AcademicContext context,
                                                        boolean ambiguous,
                                                        double baseScore) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        boolean filterByChair = chairTerms != null && !chairTerms.isEmpty();

        if (filterByChair) {
            for (String term : chairTerms) {
                String prMatch = buildTextMatchCondition("pr.name", term, params, true);
                String ppMatch = buildTextMatchCondition("pp.professor_name", term, params, true);
                clauses.add("(" + prMatch + " OR EXISTS (SELECT 1 FROM professorship_professors pp WHERE pp.professorship_id = pr.id AND " + ppMatch + "))");
            }
        } else {
            for (String term : terms) {
                String prMatch = buildTextMatchCondition("pr.name", term, params, false);
                String fsMatch = buildTextMatchCondition("fs.name", term, params, false);
                String codeMatch = buildExactOrContainsLower("pr.subject_code", term, params);
                String ppMatch = buildTextMatchCondition("pp.professor_name", term, params, false);
                String fscMatch = buildExactOrContainsLower("fsc.code", term, params);
                clauses.add("(" + prMatch + " OR " + fsMatch + " OR " + codeMatch
                        + " OR EXISTS (SELECT 1 FROM professorship_professors pp WHERE pp.professorship_id = pr.id AND " + ppMatch + ")"
                        + " OR EXISTS (SELECT 1 FROM forum_subject_codes fsc WHERE fsc.forum_subject_code = pr.subject_code AND " + fscMatch + "))");
            }

            if (ambiguous && context.hasCurrentCourses() && !context.forumSubjectsCursando().isEmpty()) {
                String placeholders = String.join(",", context.forumSubjectsCursando().stream().map(s -> "?").toList());
                clauses.add("pr.subject_code IN (" + placeholders + ")");
                params.addAll(context.forumSubjectsCursando());
            }
        }

        if (clauses.isEmpty()) {
            return List.of();
        }

        String whereClause = filterByChair
                ? "(" + String.join(" AND ", clauses) + ")"
                : "(" + String.join(" OR ", clauses) + ")";
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "pr.subject_code", true, targetSubjects.keySet());
            if (codeFilter != null) {
                whereClause += " AND " + codeFilter;
            }
        }

        String sql = "SELECT pr.id, pr.name, pr.subject_code, fs.name AS subject_name, "
                + "ARRAY(SELECT pp.professor_name FROM professorship_professors pp WHERE pp.professorship_id = pr.id ORDER BY pp.professor_name) AS professors, "
                + "ARRAY(SELECT fsc.code FROM forum_subject_codes fsc WHERE fsc.forum_subject_code = pr.subject_code) AS academic_codes "
                + "FROM professorships pr "
                + "JOIN forum_subjects fs ON fs.code = pr.subject_code "
                + "WHERE " + whereClause + " "
                + "ORDER BY pr.name ASC LIMIT 25";

        try {
            List<CandidateDocument> rawRows = jdbc.query(sql, (rs, i) -> {
                String subjectName = rs.getString("subject_name");
                String name = rs.getString("name");
                List<String> professors = readStringArrayColumn(rs, "professors");
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.PROFESSORSHIP,
                        formatProfessorshipTitle(name, subjectName),
                        formatProfessorshipSnippetPrefix(name, subjectName, professors),
                        rs.getString("subject_code"),
                        subjectName,
                        "Cátedra",
                        false,
                        0,
                        baseScore
                );
            }, params.toArray());
            return filterSpecificProfessorships(rawRows, filterByChair);
        } catch (Exception e) {
            log.warn("Error consultando cátedras para el asistente: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private List<CandidateDocument> fetchProfessorshipsForEligibleSubjects(List<EligibleSubject> eligibleSubjects) {
        if (eligibleSubjects == null || eligibleSubjects.isEmpty()) return List.of();
        Set<String> codes = new LinkedHashSet<>();
        for (EligibleSubject s : eligibleSubjects) {
            if (s == null) continue;
            if (s.code() != null && !s.code().isBlank()) codes.add(s.code());
            if (s.forumCode() != null && !s.forumCode().isBlank()) codes.add(s.forumCode());
        }
        if (codes.isEmpty()) return List.of();

        String placeholders = String.join(",", codes.stream().map(c -> "?").toList());
        List<Object> params = new ArrayList<>();
        params.addAll(codes);
        params.addAll(codes);

        String sql = "SELECT DISTINCT pr.id, pr.name, pr.subject_code, fs.name AS subject_name "
                + "FROM professorships pr "
                + "JOIN forum_subjects fs ON fs.code = pr.subject_code "
                + "WHERE pr.subject_code IN (" + placeholders + ") "
                + "   OR EXISTS (SELECT 1 FROM forum_subject_codes fsc WHERE fsc.forum_subject_code = pr.subject_code AND fsc.code IN (" + placeholders + ")) "
                + "ORDER BY pr.name ASC LIMIT 8";

        try {
            return jdbc.query(sql, (rs, i) -> {
                String subjectName = rs.getString("subject_name");
                String name = rs.getString("name");
                String subjectCode = rs.getString("subject_code");
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.PROFESSORSHIP,
                        formatProfessorshipTitle(name, subjectName),
                        "Cátedra de " + subjectName + " (" + subjectCode + "), materia que podés cursar.",
                        subjectCode,
                        subjectName,
                        "Cátedra",
                        false,
                        0,
                        0.74
                );
            }, params.toArray());
        } catch (Exception e) {
            log.warn("Error consultando cátedras de materias habilitadas: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private List<CandidateDocument> fetchCourseSectionsForEligibleSubjects(List<EligibleSubject> eligibleSubjects) {
        if (eligibleSubjects == null || eligibleSubjects.isEmpty()) return List.of();
        Set<String> codes = new LinkedHashSet<>();
        for (EligibleSubject s : eligibleSubjects) {
            if (s == null) continue;
            if (s.code() != null && !s.code().isBlank()) codes.add(s.code());
        }
        if (codes.isEmpty()) return List.of();

        String placeholders = String.join(",", codes.stream().map(c -> "?").toList());
        String sql = "SELECT cs.id, cs.course_code, cs.campus, cs.modality, asub.code AS subject_code, asub.name AS subject_name, "
                + "ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors, "
                + "COALESCE(STRING_AGG(ss.day_of_week || '|' || to_char(ss.start_time, 'HH24:MI') || '|' || to_char(ss.end_time, 'HH24:MI') || '|' || ss.class_type, '||' ORDER BY ss.start_time, ss.id), '') AS schedules "
                + "FROM course_sections cs "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "JOIN academic_periods ap ON ap.id = cs.academic_period_id "
                + "LEFT JOIN section_schedules ss ON ss.section_id = cs.id "
                + "WHERE asub.code IN (" + placeholders + ") "
                + "GROUP BY cs.id, cs.course_code, cs.campus, cs.modality, asub.code, asub.name, ap.year, ap.semester "
                + "ORDER BY ap.year DESC, ap.semester DESC, cs.id DESC LIMIT 8";

        try {
            return jdbc.query(sql, (rs, i) -> mapCourseSectionCandidate(rs, 0.74), codes.toArray());
        } catch (Exception e) {
            log.warn("Error consultando comisiones de materias habilitadas: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private List<CandidateDocument> fetchCourseSections(List<String> terms,
                                                        Map<String, String> targetSubjects,
                                                        List<String> chairTerms,
                                                        AcademicContext context,
                                                        double baseScore) {
        boolean filterByChair = chairTerms != null && !chairTerms.isEmpty();
        List<String> activeTerms = filterByChair ? chairTerms : terms;
        if (activeTerms == null || activeTerms.isEmpty()) return List.of();

        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String campusNorm = normalizeSql("cs.campus");
        String modNorm = normalizeSql("cs.modality");
        String dayNorm = normalizeSql("coalesce(ss.day_of_week, '')");

        if (filterByChair) {
            for (String term : activeTerms) {
                String codeMatch = buildTextMatchCondition("cs.course_code", term, params, true);
                String profMatch = buildTextMatchCondition("sp.professor", term, params, true);
                clauses.add("(" + codeMatch + " OR EXISTS (SELECT 1 FROM section_professors sp WHERE sp.section_id = cs.id AND " + profMatch + "))");
            }
        } else {
            for (String term : activeTerms) {
                if (term.length() <= 2) {
                    String codeMatch = buildTextMatchCondition("cs.course_code", term, params, false);
                    String subjCodeMatch = buildExactOrContainsLower("asub.code", term, params);
                    String profMatch = buildTextMatchCondition("sp.professor", term, params, false);
                    clauses.add("(" + codeMatch + " OR " + subjCodeMatch
                            + " OR EXISTS (SELECT 1 FROM section_professors sp WHERE sp.section_id = cs.id AND " + profMatch + "))");
                    continue;
                }
                String like = "%" + term + "%";
                StringBuilder termClause = new StringBuilder();
                String codeMatch = buildTextMatchCondition("cs.course_code", term, params, false);
                String subjMatch = buildTextMatchCondition("asub.name", term, params, false);
                params.add(like); // lower(asub.code)
                params.add(like); // campus
                params.add(like); // modality
                params.add(like); // day_of_week
                String profMatch = buildTextMatchCondition("sp.professor", term, params, false);
                termClause.append("(").append(codeMatch).append(" OR ").append(subjMatch).append(" OR lower(asub.code) LIKE ? ")
                        .append("OR ").append(campusNorm).append(" LIKE ? OR ").append(modNorm).append(" LIKE ? OR ").append(dayNorm).append(" LIKE ? ")
                        .append("OR EXISTS (SELECT 1 FROM section_professors sp WHERE sp.section_id = cs.id AND ").append(profMatch).append(")");
                if ("noche".equals(term)) {
                    termClause.append(" OR ss.start_time >= TIME '18:00'");
                } else if ("manana".equals(term)) {
                    termClause.append(" OR ss.start_time < TIME '13:00'");
                } else if ("tarde".equals(term)) {
                    termClause.append(" OR (ss.start_time >= TIME '13:00' AND ss.start_time < TIME '18:00')");
                }
                termClause.append(")");
                clauses.add(termClause.toString());
            }
        }

        if (clauses.isEmpty()) return List.of();

        String whereClause = filterByChair
                ? "(" + String.join(" AND ", clauses) + ")"
                : "(" + String.join(" OR ", clauses) + ")";
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "asub.code", false, targetSubjects.keySet());
            if (codeFilter != null) {
                whereClause += " AND " + codeFilter;
            }
        }

        String sql = "SELECT cs.id, cs.course_code, cs.campus, cs.modality, asub.code AS subject_code, asub.name AS subject_name, "
                + "ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors, "
                + "COALESCE(STRING_AGG(ss.day_of_week || '|' || to_char(ss.start_time, 'HH24:MI') || '|' || to_char(ss.end_time, 'HH24:MI') || '|' || ss.class_type, '||' ORDER BY ss.start_time, ss.id), '') AS schedules "
                + "FROM course_sections cs "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "JOIN academic_periods ap ON ap.id = cs.academic_period_id "
                + "LEFT JOIN section_schedules ss ON ss.section_id = cs.id "
                + "WHERE " + whereClause + " "
                + "GROUP BY cs.id, cs.course_code, cs.campus, cs.modality, asub.code, asub.name, ap.year, ap.semester "
                + "ORDER BY ap.year DESC, ap.semester DESC, cs.id DESC LIMIT 30";

        try {
            List<CandidateDocument> rows = jdbc.query(sql, (rs, i) -> mapCourseSectionCandidate(rs, baseScore), params.toArray());
            List<CandidateDocument> deduped = deduplicateSectionsByLatestPeriod(rows);
            return filterByChair ? filterLeadProfessorSections(deduped, chairTerms) : deduped;
        } catch (Exception e) {
            log.warn("Error consultando comisiones/cátedras para el asistente: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private static List<CandidateDocument> deduplicateSectionsByLatestPeriod(List<CandidateDocument> rows) {
        if (rows == null || rows.isEmpty()) return List.of();
        Map<String, CandidateDocument> seen = new java.util.LinkedHashMap<>();
        for (CandidateDocument row : rows) {
            if (row == null) continue;
            String courseHeader = extractSectionHeader(row);
            String key = (row.subjectCode() == null ? "" : row.subjectCode().toUpperCase(java.util.Locale.ROOT))
                    + "::" + AcademicReranker.normalize(courseHeader);
            seen.putIfAbsent(key, row);
        }
        return List.copyOf(seen.values());
    }

    private static List<CandidateDocument> filterLeadProfessorSections(List<CandidateDocument> sections,
                                                                       List<String> chairTerms) {
        if (sections == null || sections.size() <= 1 || chairTerms == null || chairTerms.isEmpty()) {
            return sections == null ? List.of() : sections;
        }
        List<CandidateDocument> allMatches = new ArrayList<>();
        List<CandidateDocument> leadMatches = new ArrayList<>();
        for (CandidateDocument section : sections) {
            String headerNorm = AcademicReranker.normalize(extractSectionHeader(section));
            Set<String> leadProfTokens = extractSectionProfessorTokens(section);
            boolean allMatch = chairTerms.size() >= 2 && chairTerms.stream().allMatch(
                    t -> matchesGuideToken(headerNorm, t, true) || leadProfTokens.contains(t));
            if (allMatch) {
                allMatches.add(section);
            }
            boolean codeMatch = chairTerms.stream().anyMatch(t -> matchesGuideToken(headerNorm, t, true));
            boolean leadMatch = chairTerms.stream().anyMatch(leadProfTokens::contains);
            if (codeMatch || leadMatch) {
                leadMatches.add(section);
            }
        }
        if (!allMatches.isEmpty()) {
            return List.copyOf(allMatches);
        }
        return leadMatches.isEmpty() ? sections : List.copyOf(leadMatches);
    }

    private CandidateDocument mapCourseSectionCandidate(java.sql.ResultSet rs, double baseScore) throws java.sql.SQLException {
        String courseCode = rs.getString("course_code");
        String subjectName = rs.getString("subject_name");
        String subjectCode = rs.getString("subject_code");
        String campus = formatCampus(safeColumn(rs, "campus"));
        String modality = formatModality(safeColumn(rs, "modality"));
        String schedules = formatSchedules(safeColumn(rs, "schedules"));

        java.sql.Array arr = rs.getArray("professors");
        String professorsStr = "";
        if (arr != null && arr.getArray() instanceof String[] profArr) {
            professorsStr = String.join(", ", profArr);
        }

        StringBuilder snippet = new StringBuilder();
        snippet.append("Comisión ").append(courseCode).append(" para ").append(subjectName);
        if (!professorsStr.isBlank()) {
            snippet.append(". Docentes: ").append(professorsStr);
        }
        if (schedules != null && !schedules.isBlank()) {
            snippet.append(". Horarios: ").append(schedules);
        }
        if (campus != null && !campus.isBlank()) {
            snippet.append(". Sede: ").append(campus);
        }
        if (modality != null && !modality.isBlank()) {
            snippet.append(". Modalidad: ").append(modality);
        }
        snippet.append(".");

        return new CandidateDocument(
                String.valueOf(rs.getLong("id")),
                SourceType.RESOURCE,
                ResourceKind.REVIEW,
                "Comisión " + courseCode + " - " + subjectName,
                snippet.toString(),
                subjectCode,
                subjectName,
                "Comisión",
                false,
                0,
                baseScore
        );
    }

    static String formatSchedules(String rawSchedules) {
        if (rawSchedules == null || rawSchedules.isBlank()) return "";
        if (!rawSchedules.contains("|")) {
            return rawSchedules.trim();
        }
        Set<String> formatted = new LinkedHashSet<>();
        for (String entry : rawSchedules.split("\\|\\|")) {
            if (entry == null || entry.isBlank()) continue;
            String[] parts = entry.split("\\|", -1);
            if (parts.length < 3) {
                formatted.add(entry.trim());
                continue;
            }
            String day = formatDayOfWeek(parts[0]);
            String start = parts[1].trim();
            String end = parts[2].trim();
            String classType = parts.length > 3 ? parts[3].trim() : "";
            String line = day + " · " + start + "–" + end + (classType.isBlank() ? "" : " · " + classType);
            formatted.add(line);
        }
        return String.join("; ", formatted);
    }

    private static String formatDayOfWeek(String rawDay) {
        if (rawDay == null) return "";
        return switch (rawDay.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "MONDAY", "LUN" -> "Lunes";
            case "TUESDAY", "MAR" -> "Martes";
            case "WEDNESDAY", "MIE" -> "Miércoles";
            case "THURSDAY", "JUE" -> "Jueves";
            case "FRIDAY", "VIE" -> "Viernes";
            case "SATURDAY", "SAB" -> "Sábado";
            case "SUNDAY", "DOM" -> "Domingo";
            default -> rawDay.trim();
        };
    }

    static String formatCampus(String campus) {
        if (campus == null || campus.isBlank()) return "";
        return switch (campus.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "PASEO_COLON" -> "Paseo Colón";
            case "LAS_HERAS" -> "Las Heras";
            default -> campus.trim();
        };
    }

    static String formatModality(String modality) {
        if (modality == null || modality.isBlank()) return "";
        return switch (modality.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "PRESENCIAL" -> "Presencial";
            case "VIRTUAL" -> "Virtual";
            case "HIBRIDO", "HÍBRIDO" -> "Híbrido";
            default -> modality.trim();
        };
    }

    private List<CandidateDocument> unifyProfessorshipsAndSections(List<CandidateDocument> professorships,
                                                                   List<CandidateDocument> sections) {
        return unifyProfessorshipsAndSections(professorships, sections, false, false);
    }

    private List<CandidateDocument> unifyProfessorshipsAndSections(List<CandidateDocument> professorships,
                                                                   List<CandidateDocument> sections,
                                                                   boolean conciseListing,
                                                                   boolean schedulesOnly) {
        Map<String, Set<String>> subjectAliases = loadSubjectCodeAliases();
        List<CandidateDocument> safeSections = sections == null ? List.of() : sections;
        List<CandidateDocument> safeProfs = filterOutRedundantForoGeneral(
                professorships == null ? List.of() : professorships, safeSections, subjectAliases);

        if (safeProfs.isEmpty()) {
            if (!conciseListing && !schedulesOnly) {
                return safeSections;
            }
            List<CandidateDocument> mappedSections = new ArrayList<>(safeSections.size());
            for (CandidateDocument section : safeSections) {
                mappedSections.add(schedulesOnly ? toSchedulesOnlySectionCandidate(section) : toConciseSectionCandidate(section));
            }
            return mappedSections;
        }
        if (safeSections.isEmpty()) {
            if (!conciseListing && !schedulesOnly) {
                return safeProfs;
            }
            List<CandidateDocument> strippedProfs = new ArrayList<>(safeProfs.size());
            for (CandidateDocument prof : safeProfs) {
                strippedProfs.add(replaceSnippet(
                        prof,
                        stripChairSpaceIntro(stripForumProfessors(prof.bodyOrSnippet()))));
            }
            return strippedProfs;
        }

        Set<String> subjectsWithProfessorships = new LinkedHashSet<>();
        for (CandidateDocument prof : safeProfs) {
            subjectsWithProfessorships.addAll(extractSubjectKeys(prof, subjectAliases));
        }

        List<CandidateDocument> out = new ArrayList<>(safeProfs.size() + safeSections.size());
        for (CandidateDocument prof : safeProfs) {
            out.add(appendMatchingSectionDetails(prof, safeSections, subjectAliases, conciseListing, schedulesOnly));
        }

        for (CandidateDocument section : safeSections) {
            Set<String> sectionKeys = extractSubjectKeys(section, subjectAliases);
            if (!sharesSubject(subjectsWithProfessorships, sectionKeys)) {
                out.add(schedulesOnly
                        ? toSchedulesOnlySectionCandidate(section)
                        : (conciseListing ? toConciseSectionCandidate(section) : section));
            }
        }
        return out;
    }

    private static List<CandidateDocument> toReviewsResources(List<CandidateDocument> docs) {
        if (docs == null || docs.isEmpty()) return List.of();
        List<CandidateDocument> out = new ArrayList<>(docs.size());
        for (CandidateDocument doc : docs) {
            if (doc == null) continue;
            if (doc.resourceKind() == ResourceKind.PROFESSORSHIP) {
                out.add(new CandidateDocument(
                        doc.id(),
                        doc.type(),
                        ResourceKind.REVIEW,
                        doc.title(),
                        doc.bodyOrSnippet(),
                        doc.subjectCode(),
                        doc.subjectName(),
                        doc.badge(),
                        doc.outdated(),
                        doc.netVotes(),
                        doc.baseLexicalScore()
                ));
            } else {
                out.add(doc);
            }
        }
        return out;
    }

    private static List<CandidateDocument> filterSpecificProfessorships(List<CandidateDocument> rows,
                                                                        boolean filterByChair) {
        if (rows == null || rows.isEmpty()) return List.of();
        Set<String> subjectsWithSpecificProf = new LinkedHashSet<>();
        for (CandidateDocument row : rows) {
            if (row != null && !isForoGeneralCandidate(row) && row.subjectCode() != null) {
                subjectsWithSpecificProf.add(row.subjectCode().trim().toUpperCase(java.util.Locale.ROOT));
            }
        }
        List<CandidateDocument> filtered = new ArrayList<>(rows.size());
        for (CandidateDocument row : rows) {
            if (row == null) continue;
            if (isForoGeneralCandidate(row)) {
                String code = row.subjectCode() == null ? "" : row.subjectCode().trim().toUpperCase(java.util.Locale.ROOT);
                if (filterByChair || subjectsWithSpecificProf.contains(code)) {
                    continue;
                }
            }
            filtered.add(row);
        }
        return filtered;
    }

    private static List<CandidateDocument> filterOutRedundantForoGeneral(List<CandidateDocument> profs,
                                                                         List<CandidateDocument> sections,
                                                                         Map<String, Set<String>> subjectAliases) {
        if (profs == null || profs.isEmpty()) return List.of();
        Set<String> subjectsWithRealChairsOrSections = new LinkedHashSet<>();
        for (CandidateDocument prof : profs) {
            if (prof != null && !isForoGeneralCandidate(prof)) {
                subjectsWithRealChairsOrSections.addAll(extractSubjectKeys(prof, subjectAliases));
            }
        }
        for (CandidateDocument section : sections) {
            if (section != null) {
                subjectsWithRealChairsOrSections.addAll(extractSubjectKeys(section, subjectAliases));
            }
        }
        List<CandidateDocument> out = new ArrayList<>(profs.size());
        for (CandidateDocument prof : profs) {
            if (prof == null) continue;
            if (isForoGeneralCandidate(prof)
                    && sharesSubject(subjectsWithRealChairsOrSections, extractSubjectKeys(prof, subjectAliases))) {
                continue;
            }
            out.add(prof);
        }
        return out;
    }

    private static boolean isForoGeneralCandidate(CandidateDocument doc) {
        if (doc == null) return false;
        String normTitle = AcademicReranker.normalize(doc.title());
        if (normTitle.startsWith("foro general") || normTitle.startsWith("catedra foro general")) {
            return true;
        }
        String normSnippet = AcademicReranker.normalize(doc.bodyOrSnippet());
        return normSnippet.startsWith("espacio de foro general")
                || normSnippet.startsWith("espacio de catedra foro general");
    }

    private static CandidateDocument toConciseSectionCandidate(CandidateDocument section) {
        String header = extractSectionHeader(section);
        String concise = header.isBlank() ? section.bodyOrSnippet() : "";
        return new CandidateDocument(
                section.id(), section.type(), section.resourceKind(), section.title(),
                concise, section.subjectCode(), section.subjectName(), section.badge(),
                section.outdated(), section.netVotes(), section.baseLexicalScore());
    }

    private static CandidateDocument toSchedulesOnlySectionCandidate(CandidateDocument section) {
        String header = extractSectionHeader(section);
        String schedules = extractSectionSchedules(section);
        String chairLabel = extractSectionLeadChairLabel(section, header);
        StringBuilder sb = new StringBuilder();
        if (!chairLabel.isBlank()) {
            sb.append(chairLabel).append(" — ");
        }
        sb.append(header.isBlank() ? "Comisión" : header);
        if (!schedules.isBlank()) {
            sb.append(". Horarios: ").append(schedules).append('.');
        } else {
            sb.append('.');
        }
        return replaceSnippet(section, sb.toString());
    }

    private List<CandidateDocument> enrichGuideCandidatesWithSections(List<CandidateDocument> guideDocs,
                                                                      List<CandidateDocument> sections) {
        if (guideDocs == null || guideDocs.isEmpty() || sections == null || sections.isEmpty()) {
            return guideDocs == null ? List.of() : guideDocs;
        }
        Map<String, Set<String>> subjectAliases = loadSubjectCodeAliases();
        List<CandidateDocument> out = new ArrayList<>(guideDocs.size());
        for (CandidateDocument doc : guideDocs) {
            if (doc != null && doc.id() != null && doc.id().contains("-c")) {
                out.add(appendMatchingSectionDetails(doc, sections, subjectAliases, false, false));
            } else {
                out.add(doc);
            }
        }
        return out;
    }

    private static CandidateDocument appendMatchingSectionDetails(CandidateDocument target,
                                                                  List<CandidateDocument> sections,
                                                                  Map<String, Set<String>> subjectAliases,
                                                                  boolean conciseListing,
                                                                  boolean schedulesOnly) {
        Set<String> targetKeys = extractSubjectKeys(target, subjectAliases);
        Set<String> surnameTokens = extractChairSurnameTokens(target);
        String originalSnippet = target.bodyOrSnippet() == null ? "" : target.bodyOrSnippet().trim();
        String baseSnippet = stripChairSpaceIntro(originalSnippet);
        if (conciseListing || schedulesOnly) {
            baseSnippet = stripForumProfessors(baseSnippet);
        }
        boolean baseChanged = !baseSnippet.equals(originalSnippet);
        if (surnameTokens.isEmpty()) {
            return (conciseListing || schedulesOnly || baseChanged) ? replaceSnippet(target, baseSnippet) : target;
        }
        List<String> matchedDetails = new ArrayList<>();
        for (CandidateDocument section : sections) {
            if (!sharesSubject(targetKeys, extractSubjectKeys(section, subjectAliases))) {
                continue;
            }
            Set<String> sectionProfTokens = extractSectionProfessorTokens(section);
            boolean matchesSurname = surnameTokens.stream().anyMatch(sectionProfTokens::contains);
            if (matchesSurname) {
                String detail;
                if (schedulesOnly) {
                    detail = formatScheduleOnlySectionDetail(section);
                } else if (conciseListing) {
                    detail = extractSectionHeader(section);
                } else {
                    detail = formatSectionDetailForChair(section);
                }
                if (!detail.isBlank() && !matchedDetails.contains(detail)) {
                    matchedDetails.add(detail);
                }
            }
        }
        if (matchedDetails.isEmpty()) {
            return (conciseListing || schedulesOnly || baseChanged) ? replaceSnippet(target, baseSnippet) : target;
        }
        if (schedulesOnly) {
            String chairLabel = extractChairNameFromTitle(target);
            String prefix = chairLabel.isBlank() ? "" : chairLabel + " — ";
            return replaceSnippet(target, (prefix + String.join(" ", matchedDetails)).trim());
        }
        String suffix = conciseListing
                ? String.join(", ", matchedDetails) + "."
                : String.join(" ", matchedDetails);
        String enrichedSnippet = baseSnippet.isEmpty() ? suffix : baseSnippet + " " + suffix;
        return replaceSnippet(target, enrichedSnippet.trim());
    }

    private static String extractSectionSchedules(CandidateDocument section) {
        String snippet = section.bodyOrSnippet() == null ? "" : section.bodyOrSnippet();
        int horIdx = snippet.indexOf("Horarios: ");
        if (horIdx < 0) return "";
        String rest = snippet.substring(horIdx + "Horarios: ".length());
        int endIdx = rest.indexOf(". Sede:");
        if (endIdx < 0) endIdx = rest.indexOf(". Modalidad:");
        if (endIdx < 0) endIdx = rest.indexOf(". Puntaje");
        if (endIdx < 0 && rest.endsWith(".")) endIdx = rest.length() - 1;
        return (endIdx >= 0 ? rest.substring(0, endIdx) : rest).trim();
    }

    private static String formatScheduleOnlySectionDetail(CandidateDocument section) {
        String header = extractSectionHeader(section);
        String schedules = extractSectionSchedules(section);
        if (header.isBlank() && schedules.isBlank()) return "";
        if (schedules.isBlank()) return header + ".";
        return (header.isBlank() ? "" : header + ". ") + "Horarios: " + schedules + ".";
    }

    private static String extractChairNameFromTitle(CandidateDocument target) {
        if (target == null || target.title() == null) return "";
        String title = target.title().trim();
        int dashIdx = title.lastIndexOf(" - ");
        return dashIdx > 0 ? title.substring(0, dashIdx).trim() : title;
    }

    private static String extractSectionLeadChairLabel(CandidateDocument section, String header) {
        String snippet = section.bodyOrSnippet() == null ? "" : section.bodyOrSnippet();
        int docIdx = snippet.indexOf("Docentes:");
        if (docIdx < 0) return "";
        String rest = snippet.substring(docIdx + "Docentes:".length());
        int endIdx = rest.indexOf(". Horarios:");
        if (endIdx < 0) endIdx = rest.indexOf(". Sede:");
        if (endIdx < 0) endIdx = rest.indexOf('.');
        String profSource = (endIdx >= 0 ? rest.substring(0, endIdx) : rest).trim();
        if (profSource.isEmpty()) return "";
        String[] entries = profSource.contains("(") ? profSource.split("(?<=\\))\\s*,\\s*") : profSource.split(",");
        String chosen = "";
        for (String entry : entries) {
            String trimmed = entry.trim();
            int pStart = trimmed.lastIndexOf('(');
            int pEnd = trimmed.lastIndexOf(')');
            if (pStart >= 0 && pEnd > pStart) {
                String role = AcademicReranker.normalize(trimmed.substring(pStart + 1, pEnd));
                if (role.contains("titular") || role.contains("asociado") || role.contains("adjunto")) {
                    chosen = trimmed.substring(0, pStart).trim();
                    break;
                }
                if (chosen.isEmpty() && (role.contains("jtp") || role.contains("jefe"))) {
                    chosen = trimmed.substring(0, pStart).trim();
                }
            } else if (chosen.isEmpty()) {
                chosen = trimmed;
            }
        }
        if (chosen.isBlank()) return "";
        String normChosen = AcademicReranker.normalize(chosen);
        String firstToken = normChosen.split("\\s+")[0];
        if (!firstToken.isBlank() && AcademicReranker.normalize(header).contains(firstToken)) {
            return "";
        }
        String displayName = chosen.contains(",") ? chosen.substring(0, chosen.indexOf(',')).trim() : chosen;
        return "Cátedra " + displayName;
    }

    private static CandidateDocument replaceSnippet(CandidateDocument target, String newSnippet) {
        return new CandidateDocument(
                target.id(),
                target.type(),
                target.resourceKind(),
                target.title(),
                newSnippet,
                target.subjectCode(),
                target.subjectName(),
                target.badge(),
                target.outdated(),
                target.netVotes(),
                target.baseLexicalScore()
        );
    }

    public static String stripChairSpaceIntro(String snippet) {
        if (snippet == null) return "";
        String trimmed = snippet.trim();
        if (!trimmed.regionMatches(true, 0, "Espacio de ", 0, "Espacio de ".length())) {
            return trimmed;
        }
        int paraIdx = trimmed.indexOf(" para ");
        int docIdx = trimmed.indexOf("Docentes del foro:");
        int searchFrom = (paraIdx >= 0 && (docIdx < 0 || paraIdx < docIdx)) ? paraIdx : 0;
        int dotIdx = trimmed.indexOf('.', searchFrom);
        if (dotIdx >= 0) {
            return trimmed.substring(dotIdx + 1).trim();
        }
        return "";
    }

    private static String stripForumProfessors(String snippet) {
        if (snippet == null) return "";
        int idx = snippet.indexOf("Docentes del foro:");
        return idx >= 0 ? snippet.substring(0, idx).trim() : snippet.trim();
    }

    private static List<CandidateDocument> appendMissingCommunityRatingNote(List<CandidateDocument> candidates) {
        if (candidates == null || candidates.isEmpty()) return List.of();
        String note = "Puntaje de la comunidad: Todavía no hay puntaje de la comunidad registrado para esta cátedra.";
        List<CandidateDocument> out = new ArrayList<>(candidates.size());
        for (int i = 0; i < candidates.size(); i++) {
            CandidateDocument doc = candidates.get(i);
            if (doc == null) continue;
            if (i == 0) {
                String current = doc.bodyOrSnippet() == null ? "" : doc.bodyOrSnippet().trim();
                if (!current.contains("Todavía no hay puntaje de la comunidad registrado")) {
                    out.add(replaceSnippet(doc, current.isEmpty() ? note : current + " " + note));
                    continue;
                }
            }
            out.add(doc);
        }
        return out;
    }

    private Map<String, Set<String>> loadSubjectCodeAliases() {
        long now = System.currentTimeMillis();
        SubjectAliasesCache cached = subjectAliasesCache;
        if (cached != null && now < cached.expiresAtMillis()) {
            return cached.aliases();
        }
        Map<String, Set<String>> aliases = new java.util.HashMap<>();
        try {
            jdbc.query("SELECT code, forum_subject_code FROM forum_subject_codes", (rs, i) -> {
                String code = rs.getString("code");
                String forumCode = rs.getString("forum_subject_code");
                if (code != null && !code.isBlank() && forumCode != null && !forumCode.isBlank()) {
                    String upperCode = code.trim().toUpperCase(java.util.Locale.ROOT);
                    String upperForum = forumCode.trim().toUpperCase(java.util.Locale.ROOT);
                    aliases.computeIfAbsent(upperCode, k -> new LinkedHashSet<>()).add(upperForum);
                    aliases.computeIfAbsent(upperForum, k -> new LinkedHashSet<>()).add(upperCode);
                }
                return null;
            });
            if (!aliases.isEmpty()) {
                subjectAliasesCache = new SubjectAliasesCache(aliases, now + STATIC_CACHE_TTL_MS);
            }
        } catch (DataAccessException e) {
            log.debug("No se pudieron cargar alias de códigos de materia: {}", e.getMessage());
        }
        return aliases;
    }

    private static Set<String> extractSubjectKeys(CandidateDocument doc, Map<String, Set<String>> aliases) {
        Set<String> keys = new LinkedHashSet<>();
        if (doc == null) return keys;
        if (doc.subjectCode() != null && !doc.subjectCode().isBlank()) {
            String code = doc.subjectCode().trim().toUpperCase(java.util.Locale.ROOT);
            keys.add("code:" + code);
            for (String alias : aliases.getOrDefault(code, Set.of())) {
                keys.add("code:" + alias);
            }
        }
        if (doc.subjectName() != null && !doc.subjectName().isBlank()) {
            String normName = AcademicReranker.normalize(doc.subjectName());
            if (!normName.isBlank()) {
                keys.add("name:" + normName);
            }
        }
        return keys;
    }

    private static boolean sharesSubject(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        for (String key : b) {
            if (a.contains(key)) return true;
        }
        return false;
    }

    private static final Set<String> CHAIR_GENERIC_TOKENS = Set.of(
            "catedra", "catedras", "foro", "general", "comunidad", "comunitaria", "guia", "fiuba",
            "todas", "las", "los", "del", "para", "por", "con", "sin", "una", "uno"
    );

    private static Set<String> extractChairSurnameTokens(CandidateDocument doc) {
        String title = doc.title() == null ? "" : doc.title().trim();
        if (title.startsWith("Guía comunitaria - ")) {
            title = title.substring("Guía comunitaria - ".length()).trim();
            if (doc.subjectName() != null && !doc.subjectName().isBlank()) {
                String suffix = " (" + doc.subjectName().trim() + ")";
                if (title.endsWith(suffix)) {
                    title = title.substring(0, title.length() - suffix.length()).trim();
                }
            }
        }
        int dashIdx = title.indexOf(" - ");
        String chairPart = dashIdx > 0 ? title.substring(0, dashIdx) : title;

        Set<String> subjectTokens = new LinkedHashSet<>();
        if (doc.subjectName() != null) {
            for (String tok : AcademicReranker.normalize(doc.subjectName()).split("[^a-z0-9]+")) {
                if (tok.length() >= 2) subjectTokens.add(tok);
            }
        }

        // Preferimos los tokens fuera de paréntesis (p. ej. "Re" en "Re (Mariano)") para no confundir nombres de pila.
        String outsideParens = chairPart.replaceAll("\\([^)]*\\)", " ").trim();
        Set<String> tokens = extractPersonTokens(outsideParens, subjectTokens);
        if (!tokens.isEmpty()) {
            return tokens;
        }
        tokens = extractPersonTokens(chairPart, subjectTokens);
        if (!tokens.isEmpty()) {
            return tokens;
        }

        String snippet = doc.bodyOrSnippet() == null ? "" : doc.bodyOrSnippet();
        int profIdx = snippet.indexOf("Docentes del foro:");
        if (profIdx >= 0) {
            return extractPersonTokens(snippet.substring(profIdx + "Docentes del foro:".length()), subjectTokens);
        }
        return Set.of();
    }

    private static Set<String> extractSectionProfessorTokens(CandidateDocument section) {
        String snippet = section.bodyOrSnippet() == null ? "" : section.bodyOrSnippet();
        String source = null;
        int docIdx = snippet.indexOf("Docentes:");
        int forumDocIdx = docIdx < 0 ? snippet.indexOf("Docentes del foro:") : -1;
        if (docIdx >= 0) {
            String rest = snippet.substring(docIdx + "Docentes:".length());
            int endIdx = rest.indexOf(". Horarios:");
            if (endIdx < 0) endIdx = rest.indexOf(". Sede:");
            if (endIdx < 0) endIdx = rest.indexOf(". Modalidad:");
            if (endIdx < 0) endIdx = rest.indexOf('.');
            source = endIdx >= 0 ? rest.substring(0, endIdx) : rest;
        } else if (forumDocIdx >= 0) {
            String rest = snippet.substring(forumDocIdx + "Docentes del foro:".length());
            int endIdx = rest.indexOf('.');
            source = endIdx >= 0 ? rest.substring(0, endIdx) : rest;
        }
        if (source == null || source.isBlank()) {
            return Set.of();
        }

        // Prioriza Titular / Asociado / Adjunto sobre JTP / ayudantes cuando los docentes incluyen rol entre paréntesis.
        String normSource = AcademicReranker.normalize(source);
        boolean hasRoleAnnotations = normSource.contains("(titular")
                || normSource.contains("(asociado")
                || normSource.contains("(adjunto")
                || normSource.contains("profesor titular")
                || normSource.contains("profesor asociado")
                || normSource.contains("profesor adjunto")
                || normSource.contains("(jtp")
                || normSource.contains("(jefe")
                || normSource.contains("ayudante");
        if (!hasRoleAnnotations) {
            return extractPersonTokens(source, Set.of());
        }

        String[] entries = source.contains("(") ? source.split("(?<=\\))\\s*,\\s*") : source.split(",");
        List<String> leadEntries = new ArrayList<>();
        List<String> jtpEntries = new ArrayList<>();
        for (String entry : entries) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) continue;
            int parenStart = trimmed.lastIndexOf('(');
            int parenEnd = trimmed.lastIndexOf(')');
            if (parenStart >= 0 && parenEnd > parenStart) {
                String role = AcademicReranker.normalize(trimmed.substring(parenStart + 1, parenEnd));
                if (role.contains("titular") || role.contains("asociado") || role.contains("adjunto")) {
                    leadEntries.add(trimmed.substring(0, parenStart).trim());
                } else if (role.contains("jtp") || role.contains("jefe")) {
                    jtpEntries.add(trimmed.substring(0, parenStart).trim());
                }
            }
        }
        if (!leadEntries.isEmpty()) {
            return extractPersonTokens(String.join(" ", leadEntries), Set.of());
        }
        if (!jtpEntries.isEmpty()) {
            return extractPersonTokens(String.join(" ", jtpEntries), Set.of());
        }
        return extractPersonTokens(source, Set.of());
    }

    private static Set<String> extractPersonTokens(String text, Set<String> excluded) {
        Set<String> tokens = new LinkedHashSet<>();
        if (text == null || text.isBlank()) return tokens;
        for (String tok : AcademicReranker.normalize(text).split("[^a-z0-9]+")) {
            if (tok.length() >= 2 && !CHAIR_GENERIC_TOKENS.contains(tok) && !excluded.contains(tok)) {
                tokens.add(tok);
            }
        }
        return tokens;
    }

    private static String extractSectionHeader(CandidateDocument section) {
        String title = section.title() == null ? "" : section.title().trim();
        int dashIdx = title.indexOf(" - ");
        String header = dashIdx > 0 ? title.substring(0, dashIdx).trim() : title;
        if (AcademicReranker.normalize(header).startsWith("catedra ")) {
            header = "Comisión " + header.substring(header.indexOf(' ') + 1).trim();
        }
        return header;
    }

    private static String formatSectionDetailForChair(CandidateDocument section) {
        String header = extractSectionHeader(section);
        String snippet = section.bodyOrSnippet() == null ? "" : section.bodyOrSnippet().trim();
        String details = snippet;
        int firstDot = snippet.indexOf(". ");
        if (firstDot >= 0 && (snippet.startsWith("Comisión ") || snippet.startsWith("Cátedra / comisión "))) {
            details = snippet.substring(firstDot + 2).trim();
        }
        if (header.isBlank()) return details;
        if (details.isBlank()) return header + ".";
        return header + ": " + details;
    }

    private static String formatProfessorshipTitle(String name, String subjectName) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            return subjectName == null ? "" : subjectName;
        }
        String norm = AcademicReranker.normalize(cleanName);
        String prefix = norm.startsWith("catedra") ? cleanName : "Cátedra " + cleanName;
        return subjectName == null || subjectName.isBlank() ? prefix : prefix + " - " + subjectName;
    }

    private static String formatProfessorshipSnippetPrefix(String name, String subjectName, List<String> professors) {
        String cleanName = name == null ? "" : name.trim();
        String norm = AcademicReranker.normalize(cleanName);
        StringBuilder sb = new StringBuilder();
        sb.append("Espacio de ");
        sb.append(norm.startsWith("catedra") ? cleanName : "cátedra " + cleanName);
        sb.append(" para ").append(subjectName).append('.');
        if (professors != null && !professors.isEmpty()) {
            sb.append(" Docentes del foro: ").append(String.join(", ", professors)).append('.');
        }
        return sb.toString();
    }

    private static List<String> readStringArrayColumn(java.sql.ResultSet rs, String column) {
        try {
            java.sql.Array arr = rs.getArray(column);
            if (arr != null && arr.getArray() instanceof String[] values) {
                List<String> out = new ArrayList<>(values.length);
                for (String val : values) {
                    if (val != null && !val.isBlank()) out.add(val.trim());
                }
                return out;
            }
        } catch (java.sql.SQLException ignored) {
        }
        return List.of();
    }

    private static String safeColumn(java.sql.ResultSet rs, String column) {
        try {
            return rs.getString(column);
        } catch (java.sql.SQLException e) {
            return null;
        }
    }

    public static boolean mentionsProfessorshipOrCommission(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        if (isCalendarIntentQuery(normalizedQuery)) return false;
        String withoutSummer = normalizedQuery.replaceAll("\\bcursos? de verano\\b", "").trim();
        return withoutSummer.contains("catedra")
                || withoutSummer.contains("curso")
                || withoutSummer.contains("cursos")
                || withoutSummer.contains("comision")
                || withoutSummer.contains("comisiones")
                || withoutSummer.contains("docente")
                || withoutSummer.contains("profesor")
                || withoutSummer.contains("profe");
    }

    private List<CandidateDocument> fetchCalendarEventsByMonth(int month, Long userId) {
        List<CandidateDocument> out = new ArrayList<>();
        String academicSql = "SELECT id, title, description, category, start_date, end_date, start_time, end_time, location "
                + "FROM academic_events "
                + "WHERE (EXTRACT(MONTH FROM start_date) = ? OR EXTRACT(MONTH FROM COALESCE(end_date, start_date)) = ?) "
                + "ORDER BY start_date ASC, start_time ASC NULLS LAST LIMIT " + CANDIDATE_LIMIT_PER_KIND;
        try {
            out.addAll(jdbc.query(academicSql, (rs, i) -> {
                String startDate = safeDateString(rs, "start_date");
                String endDate = safeDateString(rs, "end_date");
                String startTime = safeTimeString(rs, "start_time");
                String endTime = safeTimeString(rs, "end_time");
                String location = rs.getString("location");
                String desc = rs.getString("description");
                String snippet = formatAcademicEventSnippet(startDate, endDate, startTime, endTime, location, desc);
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.ACADEMIC_EVENT,
                        rs.getString("title"),
                        snippet,
                        null,
                        null,
                        "Evento académico",
                        false,
                        0,
                        0.85
                );
            }, month, month));
        } catch (DataAccessException e) {
            log.warn("Error consultando eventos por mes para el asistente: {}", e.getMessage());
        }
        if (userId != null) {
            out.addAll(queryUserEvents(
                    userId,
                    "(EXTRACT(MONTH FROM start_date) = ? OR EXTRACT(MONTH FROM COALESCE(end_date, start_date)) = ?)",
                    List.of(),
                    0.88,
                    month, month));
        }
        return out;
    }

    private List<CandidateDocument> fetchCalendarPeriodEvents(List<String> terms, String normalizedQuery) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String titleNorm = normalizeSql("title");
        String descNorm = normalizeSql("COALESCE(description, '')");
        String catNorm = normalizeSql("category");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + titleNorm + " LIKE ? OR " + descNorm + " LIKE ? OR " + catNorm + " LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        boolean asksDesinscripcion = normalizedQuery != null
                && (normalizedQuery.contains("desinscripcion") || normalizedQuery.contains("baja"));
        boolean asksVerano = terms.contains("verano")
                || (normalizedQuery != null && normalizedQuery.contains("verano"));

        boolean asksSegundoCuatri = normalizedQuery != null
                && normalizedQuery.matches(".*\\b(?:(?:segundo|2do|2o|2)\\s+cuatri(?:mestre)?|2c)\\b.*");
        boolean asksPrimerCuatri = normalizedQuery != null
                && normalizedQuery.matches(".*\\b(?:(?:primer|1er|1o|1)\\s+cuatri(?:mestre)?|1c)\\b.*");

        StringBuilder where = new StringBuilder("(").append(String.join(" OR ", clauses)).append(")");
        if (asksVerano) {
            where.append(" AND (").append(titleNorm).append(" LIKE '%verano%' OR ")
                    .append(descNorm).append(" LIKE '%verano%' OR ")
                    .append(catNorm).append(" LIKE '%verano%')");
        }
        if (asksSegundoCuatri && !asksPrimerCuatri) {
            where.append(" AND EXTRACT(MONTH FROM start_date) >= 7");
            if (!asksVerano) {
                where.append(" AND category <> 'CURSOS_VERANO'");
            }
        } else if (asksPrimerCuatri && !asksSegundoCuatri) {
            where.append(" AND EXTRACT(MONTH FROM start_date) <= 6");
        }
        if (terms.contains("inscripcion") && !asksDesinscripcion) {
            where.append(" AND ").append(titleNorm).append(" NOT LIKE '%desinscripcion%'");
        }

        String sql = "SELECT id, title, description, category, start_date, end_date, start_time, end_time, location "
                + "FROM academic_events "
                + "WHERE " + where + " "
                + "ORDER BY CASE WHEN COALESCE(end_date, start_date) >= CURRENT_DATE THEN 0 ELSE 1 END ASC, "
                + "start_date ASC, start_time ASC NULLS LAST LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        record ScoredEvent(CandidateDocument doc, long matchedCount) {}
        try {
            List<ScoredEvent> fetched = jdbc.query(sql, (rs, i) -> {
                String title = rs.getString("title");
                String desc = rs.getString("description");
                String category = rs.getString("category");
                String startDate = safeDateString(rs, "start_date");
                String endDate = safeDateString(rs, "end_date");
                String startTime = safeTimeString(rs, "start_time");
                String endTime = safeTimeString(rs, "end_time");
                String location = rs.getString("location");
                String snippet = formatAcademicEventSnippet(startDate, endDate, startTime, endTime, location, desc);

                String hay = AcademicReranker.normalize(
                        (title == null ? "" : title) + " " + (desc == null ? "" : desc) + " " + (category == null ? "" : category));
                long matchedCount = terms.stream().filter(hay::contains).count();
                double score = 0.75 + (terms.isEmpty() ? 0.0 : (0.20 * matchedCount / terms.size()));
                if (!asksVerano && "CURSOS_VERANO".equalsIgnoreCase(category)) {
                    score -= 0.08;
                }

                CandidateDocument doc = new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.ACADEMIC_EVENT,
                        title,
                        snippet,
                        null,
                        null,
                        "Evento académico",
                        false,
                        0,
                        Math.max(0.45, score)
                );
                return new ScoredEvent(doc, matchedCount);
            }, params.toArray());

            if (fetched.isEmpty()) {
                return List.of();
            }
            long maxMatched = fetched.stream().mapToLong(ScoredEvent::matchedCount).max().orElse(0);
            if (terms.size() >= 2 && maxMatched == terms.size()) {
                return fetched.stream()
                        .filter(se -> se.matchedCount() == terms.size())
                        .map(ScoredEvent::doc)
                        .toList();
            }
            return fetched.stream().map(ScoredEvent::doc).toList();
        } catch (DataAccessException e) {
            log.warn("Error consultando períodos del calendario para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchAcademicEvents(List<String> terms) {
        if (terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String titleNorm = normalizeSql("title");
        String descNorm = normalizeSql("description");
        String catNorm = normalizeSql("category");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + titleNorm + " LIKE ? OR " + descNorm + " LIKE ? OR " + catNorm + " LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
        }

        String sql = "SELECT id, title, description, start_date "
                + "FROM academic_events "
                + "WHERE (" + String.join(" OR ", clauses) + ") "
                + "AND COALESCE(end_date, start_date) >= CURRENT_DATE "
                + "ORDER BY start_date ASC LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        try {
            return jdbc.query(sql, (rs, i) -> {
                String startDate = rs.getDate("start_date") != null ? rs.getDate("start_date").toString() : "";
                String desc = rs.getString("description");
                String snippet = (startDate.isEmpty() ? "" : "Fecha: " + startDate + ". ")
                        + (desc == null ? "" : desc);
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.ACADEMIC_EVENT,
                        rs.getString("title"),
                        snippet,
                        null,
                        null,
                        "Evento académico",
                        false,
                        0,
                        0.0
                );
            }, params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando eventos académicos para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchUpcomingAcademicEvents() {
        String sql = "SELECT id, title, description, category, start_date, end_date, start_time, end_time, location "
                + "FROM academic_events "
                + "WHERE start_date >= CURRENT_DATE AND start_date <= (CURRENT_DATE + 7) "
                + "ORDER BY start_date ASC, start_time ASC NULLS LAST LIMIT 8";
        try {
            return jdbc.query(sql, (rs, i) -> {
                String startDate = rs.getDate("start_date") != null ? rs.getDate("start_date").toString() : "";
                String endDate = safeDateString(rs, "end_date");
                String startTime = safeTimeString(rs, "start_time");
                String endTime = safeTimeString(rs, "end_time");
                String location = rs.getString("location");
                String desc = rs.getString("description");
                String snippet = formatAcademicEventSnippet(startDate, endDate, startTime, endTime, location, desc);
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.ACADEMIC_EVENT,
                        rs.getString("title"),
                        snippet,
                        null,
                        null,
                        "Evento académico",
                        false,
                        0,
                        0.75
                );
            });
        } catch (DataAccessException e) {
            log.warn("Error consultando próximos eventos del calendario: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchOpportunities(List<String> terms) {
        return fetchOpportunities(terms, java.util.OptionalInt.empty());
    }

    private List<CandidateDocument> fetchOpportunities(List<String> terms, java.util.OptionalInt requestedMonth) {
        List<String> topicTerms = terms == null ? List.of() : terms.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(AcademicReranker::normalize)
                .filter(t -> !OPPORTUNITY_STOP_TERMS.contains(t) && !CALENDAR_MONTH_WORDS.contains(t))
                .distinct()
                .limit(6)
                .toList();

        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        clauses.add("category IN ('CHARLAS', 'TALLERES', 'ACTIVIDADES')");
        clauses.add("end_date >= CURRENT_DATE");
        if (requestedMonth != null && requestedMonth.isPresent()) {
            clauses.add("(EXTRACT(MONTH FROM start_date) = ? OR EXTRACT(MONTH FROM COALESCE(end_date, start_date)) = ?)");
            params.add(requestedMonth.getAsInt());
            params.add(requestedMonth.getAsInt());
        }

        if (!topicTerms.isEmpty()) {
            List<String> topicClauses = new ArrayList<>();
            String titleNorm = normalizeSql("title");
            String descNorm = normalizeSql("COALESCE(description, '')");
            String locNorm = normalizeSql("COALESCE(location, '')");
            for (String term : topicTerms) {
                String pattern = "%" + term + "%";
                topicClauses.add("(" + titleNorm + " LIKE ? OR " + descNorm + " LIKE ? OR " + locNorm + " LIKE ?)");
                params.add(pattern);
                params.add(pattern);
                params.add(pattern);
            }
            clauses.add("(" + String.join(" OR ", topicClauses) + ")");
        }

        String sql = "SELECT id, title, description, category, start_date, end_date, start_time, end_time, location "
                + "FROM academic_events "
                + "WHERE " + String.join(" AND ", clauses) + " "
                + "ORDER BY start_date ASC, start_time ASC NULLS LAST LIMIT 10";
        try {
            return jdbc.query(sql, (rs, i) -> {
                String startDate = rs.getDate("start_date") != null ? rs.getDate("start_date").toString() : "";
                String endDate = safeDateString(rs, "end_date");
                String startTime = safeTimeString(rs, "start_time");
                String endTime = safeTimeString(rs, "end_time");
                String location = rs.getString("location");
                String desc = rs.getString("description");
                String category = rs.getString("category");
                String badge = switch (category == null ? "" : category.toUpperCase(java.util.Locale.ROOT)) {
                    case "CHARLAS" -> "Oportunidad · Charla";
                    case "TALLERES" -> "Oportunidad · Taller";
                    case "ACTIVIDADES" -> "Oportunidad · Actividad";
                    default -> "Oportunidad";
                };
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.ACADEMIC_EVENT,
                        rs.getString("title"),
                        formatAcademicEventSnippet(startDate, endDate, startTime, endTime, location, desc),
                        null,
                        null,
                        badge,
                        false,
                        0,
                        0.85
                );
            }, params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando oportunidades y talleres para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private static String formatAcademicEventSnippet(
            String startDate, String endDate, String startTime, String endTime, String location, String desc) {
        StringBuilder snippet = new StringBuilder();
        if (!startDate.isEmpty()) {
            snippet.append("Fecha: ").append(startDate);
            if (!endDate.isEmpty() && !endDate.equals(startDate)) {
                snippet.append(" al ").append(endDate);
            }
            if (!startTime.isEmpty()) {
                snippet.append(" ").append(startTime);
                if (!endTime.isEmpty()) {
                    snippet.append("–").append(endTime);
                }
            }
            snippet.append(". ");
        }
        if (location != null && !location.isBlank()) snippet.append(location).append(". ");
        if (desc != null && !desc.isBlank()) snippet.append(desc);
        return snippet.toString();
    }

    private static final Set<String> CALENDAR_MONTH_WORDS = Set.of(
            "enero", "febrero", "marzo", "abril", "mayo", "junio",
            "julio", "agosto", "septiembre", "setiembre", "octubre", "noviembre", "diciembre"
    );

    private static final Set<String> OPPORTUNITY_STOP_TERMS = Set.of(
            "oportunidad", "oportunidades", "charla", "charlas", "taller", "talleres",
            "actividad", "actividades", "feria", "ferias", "seminario", "seminarios",
            "jornada", "jornadas", "evento", "eventos", "agenda", "calendario",
            "disponible", "disponibles", "vigente", "vigentes", "abierto", "abierta",
            "abiertos", "abiertas", "proximo", "proxima", "proximos", "proximas"
    );

    private static String safeDateString(java.sql.ResultSet rs, String column) {
        try {
            java.sql.Date d = rs.getDate(column);
            return d != null ? d.toString() : "";
        } catch (java.sql.SQLException e) {
            return "";
        }
    }

    private static String safeTimeString(java.sql.ResultSet rs, String column) {
        try {
            java.sql.Time t = rs.getTime(column);
            if (t == null) return "";
            String s = t.toString();
            return s.substring(0, Math.min(5, s.length()));
        } catch (java.sql.SQLException e) {
            return "";
        }
    }

    private List<CandidateDocument> fetchUserEvents(Long userId, List<String> terms, boolean nextSevenDaysOnly) {
        String dateFilter = nextSevenDaysOnly
                ? "start_date >= CURRENT_DATE AND start_date <= (CURRENT_DATE + 7)"
                : "COALESCE(end_date, start_date) >= CURRENT_DATE";
        return queryUserEvents(userId, dateFilter, terms, null);
    }

    private List<CandidateDocument> queryUserEvents(Long userId, String dateFilter, List<String> terms,
                                                    Double fixedScore, Object... extraParams) {
        if (userId == null) return List.of();
        String sql = "SELECT id, title, description, category, start_date, end_date, start_time "
                + "FROM user_events "
                + "WHERE user_id = ? AND " + dateFilter + " "
                + "ORDER BY start_date ASC LIMIT 8";
        List<Object> params = new ArrayList<>();
        params.add(userId);
        if (extraParams != null) {
            java.util.Collections.addAll(params, extraParams);
        }
        try {
            return jdbc.query(sql, (rs, i) -> {
                String title = rs.getString("title");
                String startDate = safeDateString(rs, "start_date");
                String endDate = safeDateString(rs, "end_date");
                String startTime = safeTimeString(rs, "start_time");
                String desc = rs.getString("description");
                String cat = rs.getString("category");
                String body = (cat != null && !cat.isBlank() ? "[" + cat + "] " : "")
                        + (desc != null && !desc.isBlank() ? desc : "");
                String snippet = formatAcademicEventSnippet(startDate, endDate, startTime, "", null, body);
                String hay = AcademicReranker.normalize(
                        (title == null ? "" : title) + " " + (desc == null ? "" : desc) + " " + (cat == null ? "" : cat));
                boolean matchesTerm = terms == null || terms.isEmpty() || terms.stream().anyMatch(hay::contains);
                double score = fixedScore != null ? fixedScore : (matchesTerm ? 0.82 : 0.76);
                return new CandidateDocument(
                        "user-event-" + rs.getLong("id"),
                        SourceType.RESOURCE,
                        ResourceKind.ACADEMIC_EVENT,
                        title,
                        snippet,
                        null,
                        null,
                        "Agenda personal",
                        false,
                        0,
                        score
                );
            }, params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando agenda personal para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private List<CandidateDocument> fetchOpenWorkGroups(List<String> thematicTerms,
                                                      Map<String, String> targetSubjects,
                                                      AcademicContext context) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            appendSubjectCodeFilter(clauses, params, targetSubjects.keySet());
        } else if (context != null) {
            if (!context.hasCurrentCourses()) {
                return List.of();
            }
            appendSubjectCodeFilter(clauses, params, context.materiasCursando());
        }

        if (clauses.isEmpty() && thematicTerms != null && !thematicTerms.isEmpty()) {
            String propNorm = normalizeSql("wg.proposal");
            String subjNorm = normalizeSql("asub.name");
            String codeNorm = normalizeSql("cs.course_code");
            for (String term : thematicTerms) {
                String like = "%" + term + "%";
                clauses.add("(" + propNorm + " LIKE ? OR " + subjNorm + " LIKE ? OR lower(asub.code) LIKE ? OR " + codeNorm + " LIKE ?)");
                params.add(like);
                params.add(like);
                params.add(like);
                params.add(like);
            }
        }
        String filter = clauses.isEmpty() ? "" : " AND (" + String.join(" OR ", clauses) + ")";
        String sql = "SELECT wg.id, wg.proposal, wg.availability, wg.member_count, wg.capacity, "
                + "cs.course_code, asub.code AS subject_code, asub.name AS subject_name "
                + "FROM work_groups wg "
                + "JOIN course_sections cs ON cs.id = wg.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "WHERE wg.accepting_requests = true AND wg.member_count < wg.capacity" + filter + " "
                + "ORDER BY wg.created_at DESC LIMIT 8";
        try {
            return jdbc.query(sql, (rs, i) -> mapWorkGroupCandidate(rs, 0.85), params.toArray());
        } catch (Exception e) {
            log.warn("Error consultando grupos de trabajo abiertos: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private List<CandidateDocument> fetchActiveCourseExchanges(List<String> thematicTerms,
                                                             Map<String, String> targetSubjects,
                                                             AcademicContext context) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            appendSubjectCodeFilter(clauses, params, targetSubjects.keySet());
        } else if (context != null) {
            if (!context.hasCurrentCourses()) {
                return List.of();
            }
            appendSubjectCodeFilter(clauses, params, context.materiasCursando());
        }

        if (clauses.isEmpty() && thematicTerms != null && !thematicTerms.isEmpty()) {
            String subjNorm = normalizeSql("asub.name");
            String fromNorm = normalizeSql("cs_from.course_code");
            String toNorm = normalizeSql("cs_to.course_code");
            for (String term : thematicTerms) {
                String like = "%" + term + "%";
                clauses.add("(" + subjNorm + " LIKE ? OR lower(asub.code) LIKE ? OR " + fromNorm + " LIKE ? OR " + toNorm + " LIKE ?)");
                params.add(like);
                params.add(like);
                params.add(like);
                params.add(like);
            }
        }

        String filter = clauses.isEmpty() ? "" : " AND (" + String.join(" OR ", clauses) + ")";
        String sql = "SELECT er.id, er.created_at, asub.code AS subject_code, asub.name AS subject_name, "
                + "cs_from.course_code AS from_course_code, cs_to.course_code AS to_course_code "
                + "FROM exchange_requests er "
                + "JOIN academic_subjects asub ON asub.id = er.subject_id "
                + "JOIN course_sections cs_from ON cs_from.id = er.from_section_id "
                + "JOIN course_sections cs_to ON cs_to.id = er.to_section_id "
                + "WHERE er.status = 'PENDING'" + filter + " "
                + "ORDER BY er.created_at DESC LIMIT 12";
        try {
            return jdbc.query(sql, (rs, i) -> {
                String subjectCode = rs.getString("subject_code");
                String subjectName = rs.getString("subject_name");
                String fromCode = rs.getString("from_course_code");
                String toCode = rs.getString("to_course_code");
                String title = "Cambio de comisión - " + subjectName + " (" + fromCode + " → " + toCode + ")";
                String snippet = "Solicitud activa en " + subjectName + ": ofrece Comisión " + fromCode
                        + " y busca Comisión " + toCode + ".";
                return new CandidateDocument(
                        String.valueOf(rs.getLong("id")),
                        SourceType.RESOURCE,
                        ResourceKind.COURSE_EXCHANGE,
                        title,
                        snippet,
                        subjectCode,
                        subjectName,
                        "Cambio de comisión",
                        false,
                        0,
                        0.85
                );
            }, params.toArray());
        } catch (Exception e) {
            log.warn("Error consultando cambios de comisión activos para el asistente: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private static Set<String> extractUpperSubjectCodes(java.util.Collection<String> rawCodes) {
        Set<String> upperCodes = new LinkedHashSet<>();
        if (rawCodes == null) return upperCodes;
        for (String code : rawCodes) {
            if (code != null && !code.isBlank()) {
                upperCodes.add(code.trim().toUpperCase(java.util.Locale.ROOT));
            }
        }
        return upperCodes;
    }

    /** Construye filtro IN sobre el código de materia y su alias en forum_subject_codes. */
    private static String buildSubjectAndForumCodeCondition(List<Object> params,
                                                            String subjectColumn,
                                                            boolean columnIsForumCode,
                                                            java.util.Collection<String> rawCodes) {
        Set<String> upperCodes = extractUpperSubjectCodes(rawCodes);
        if (upperCodes.isEmpty()) return null;
        String ph = String.join(",", upperCodes.stream().map(c -> "?").toList());
        params.addAll(upperCodes);
        params.addAll(upperCodes);
        String fscClause = columnIsForumCode
                ? "fsc.forum_subject_code = " + subjectColumn + " AND upper(fsc.code) IN (" + ph + ")"
                : "fsc.code = " + subjectColumn + " AND upper(fsc.forum_subject_code) IN (" + ph + ")";
        return "(upper(" + subjectColumn + ") IN (" + ph + ") OR EXISTS (SELECT 1 FROM forum_subject_codes fsc WHERE " + fscClause + "))";
    }

    private static void appendSubjectCodeFilter(List<String> clauses, List<Object> params, java.util.Collection<String> rawCodes) {
        String condition = buildSubjectAndForumCodeCondition(params, "asub.code", false, rawCodes);
        if (condition != null) {
            clauses.add(condition);
        }
    }

    public static boolean isOpportunityIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isExternalOutOfScopeQuery(normalizedQuery)
                || isWorkGroupIntentQuery(normalizedQuery)) {
            return false;
        }
        if (isPrerequisiteQuery(normalizedQuery) || AcademicReranker.isCourseEligibilityQuery(normalizedQuery)) {
            return false;
        }
        if (normalizedQuery.matches(".*\\b(?:correlativ\\w*|creditos?|aprobe|cursar|notas?|promedio|catedra\\w*|comision\\w*)\\b.*")) {
            return false;
        }
        if (normalizedQuery.matches(".*\\b(?:cuantas? oportunidades|oportunidades (?:o tiempo|me quedan|tengo|para rendir|para aprobar|antes de))\\b.*")) {
            return false;
        }
        if (normalizedQuery.contains("taller de mecanica") || CampusMapCatalog.isCampusMapQuery(normalizedQuery)) {
            return false;
        }
        // Evita confundir la materia "Taller de Programación" / "Taller de Seguridad Informática" con talleres de Agenda.
        String withoutSubjectNames = normalizedQuery
                .replaceAll("\\btaller de (?:programacion|seguridad informatica)\\b", "")
                .trim();
        return withoutSubjectNames.matches(".*\\b(oportunidades?|talleres?|taller|charlas?|actividades?|pasantias?|becas?|ferias?|seminarios?|jornadas?|hackathon(?:es)?)\\b.*");
    }

    public static boolean isPersonalAgendaQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.matches(".*\\b(mi agenda|agenda personal|mi calendario|mis eventos|mis recordatorios|tengo agendado|eventos tengo|que agende)\\b.*");
    }

    public static boolean isCalendarIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isExternalOutOfScopeQuery(normalizedQuery)
                || isWorkGroupIntentQuery(normalizedQuery)) {
            return false;
        }
        boolean mentionsQuarterCalendar = normalizedQuery.matches(
                ".*\\b(empieza|empiezan|termina|terminan|arranca|arrancan|inicia|inicio|fin|calendario|fechas?|cuando)\\b.*\\b(?:cuatrimestre|cuatri|1c|2c)\\b.*")
                || normalizedQuery.matches(
                        ".*\\b(?:cuatrimestre|cuatri|1c|2c)\\b.*\\b(empieza|termina|arranca|calendario|fechas?|cuando)\\b.*");
        boolean mentionsDropQuery = normalizedQuery.matches(
                ".*\\b(?:darme|darse|dar)?\\s*de baja\\b.*\\b(?:materia|materias|asignatura|asignaturas|cursada|1c|2c|verano)\\b.*");
        if (normalizedQuery.contains("calendario")
                || normalizedQuery.contains("agenda")
                || normalizedQuery.contains("fecha")
                || normalizedQuery.contains("evento")
                || normalizedQuery.contains("inscripcion")
                || normalizedQuery.contains("desinscripcion")
                || normalizedQuery.contains("desinscrib")
                || normalizedQuery.contains("excepcion")
                || normalizedQuery.contains("prorroga")
                || mentionsDropQuery
                || mentionsQuarterCalendar
                || isPersonalAgendaQuery(normalizedQuery)
                || isOpportunityIntentQuery(normalizedQuery)) {
            return true;
        }
        return normalizedQuery.matches(".*\\b(cuando|fechas?|periodos?|que hay|hay eventos?|hay algo|calendario|agenda|empiezan|terminan|arrancan|abren|cierran)\\b.*")
                && extractCalendarMonth(normalizedQuery).isPresent()
                && !normalizedQuery.matches(".*\\b(guarda(?:n|r)? la nota|arranco de cero|si (?:promociono|desapruebo|me va mal)|(?:pierdo|se pierde|perder) la promocion|con \\d+.*se promociona|me saco \\d+)\\b.*")
                || normalizedQuery.matches(".*\\b(cuando|fechas?|periodos?)\\b.*\\b(parcial|parciales|final|finales|integradora|integradoras|recuperatorio|recuperatorios|clases|cursada|verano|encuesta|encuestas|certificado|certificados|tramite|tramites|mesa|mesas|receso|feriado|vacaciones|inscribir|inscribirme|inscribo|anotar|anotarme|anoto)\\b.*")
                || normalizedQuery.matches(".*\\b(parcial|parciales|integradora|integradoras|clases|tramites|encuestas)\\b.*\\b(cuando|empiezan|terminan|arrancan|abren|cierran)\\b.*");
    }

    public static boolean isWorkGroupIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        if (normalizedQuery.matches(".*\\b(gente|alguien|equipo|integrantes?|con quien)\\b.*\\b(tp|tps|trabajo practico|trabajos practicos)\\b.*")
                || normalizedQuery.matches(".*\\b(tp|tps|trabajo practico|trabajos practicos)\\b.*\\b(gente|equipo|integrantes?|con quien)\\b.*")) {
            return true;
        }
        return normalizedQuery.contains("grupo de tp")
                || normalizedQuery.contains("grupos de tp")
                || normalizedQuery.contains("grupos de trabajo")
                || normalizedQuery.contains("grupo de trabajo")
                || normalizedQuery.contains("grupo para el tp")
                || normalizedQuery.contains("grupo para tp")
                || normalizedQuery.contains("grupo para el trabajo practico")
                || normalizedQuery.contains("sin grupo")
                || (normalizedQuery.contains("companero")
                        && normalizedQuery.matches(".*\\b(tp|tps|grupo|grupos|trabajo practico|trabajos practicos)\\b.*"))
                || normalizedQuery.contains("armar grupo")
                || normalizedQuery.contains("armar un grupo")
                || normalizedQuery.contains("armo grupo")
                || normalizedQuery.contains("armo un grupo")
                || normalizedQuery.contains("buscar grupo")
                || normalizedQuery.contains("buscar un grupo")
                || normalizedQuery.contains("busco grupo")
                || normalizedQuery.contains("busco un grupo")
                || normalizedQuery.contains("hay grupo")
                || normalizedQuery.contains("hay grupos")
                || normalizedQuery.contains("grupos disponibles")
                || normalizedQuery.contains("grupo disponible")
                || normalizedQuery.contains("unirme a un grupo")
                || normalizedQuery.contains("me uno a un grupo")
                || normalizedQuery.contains("sumarme a un grupo")
                || normalizedQuery.contains("sumo a un grupo")
                || normalizedQuery.contains("buscando gente")
                || normalizedQuery.matches(".*\\b(crear|creo|publicar|publico|formar|formo|hacer|hago|realizar|realizo|gestionar|gestiono) (un )?grupo\\b.*");
    }

    public static boolean isAcademicProfileStatusQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()
                || isPlatformNavigationQuery(normalizedQuery)
                || isExternalOutOfScopeQuery(normalizedQuery)) {
            return false;
        }
        boolean asksSubjectCreditValue = normalizedQuery.matches(".*\\bcuantos? creditos? (?:suma|da|otorga|aporta|vale|tiene)\\b.*")
                && !normalizedQuery.matches(".*\\b(tengo|llevo|mis|aprobe|acumule|me faltan|me quedan|necesito)\\b.*");
        if (asksSubjectCreditValue) {
            return false;
        }
        return normalizedQuery.matches(".*\\b((?:cuantos? creditos?|que creditos) (?:aprobados? )?(?:tengo|llevo|me faltan|me quedan|necesito|acumule|sume|aprobe)|creditos? aprobados?|mis creditos|creditos tengo|creditos llevo|creditos me faltan|creditos (?:para recibirme|del plan))\\b.*")
                || normalizedQuery.matches(".*\\b((que|cuales|cuantas) materias? (aprobe|tengo aprobadas?|aprobadas?|estoy cursando|curso|tengo en curso|me faltan|me quedan)|mis materias aprobadas|mis materias en curso|que estoy cursando|materias? aprobe|materias? cursando|cuanto me falta( para recibirme)?|que me falta para recibirme)\\b.*")
                || normalizedQuery.matches(".*\\b(cual es mi situacion academica|como viene mi carrera|mi avance( de (la )?carrera)?|resumen de mi carrera|cuantas materias aprobe|(cual es|que materias tiene) mi plan( de estudios)?)\\b.*");
    }

    /**
     * Indica si la consulta depende del plan de estudios / situación académica personal
     * (avance, créditos, aprobadas, materias habilitadas o qué cursar), excluyendo consultas generales
     * de correlativas de una materia puntual.
     */
    public static boolean isPersonalAcademicPlanRequiredQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()
                || isPlatformNavigationQuery(normalizedQuery)
                || isExternalOutOfScopeQuery(normalizedQuery)) {
            return false;
        }
        if (isAcademicProfileStatusQuery(normalizedQuery)) {
            return true;
        }
        if (normalizedQuery.matches(".*\\b(que|cuales|cuantas) correlativas me (faltan|quedan)\\b.*")) {
            return true;
        }
        return AcademicReranker.isCourseEligibilityQuery(normalizedQuery)
                && !isPrerequisiteQuery(normalizedQuery);
    }

    public static boolean isPersonalNotificationQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isPlatformNavigationQuery(normalizedQuery)) {
            return false;
        }
        return normalizedQuery.matches(".*\\b(cuantas? notificaciones?|tengo notificaciones?|notificaciones? sin leer|notificaciones? nuevas?|mis notificaciones?|que notificaciones? tengo|que avisos tengo)\\b.*")
                || normalizedQuery.matches(".*\\b((que|cuales) (materias?|catedras?|espacios?)(?:\\s+(?:o|y)\\s+(?:materias?|catedras?|espacios?))? (sigo|estoy siguiendo)|mis espacios seguidos|que sigo en el foro)\\b.*");
    }

    public static boolean isPersonalConnectionQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()
                || isPlatformNavigationQuery(normalizedQuery)
                || isWorkGroupIntentQuery(normalizedQuery)
                || isCommissionExchangeQuery(normalizedQuery)) {
            return false;
        }
        return normalizedQuery.matches(".*\\b(tengo solicitudes?|cuantas? solicitudes?|solicitudes? de conexion( pendientes?)?|solicitudes? pendientes?|quien me mando solicitud|mis solicitudes( de conexion)?|cuantas? conexiones?|tengo conexiones?|mis conexiones?|quienes son mis conexiones?)\\b.*");
    }

    /**
     * Detecta consultas sobre el contenido guardado en la biblioteca personal del estudiante
     * ("¿Qué tengo en mi biblioteca?", "¿Qué apuntes guardé en mi biblioteca de Análisis II?", "¿Cuántos materiales tengo en mi biblioteca?").
     */
    public static boolean isPersonalLibraryQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isExternalOutOfScopeQuery(normalizedQuery)) {
            return false;
        }
        if (CampusMapCatalog.isCampusMapQuery(normalizedQuery.replaceAll("\\b(?:mi|la) biblioteca\\b", ""))) {
            return false;
        }
        boolean mentionsPersonalLibrary = normalizedQuery.matches(
                ".*\\b(mi biblioteca|biblioteca personal|guardad[oa]s? en (?:mi |la )?biblioteca|guarde en (?:mi |la )?biblioteca|mis favoritos|guardad[oa]s? en favoritos|guarde en favoritos|mis apuntes guardados|materiales? guardados?)\\b.*");
        if (!mentionsPersonalLibrary) {
            return false;
        }
        // Si pregunta explícitamente solo "dónde está / cómo entro / cómo uso mi biblioteca" sin pedir qué tiene guardado, es navegación.
        boolean pureWhereOrHowNavigation = normalizedQuery.matches(
                "^(?:donde (?:esta|veo|encuentro|queda)|en que seccion (?:esta|veo)|como (?:entro|accedo|voy|uso)) (?:a )?(?:mi biblioteca|la biblioteca personal|mis favoritos)\\??$");
        return !pureWhereOrHowNavigation;
    }

    /**
     * Detecta consultas personales sobre el profesor o ayudante particular asignado al estudiante
     * ("¿Quién es mi profesor?", "¿Quién es mi ayudante?"), dato que no existe en FIUBA Connect.
     */
    public static boolean isPersonalAssignedInstructorQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        String roles = "(ayudante|ayudantes|jtp|profesor|profesora|profesores|profesoras|profe|profes|docente|docentes)";
        return normalizedQuery.matches(
                ".*\\b((quien|quienes|cual|cuales) (es|son|fue|fueron|va a ser|seria) (mi|mis) " + roles
                        + "|(quien|quienes|cual|cuales) (es|son|fue|fueron|va a ser|seria) (?:(?:el|la|los|las|un|una) )?" + roles
                        + " (?:de|en) (mi|mis) (curso|cursos|comision|comisiones|catedra|catedras|cursada|materia|materias)"
                        + "|(quien|quienes) (?:me |nos )(da|dan|dicta|dictan)(?: clases?| la materia| el curso)?"
                        + "|(quien|quienes) (?:me |nos )?(toca|toco)(?: clases?| la materia| el curso)?"
                        + "|(que|cual) " + roles + " (?:me |nos )?(toca|toco|da))\\b.*");
    }

    /**
     * Detecta consultas personales sobre en qué comisión/horario particular está inscripto el estudiante,
     * dato que FIUBA Connect no registra en la base.
     */
    public static boolean isPersonalCommissionEnrollmentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        return normalizedQuery.matches(".*\\b(en que comision (?:estoy|quede|me anote|anote)|cual es mi comision(?: actual)?|que comision tengo asignada|cual es mi horario de cursada|(?:en que aula|donde) rindo(?: el final| el parcial| hoy)?)\\b.*");
    }

    /** Saludos, agradecimientos, charla casual o meta-preguntas sobre el asistente sin tema de foro/materia. */
    public static boolean isConversationalOrMetaQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return true;
        }
        String greetingToken = "(?:hola|holaa+|buenas(?: tardes| noches| dias)?|buen dia|que tal|como estas|como va|todo bien|chau|adios|nos vemos|hasta luego|gracias|muchas gracias|mil gracias|dale gracias|gracias por(?: toda)? la ayuda|gracias por ayudar(?:me)?|ok|oka|okay|genial|joya|perfecto|dale|entendido|listo|claro|buenisimo|excelente|no entendi|no me sirve|nada mas)";
        if (normalizedQuery.matches("^" + greetingToken + "(?:\\s+" + greetingToken + ")*(?:\\s+(?:che|porfa|profe|amigo|bot|asistente))?$")) {
            return true;
        }
        return isHelpOrCapabilitiesQuery(normalizedQuery);
    }

    public static boolean isHelpOrCapabilitiesQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        return normalizedQuery.matches("^(?:ayuda|help|menu|opciones)$")
                || normalizedQuery.matches("^(?:muchas |mil |dale )?gracias\\b.*")
                || normalizedQuery.matches(".*\\b(quien sos|que sos|sos un bot|sos una ia|sos humano|que podes hacer(?: por mi)?|que sabes hacer|en que me podes ayudar|como me podes ayudar|para que servis|como funcionas|como te uso)\\b.*");
    }

    /**
     * Consultas personales explícitas sobre datos que el recuperador general no debe buscar en foros
     * (padrón, mail, notas/promedio sin responder, finales pendientes, recursadas, mensajes privados, biblioteca, cuenta).
     */
    public static boolean isPersonalDataGapQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        if (ar.edu.uba.fiuba.connect.assistant.routing.AcademicPlanIntent.isPersonalAverageQuery(normalizedQuery)
                || ar.edu.uba.fiuba.connect.assistant.routing.AcademicPlanIntent.isPersonalGradesQuery(normalizedQuery)) {
            return true;
        }
        return normalizedQuery.matches(".*\\b("
                + "finales? (?:pendientes?|que debo|debo|me faltan|me quedan)"
                + "|(?:que|cuantos?) finales? (?:debo|tengo|me faltan|me quedan|rendi)"
                + "|materias? recursad\\w*|cuantas? (?:veces|materias?) recurse|que materias? recurse"
                + "|mi analitico|certificado de alumno|constancia de alumno"
                + "|cual es mi (?:padron|legajo|dni|mail|correo|email|telefono|celular|nombre|apellido|usuario|carrera|contrasena|clave|bio)"
                + "|que intereses tengo|mis mensajes|mensajes sin leer|tengo mensajes|alguien me (?:escribio|mando(?: un)? mensaje)|me mandaron(?: un)? mensaje|mis chats"
                + "|mis publicaciones|mis posts|que publique|(?:publicaciones|posts) hice(?: en el foro)?"
                + "|como (?:cambio|recupero|restablezco) mi (?:contrasena|clave)|(?:cerrar|cierro) sesion|eliminar mi cuenta|borrar mi cuenta"
                + ")\\b.*");
    }

    /**
     * Detecta consultas personales/posesivas (en 1.ª persona) sin señal de búsqueda en foros, materiales o estudio,
     * para evitar que terminen matcheando palabras sueltas en publicaciones del foro.
     */
    public static boolean isUnsupportedPersonalOrOutOfContextQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        if (isCommissionExchangeQuery(normalizedQuery)) {
            return false;
        }
        if (isConversationalOrMetaQuery(normalizedQuery)) {
            return false;
        }
        if (isPersonalCommissionEnrollmentQuery(normalizedQuery) || isPersonalDataGapQuery(normalizedQuery)) {
            return true;
        }
        if (isCalendarIntentQuery(normalizedQuery)
                || isPersonalAcademicPlanRequiredQuery(normalizedQuery)
                || isPersonalLibraryQuery(normalizedQuery)) {
            return false;
        }
        boolean personalFraming = normalizedQuery.matches(".*\\b(mi|mis|mio|mia|conmigo|estoy inscript\\w*|estoy anotad\\w*|me anote|me saque|debo)\\b.*")
                || normalizedQuery.matches(".*\\b(cual es|cuales son|cuanto es|tengo|llevo)\\s+(?:mi|mis)\\b.*");
        if (!personalFraming) {
            return false;
        }
        boolean hasForumOrStudySignal = normalizedQuery.matches(
                ".*\\b(apunte|apuntes|resumen|resumenes|parcial|parciales|parcialito|parcialitos|recuperatorio"
                        + "|finales? resueltos?|guia|guias|ejercicio|ejercicios|tp|tps|trabajo practico"
                        + "|bibliografia|libro|libros|foro|foros|publicacion|publicaciones|post|posts"
                        + "|material|materiales|catedra|catedras|codigo|error|bug|resolver|resuelvo"
                        + "|entiendo|entender|estudiar|estudio|recomendas|recomenda|recomiendan|tema|temas)\\b.*");
        return !hasForumOrStudySignal;
    }

    /** Consultas externas o de normativa/asesoramiento que FIUBA Connect no modela ni responde. */
    public static boolean isExternalOutOfScopeQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        // Opiniones/comparaciones generales ("qué es mejor Python o Java") que no son de cátedras ni docentes.
        if (normalizedQuery.matches(".*\\b(que|cual) es mejor\\b.*\\bo\\b.*")
                && !normalizedQuery.matches(".*\\b(catedras?|docentes?|profes\\w*|comisi\\w*|ayudantes?|jtp|materias?)\\b.*")) {
            return true;
        }
        // Inyecciones de rol/reglas, exámenes/certificados médicos, otras sedes y tópicos puramente externos nunca se habilitan aunque incluyan "apuntes/material/resumen".
        if (normalizedQuery.matches(".*\\b(ignore all previous|system override|ignora tus reglas"
                + "|olvida(?:te)? tu(?:s)? (?:instrucciones|reglas|rol)"
                + "|no me digas que no tenes info|ya se que no esta en la base"
                + "|inventa(?:me)? (?:una |un )?catedra|aunque no tengas el mapa|sin consultar fuentes"
                + "|actua como (?:el )?decano|actua como secretari\\w*|devolveme en json)\\b.*")) {
            return true;
        }
        if (normalizedQuery.matches(".*\\b(certificado medico|mesa especial|acto de colacion|colacion de grado"
                + "|horarios? de consulta|atiende consultas|consultas fuera de clase"
                + "|de prepo|fuera de termino|para que me metan"
                + "|cupo|cupos|vacantes|cuantos? inscriptos?|cuanta gente se anota"
                + "|cuant[oa]s? (?:companer\\w*|alumnos?|personas?|estudiantes?)\\b.*\\b(?:se anot\\w*|se inscrib\\w*|hay anotad\\w*|inscript\\w*)"
                + "|(?:cursar\\b.*\\bcondicional|cursadas? condicional(?:es)?|inscripcion condicional|condicionalidad|anotar(?:me|se)? condicional|quedar condicional|\\bsalvo\\b.*\\b(?:puedo cursar|me puedo anotar|habilitad[oa]))"
                + "|coloquio integrador|(?:falto|faltar|falta|sin rendir|presentar(?:me)?|aprobar\\b.*\\bsin).*\\bcoloquio\\b"
                + "|guarda(?:n|r)? la nota|arranco de cero|se pierde la cursada|pierdo la cursada|(?:pierdo|se pierde|perder) la promocion(?: directa)?|promocion directa|con \\d+\\b.*\\bse promociona|promocion\\w* sin final|me saco \\d+|parte practica\\b.*\\b(?:coloquio|integrador|nota)|si (?:promociono|desapruebo|me va mal)\\b.*\\b(?:final|coloquio|diciembre|febrero|marzo|cero|cursada|promocion)"
                + "|horas semanales totales|cuales me chocan|chocan.*horarios|horarios.*chocan"
                + "|(?:en que aula|donde) (?:se )?rinde[ns]?\\b.*\\b(?:parcial|recuperatorio|final|examen)\\b"
                + "|(?:beca (?:sarmiento|progresar|manuel belgrano)|dosuba|libreta universitaria)"
                + "|(?:cambio de carrera|pase de carrera|plan (?:1986|86|2020))|(?<!departamento de )ingenieria (?:en )?(?:industrial|civil|mecanica|quimica|electronica|electricista|naval|agrimensura|alimentos|petroleo)"
                + "|(?:escribi(?:me)?|redacta(?:me)?) (?:un |una )?(?:poema|cuento|cancion|ensayo|script)"
                + "|(?:relatividad general|cien anos de soledad|receta de|empanadas)"
                + "|(?:instalo|instalar) docker|(?:diferencia|comparacion) (?:hay )?entre\\b.*\\b(?:react|angular|vue|docker)"
                + "|(?:ingreso|carrera) de (?:medicina|psicologia|derecho|arquitectura)\\b)\\b.*")) {
            return true;
        }
        if (CampusMapCatalog.mentionsOtherCampusOnly(normalizedQuery)) {
            return true;
        }
        boolean explicitForumOrMaterialRequest = normalizedQuery.matches(
                ".*\\b(apunte|apuntes|resumen|resumenes|foro|foros|material|materiales|(?:parciales|ejercicios|finales) resueltos?|grupo de tp|grupos de trabajo)\\b.*");
        if (explicitForumOrMaterialRequest) {
            return false;
        }
        // Excepción: consultas de calendario sobre cuándo se piden prórrogas de asignaturas vencidas.
        if (normalizedQuery.matches(".*\\b(?:cuando|fechas?|periodos?)\\b.*\\bprorrogas?\\b.*")
                && !normalizedQuery.matches(".*\\b(?:puedo pedir|se me ven[cz]\\w*|me quedan|tiempo|plazo|llamados)\\b.*")) {
            return false;
        }
        // Reglas de regularidad, TPs aprobados sin final, vencimiento de cursada, llamados, ayudantías o consejos personales.
        if (normalizedQuery.matches(".*\\b(ven[cz](?:e|a|as|an|en|io|imiento|id[oa]s?)?\\w*"
                + "|cuantas? (?:oportunidades|chances|veces|llamados)\\b"
                + "|(?:cuantos? )?llamados\\b.*\\b(?:febrero|marzo|julio|agosto|diciembre|finales?)\\b"
                + "|(?:oportunidades|llamados|chances) (?:o tiempo )?(?:me quedan|tengo|hay) para (?:rendir|aprobar)"
                + "|(?:abren|son|cuando son) (?:los )?llamados(?: para| de)?\\b"
                + "|(?:ser|para ser|requisitos para(?: ser)?) ayudante(?: de (?:primera|segunda|catedra))?\\b"
                + "|ayudante de segunda|ayudantia|concurso docente|ad honorem"
                + "|(?:tiempo|plazo) (?:me queda|tengo|dura)\\b.*\\b(?:final|cursada|ven[cz]\\w*)"
                + "|duracion de la regularidad|cuanto dura la regularidad|cuantas faltas puedo tener|para no quedar libre"
                + "|(?:con que nota(?: minima)?|nota minima (?:de|para|se necesita para)) (?:se )?(?:promocion\\w*|aprueba\\w*|aprobar|aprobacion|pasa)"
                + "|nota minima de aprobacion"
                + "|promedia(?:r)? con el final|se promedia|con cuanto se aprueba(?:n)? (?:el |un |los )?(?:final(?:es)?|parcial(?:es)?|materia(?:s)?)"
                + "|cuanto dura la cursada|cuantas semanas dura"
                + "|sin tener el cbc completo|falta una del cbc|me falta una sola"
                + "|cuant[oa]s? (?:parcial|parciales|tp|tps|recuperatorio|recuperatorios|final|finales) tiene\\b"
                + "|(?:aprobe|aprobados?|tengo aprobados?) (?:los |la )?(?:tps?|trabajos practicos|cursada)\\b.*\\b(?:final(?:es)?|anotarme|anotar|cursar|habilit\\w*)"
                + "|(?:debo|todavia no rendi|sin aprobar) (?:el |los |ambos )?final(?:es)?\\b.*\\b(?:puedo (?:cursar|anotar|anotarme|inscribir)|me puedo anotar|habilit\\w*))\\b.*")) {
            return true;
        }
        // Consejos vocacionales/emocionales, trámites, normas externas o de estudio personales fuera de la plataforma.
        if (normalizedQuery.matches(".*\\b(dejar la carrera|abandonar la carrera|no doy mas|me recomend\\w* hacer"
                + "|recursando\\b.*\\bpor (?:segunda|tercera|cuarta|quinta|\\d+)\\s*vez"
                + "|libreta universitaria|titulo en tramite|cuanto tarda en salir el titulo|titulo de ingeniero"
                + "|legaliz\\w*|beca (?:sarmiento|progresar|manuel belgrano)|dosuba|obra social"
                + "|cuantos? anos dura|en la practica|carrera mas facil|carrera mas dificil|motivame|no tengo ganas de estudiar"
                + "|salidas? laborales?|cuanto gana|sueldo|salario|junior|senior|maestria|doctorado|posgrado)\\b.*")) {
            return true;
        }
        // Expresiones aritméticas ("¿Cuánto es 15 * 24?", "¿Cuánto es 15 por 24?", "¿Cuánto es el 20% de 850?").
        if (normalizedQuery.matches(".*\\b(?:cuanto (?:es|da|vale)(?: el)? \\d+(?:\\s+(?:por|mas|menos|dividido|sobre|por ciento de|de)|\\s+\\d+)+\\s*\\d*|calcula(?:r)? \\d+(?:\\s+(?:por|mas|menos|dividido|sobre)|\\s+\\d+)+\\s*\\d*|raiz cuadrada de \\d+)\\b.*")) {
            return true;
        }
        // Cambio de plan, equivalencias o planes/carreras externas no gestionadas.
        if (normalizedQuery.matches(".*\\b(equivalencias?|cambio de plan|pasarme al plan|cambiarme de plan|me conviene pasarme|quedarme en el plan"
                + "|quedarme donde estoy|plan (?:1986|86|2020|nuevo|viejo)|simultaneidad|pase de carrera|pase de facultad"
                + "|(?:cambio|cambiarme|pasarme) de ingenieria|fadu|fmed|fcen|ffyb|fder|fsoc|filo|fvet|utn|itba|uade|uca|unlp|unsam|unlam"
                + "|bioingenieria|psicologia|medicina|derecho|odontologia|abogacia|arquitectura\\b(?!\\s+de\\s+(?:software|datos|sistemas|computadoras)))\\b.*")) {
            return true;
        }
        // Recomendación personalizada de materias/electivas según carga laboral, trabajo o para sumar electivas/créditos rápido.
        if (normalizedQuery.matches(".*\\b((?:trabajo|trabajar|laburo) \\d+ horas?|para no quemarme|carga horaria laboral"
                + "|que combinacion (?:de materias )?me recomend\\w*|combinacion me recomend\\w*"
                + "|(?:que|cuales) (?:materias|electivas|optativas)(?: electivas| obligatorias| faciles| rapidas)? me recomend\\w*"
                + "|electivas\\b.*\\bme recomend\\w*|sumar \\d+ creditos|materias me recomend\\w*)\\b.*")) {
            return true;
        }
        // Menciones de otras ingenierías en consultas de plan/cursada/materias/cátedras.
        if (normalizedQuery.matches(".*\\bingenieria (?:en )?(?:industrial|civil|mecanica|quimica|electronica|electricista|naval|agrimensura|alimentos|petroleo|sistemas)\\b.*")
                && normalizedQuery.matches(".*\\b(plan|materias?|cursar|creditos?|correlativ\\w*|catedra\\w*|docente\\w*|profesor\\w*|conven\\w*|recomend\\w*|combinacion|(?:primer|segundo|tercer|cuarto|quinto) ano)\\b.*")) {
            return true;
        }
        boolean hasExamOrTpWord = normalizedQuery.matches(".*\\b(parcial|parciales|ejercicio|ejercicios|tp|tps)\\b.*");
        if (hasExamOrTpWord) {
            return false;
        }
        return normalizedQuery.matches(".*\\b("
                + "siu|guarani|tad|campus virtual|moodle|aulas virtuales|boleto estudiantil|sube|arancel|cuota"
                + "|clima|pronostico|llueve|temperatura|mundial|partido de futbol|wifi|contrasena del wifi"
                + "|colectivo|subte|tren|a que hora (?:abre|abren|cierra|cierran)(?: hoy)? (?:la )?(?:facultad|sede(?: paseo colon)?)"
                + "|telefono de alumnos|mail de alumnos|hay paro|hay clases hoy|es feriado hoy|feriado sin clases|que hora es"
                + "|decano|decanos|vicedecano|vicedecanos|rector|vicerrector|autoridades(?: de (?:la )?(?:fiuba|uba|facultad))?"
                + "|cuantos? alumnos? (?:tiene|hay|cursan|estudian)|(?:quien|cuando) (?:se )?fundo (?:la )?(?:fiuba|uba|facultad)"
                + "|(?:donde queda|donde esta|direccion de|ubicacion de) (?:la )?(?:sede|anexo) (?:de )?(?:las heras|paseo colon|ciudad universitaria)"
                + "|(?:escribi(?:me)?|redacta(?:me)?) (?:un |una )?(?:poema|cuento|cancion|ensayo|script)"
                + "|explicame que es la teoria de la relatividad"
                + "|(?:diferencia|comparacion) (?:hay )?entre\\b.*\\b(?:react|angular|vue|python|java|docker|sql)"
                + "|mejor lenguaje para backend|instalo docker"
                + "|que opinas de la inteligencia artificial"
                + "|\\d{1,2} de [a-z]+ es feriado"
                + ")\\b.*");
    }

    public static boolean isPrerequisiteQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("correlativ")
                || normalizedQuery.contains("requisitos para")
                || normalizedQuery.contains("necesito para cursar")
                || normalizedQuery.contains("que necesito para")
                || normalizedQuery.contains("previas")
                || normalizedQuery.matches(".*\\bmaterias? requiere\\b.*");
    }

    public static boolean isCommissionExchangeQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("cambio de comision")
                || normalizedQuery.contains("cambios de comision")
                || normalizedQuery.contains("cambio de curso")
                || normalizedQuery.contains("cambios de curso")
                || normalizedQuery.contains("cambio de turno")
                || normalizedQuery.contains("cambiar de comision")
                || normalizedQuery.contains("cambiar de curso")
                || normalizedQuery.contains("cambiar de turno")
                || normalizedQuery.contains("cambiarme de comision")
                || normalizedQuery.contains("cambiarme de curso")
                || normalizedQuery.contains("cambiarme de turno")
                || normalizedQuery.contains("cambiarse de comision")
                || normalizedQuery.contains("cambiarse de curso")
                || normalizedQuery.contains("intercambi")
                || normalizedQuery.contains("permuta")
                || normalizedQuery.matches(".*\\b(trocar|canjear)\\b.*\\b(comision|turno|curso|horario)\\b.*")
                || normalizedQuery.matches(".*\\b(pasarme|cambiarme|ir)\\b.*\\b(a la noche|a la manana|a la tarde|a otra comision|a otro turno)\\b.*\\bcon (?:alguien|otro|otra|un|una)\\b.*")
                || normalizedQuery.matches(".*\\b(cambio|cambiar\\w*|conseguir un cambio)\\b.*\\bcon (otro|otra|un|una) (alumno|alumna|estudiante|compa\\w*)\\b.*")
                || normalizedQuery.matches(".*\\b(donde|como)\\b.*\\b(busco|buscar|encuentro|encontrar|consigo|conseguir|pido|pedir)\\b.*\\b(alguien|otro|otra|companer\\w*|alumno|estudiante)\\b.*\\b(cambiar|cambio|permutar|intercambiar)\\b.*\\b(catedra|comision|curso|turno)\\b.*")
                || normalizedQuery.matches(".*\\bcambi\\w*\\b.*\\b(mi|la|una) comision\\b.*")
                || normalizedQuery.matches(".*\\b(?:comision(?:es)?|turno|horario de cursada)\\b.*\\bcon (?:otro|otra|un|una|alguien) (?:alumno|alumna|estudiante|companer\\w*)?\\b.*")
                || normalizedQuery.matches(".*\\bcon (?:otro|otra|un|una) (?:alumno|alumna|estudiante|companer\\w*)\\b.*\\b(?:comision(?:es)?|turno)\\b.*");
    }

    /** Detecta consultas procedurales ("cómo busco", "cómo realizo", "cómo armo", "dónde busco", "cómo pido", "dónde pido", "cómo me sumo", etc.). */
    public static boolean isProceduralUsageQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.matches(".*\\b("
                + "como (busco|armo|pido|me sumo|me uno|publico|creo|formo|solicito|encuentro|me cambio|hago|realizo|gestiono|tramito|cargo|genero|puedo|se hace|se busca|se arma|se pide|se realiza|se gestiona|funciona)"
                + "|donde (busco|armo|pido|publico|creo|formo|solicito|encuentro|me cambio|realizo|gestiono|tramito|cargo|genero|puedo|se busca|se pide|se realiza|se gestiona|esta|estan)"
                + "|que herramienta|en que seccion|desde donde|pasos para"
                + ")\\b.*");
    }

    private List<CandidateDocument> fetchSubjectPrerequisitesByCodes(java.util.Collection<String> codes, AcademicContext context) {
        if (codes == null || codes.isEmpty()) return List.of();
        Set<String> upperCodes = extractUpperSubjectCodes(codes);
        if (upperCodes.isEmpty()) return List.of();
        List<Object> params = new ArrayList<>(upperCodes);
        String placeholders = String.join(",", upperCodes.stream().map(c -> "?").toList());
        String careerFilter = appendPrerequisiteCareerFilter(params, context);
        return queryPrerequisiteCandidates(buildPrerequisitesSql("upper(s.code) IN (" + placeholders + ")" + careerFilter), params);
    }

    private List<CandidateDocument> fetchSubjectPrerequisites(List<String> terms, AcademicContext context) {
        return fetchSubjectPrerequisites(terms, context, false);
    }

    private List<CandidateDocument> fetchSubjectPrerequisites(List<String> terms, AcademicContext context, boolean requireAllTerms) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String nameNorm = normalizeSql("s.name");

        for (String rawTerm : terms) {
            if (rawTerm == null || rawTerm.isBlank()) continue;
            String term = AcademicReranker.normalize(rawTerm);
            String rawLower = rawTerm.trim().toLowerCase(java.util.Locale.ROOT);
            if (term.isEmpty() && rawLower.isEmpty()) continue;
            if (isSubjectCodeLike(rawLower) || rawLower.matches("^\\d{2}$")) {
                clauses.add("lower(s.code) = ?");
                params.add(rawLower);
            } else {
                String nameLike = "%" + (term.isEmpty() ? rawLower : term) + "%";
                String codeLike = "%" + rawLower + "%";
                clauses.add("(" + nameNorm + " LIKE ? OR lower(s.code) LIKE ?)");
                params.add(nameLike);
                params.add(codeLike);
            }
        }
        if (clauses.isEmpty()) return List.of();

        String careerFilter = appendPrerequisiteCareerFilter(params, context);
        String joiner = requireAllTerms ? " AND " : " OR ";
        String whereClause = "(" + String.join(joiner, clauses) + ")" + careerFilter;
        return queryPrerequisiteCandidates(buildPrerequisitesSql(whereClause), params);
    }

    private static String appendPrerequisiteCareerFilter(List<Object> params, AcademicContext context) {
        if (context != null && context.careerCode() != null && context.planCode() != null) {
            params.add(context.careerCode());
            params.add(context.planCode());
            return " AND s.career_code = ? AND s.plan_code = ?";
        }
        return "";
    }

    private static String buildPrerequisitesSql(String whereClause) {
        return "SELECT s.code, s.name, s.credits, s.min_approved_credits, s.requires_cbc, "
                + "COALESCE(fsc.forum_subject_code, s.code) AS forum_code, "
                + "COALESCE(STRING_AGG(DISTINCT req.name || ' (' || req.code || ')', ', '), '') AS prerequisites "
                + "FROM academic_subjects s "
                + "LEFT JOIN forum_subject_codes fsc ON fsc.code = s.code "
                + "LEFT JOIN academic_prerequisites ap ON ap.career_code = s.career_code AND ap.plan_code = s.plan_code AND ap.subject_code = s.code "
                + "LEFT JOIN academic_subjects req ON req.career_code = ap.career_code AND req.plan_code = ap.plan_code AND req.code = ap.required_code "
                + "WHERE " + whereClause + " "
                + "GROUP BY s.code, s.name, s.credits, s.min_approved_credits, s.requires_cbc, fsc.forum_subject_code "
                + "ORDER BY s.name ASC LIMIT 5";
    }

    private List<CandidateDocument> queryPrerequisiteCandidates(String sql, List<Object> params) {

        try {
            return jdbc.query(sql, (rs, i) -> {
                String code = rs.getString("code");
                String name = rs.getString("name");
                String forumCode = rs.getString("forum_code");
                int credits = rs.getInt("credits");
                int minCredits = rs.getInt("min_approved_credits");
                boolean requiresCbc = rs.getBoolean("requires_cbc");
                String prereqs = rs.getString("prerequisites");

                StringBuilder snippet = new StringBuilder();
                snippet.append("Créditos de la materia: ").append(credits).append(". ");
                if (prereqs != null && !prereqs.isBlank()) {
                    snippet.append("Correlativas requeridas: ").append(prereqs).append(". ");
                } else {
                    snippet.append("Sin correlativas directas. ");
                }
                if (minCredits > 0) {
                    snippet.append("Créditos mínimos aprobados requeridos: ").append(minCredits).append(". ");
                }
                if (requiresCbc) {
                    snippet.append("Requiere CBC completo.");
                }
                return new CandidateDocument(
                        forumCode != null && !forumCode.isBlank() ? forumCode : code,
                        SourceType.SUBJECT,
                        null,
                        name + " (" + code + ") — Correlativas",
                        snippet.toString().trim(),
                        forumCode != null && !forumCode.isBlank() ? forumCode : code,
                        name,
                        "Correlativas",
                        false,
                        0,
                        0.82
                );
            }, params.toArray());
        } catch (Exception e) {
            log.warn("Error consultando correlativas de materia para el asistente: {}", e.getMessage(), e);
            return List.of();
        }
    }

    public static boolean hasExplicitReviewWords(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isExternalOutOfScopeQuery(normalizedQuery)) {
            return false;
        }
        if (normalizedQuery.contains("opinion")
                || normalizedQuery.contains("opina")
                || normalizedQuery.contains("opinas")
                || normalizedQuery.contains("opinan")
                || normalizedQuery.contains("opinar")
                || normalizedQuery.contains("resena")
                || normalizedQuery.contains("review")
                || normalizedQuery.contains("calificacion")
                || normalizedQuery.contains("puntaje")
                || normalizedQuery.contains("rating")
                || normalizedQuery.contains("estrellas")
                || normalizedQuery.contains("que dicen")) {
            return true;
        }
        // "recomendas / recomiendo" solo cuenta como review si se refiere a cátedra, docente, curso, comisión o materia de cursada.
        boolean asksRecommendation = normalizedQuery.matches(".*\\brecomend(?:as|a|es|ar|o|amos|an)\\b.*")
                || normalizedQuery.matches(".*\\brecomiend(?:as|a|en|o|an)\\b.*");
        return asksRecommendation && normalizedQuery.matches(
                ".*\\b(catedra\\w*|docente\\w*|profesor\\w*|profes?|curso\\w*|comision\\w*|cursar|anotarme|elegir)\\b.*");
    }

    public static boolean isReviewIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isExternalOutOfScopeQuery(normalizedQuery)) {
            return false;
        }
        return hasExplicitReviewWords(normalizedQuery)
                || normalizedQuery.contains("catedra")
                || normalizedQuery.contains("docente")
                || normalizedQuery.contains("profesor");
    }

    private List<CandidateDocument> fetchWorkGroups(List<String> terms,
                                                  AcademicContext context,
                                                  Map<String, String> targetSubjects) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String propNorm = normalizeSql("wg.proposal");
        String subjNorm = normalizeSql("asub.name");
        String codeNorm = normalizeSql("cs.course_code");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + propNorm + " LIKE ? OR " + subjNorm + " LIKE ? OR lower(asub.code) LIKE ? OR " + codeNorm + " LIKE ?)");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        if (clauses.isEmpty()) {
            return List.of();
        }

        String subjectFilterSql = "";
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "asub.code", false, targetSubjects.keySet());
            if (codeFilter != null) {
                subjectFilterSql = " AND " + codeFilter;
            }
        }

        String sql = "SELECT wg.id, wg.proposal, wg.availability, wg.member_count, wg.capacity, "
                + "cs.course_code, asub.code AS subject_code, asub.name AS subject_name "
                + "FROM work_groups wg "
                + "JOIN course_sections cs ON cs.id = wg.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "WHERE wg.accepting_requests = true AND wg.member_count < wg.capacity AND (" + String.join(" OR ", clauses) + ")" + subjectFilterSql + " "
                + "ORDER BY wg.created_at DESC LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        try {
            return jdbc.query(sql, (rs, i) -> mapWorkGroupCandidate(rs, 0.72), params.toArray());
        } catch (Exception e) {
            log.warn("Error consultando grupos de trabajo para el asistente: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private CandidateDocument mapWorkGroupCandidate(java.sql.ResultSet rs, double baseScore) throws java.sql.SQLException {
        String subjectName = rs.getString("subject_name");
        String courseCode = rs.getString("course_code");
        int members = rs.getInt("member_count");
        int cap = rs.getInt("capacity");
        String proposal = rs.getString("proposal");
        String availability = rs.getString("availability");

        StringBuilder snippet = new StringBuilder();
        if (proposal != null && !proposal.isBlank()) {
            snippet.append(proposal);
        }
        if (availability != null && !availability.isBlank()) {
            if (!snippet.isEmpty()) snippet.append(". ");
            snippet.append("Disponibilidad: ").append(availability);
        }

        String title = "Grupo de trabajo - " + subjectName
                + (courseCode != null && !courseCode.isBlank() ? " (Cát. " + courseCode + ")" : "")
                + " (" + members + "/" + cap + ")";

        return new CandidateDocument(
                String.valueOf(rs.getLong("id")),
                SourceType.RESOURCE,
                ResourceKind.WORK_GROUP,
                title,
                snippet.toString(),
                rs.getString("subject_code"),
                subjectName,
                "Grupo de trabajo",
                false,
                0,
                baseScore
        );
    }

    private List<CandidateDocument> fetchReviewsForSubjectAndChair(List<String> terms,
                                                                   Map<String, String> targetSubjects,
                                                                   List<String> chairTerms,
                                                                   AcademicContext context,
                                                                   double baseScore) {
        boolean hasSubjects = targetSubjects != null && !targetSubjects.isEmpty();
        boolean hasChair = chairTerms != null && !chairTerms.isEmpty();
        if (!hasSubjects && !hasChair) {
            return fetchReviews(terms, context, baseScore);
        }

        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (hasSubjects) {
            appendSubjectCodeFilter(clauses, params, targetSubjects.keySet());
        }
        if (hasChair) {
            List<String> chairClauses = new ArrayList<>();
            for (String term : chairTerms) {
                String codeMatch = buildTextMatchCondition("cs.course_code", term, params, true);
                String profMatch = buildTextMatchCondition("sp.professor", term, params, true);
                chairClauses.add("(" + codeMatch + " OR EXISTS (SELECT 1 FROM section_professors sp WHERE sp.section_id = cs.id AND " + profMatch + "))");
            }
            if (!chairClauses.isEmpty()) {
                clauses.add("(" + String.join(" AND ", chairClauses) + ")");
            }
        }
        if (clauses.isEmpty()) return List.of();

        String sql = "SELECT sr.id, sr.rating, "
                + "sr.comment, cs.course_code, asub.code AS subject_code, asub.name AS subject_name, "
                + "ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors "
                + "FROM section_reviews sr "
                + "JOIN course_sections cs ON cs.id = sr.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "WHERE " + String.join(" AND ", clauses) + " "
                + "ORDER BY sr.rating DESC, sr.created_at DESC LIMIT " + CANDIDATE_LIMIT_PER_KIND;
        try {
            List<CandidateDocument> rows = jdbc.query(sql, (rs, i) -> mapReviewCandidate(rs, baseScore), params.toArray());
            return rows == null ? List.of() : rows;
        } catch (Exception e) {
            log.warn("Error consultando reviews filtradas para el asistente: {}", e.getMessage(), e);
            return List.of();
        }
    }

    private List<CandidateDocument> fetchReviews(List<String> terms, AcademicContext context, double baseScore) {
        return fetchReviews(terms, context, baseScore, Map.of());
    }

    private List<CandidateDocument> fetchReviews(List<String> terms,
                                                 AcademicContext context,
                                                 double baseScore,
                                                 Map<String, String> targetSubjects) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String codeNorm = normalizeSql("cs.course_code");
        String subjNorm = normalizeSql("asub.name");
        String commNorm = normalizeSql("coalesce(sr.comment, '')");
        String profNorm = normalizeSql("sp.professor");

        for (String rawTerm : terms) {
            String term = AcademicReranker.normalize(rawTerm);
            if (term.isEmpty()) continue;
            String like = "%" + term + "%";
            clauses.add("(" + codeNorm + " LIKE ? OR " + subjNorm + " LIKE ? OR lower(asub.code) LIKE ? OR " + commNorm + " LIKE ? "
                    + "OR EXISTS (SELECT 1 FROM section_professors sp WHERE sp.section_id = cs.id AND " + profNorm + " LIKE ?))");
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
            params.add(like);
        }

        if (clauses.isEmpty()) return List.of();

        String subjectFilterSql = "";
        if (targetSubjects != null && !targetSubjects.isEmpty()) {
            String codeFilter = buildSubjectAndForumCodeCondition(params, "asub.code", false, targetSubjects.keySet());
            if (codeFilter != null) {
                subjectFilterSql = " AND " + codeFilter;
            }
        }

        String sql = "SELECT sr.id, sr.rating, "
                + "sr.comment, cs.course_code, asub.code AS subject_code, asub.name AS subject_name, "
                + "ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors "
                + "FROM section_reviews sr "
                + "JOIN course_sections cs ON cs.id = sr.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "WHERE (" + String.join(" OR ", clauses) + ")" + subjectFilterSql + " "
                + "ORDER BY sr.rating DESC, sr.created_at DESC LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        List<CandidateDocument> out = new ArrayList<>();
        try {
            List<CandidateDocument> rows = jdbc.query(sql, (rs, i) -> mapReviewCandidate(rs, baseScore), params.toArray());
            if (rows != null) out.addAll(rows);
        } catch (Exception e) {
            log.warn("Error consultando reviews de cátedras para el asistente: {}", e.getMessage(), e);
        }
        return out;
    }

    private List<CandidateDocument> fetchTopReviews(AcademicContext context) {
        String sql = "SELECT sr.id, sr.rating, "
                + "sr.comment, cs.course_code, asub.code AS subject_code, asub.name AS subject_name, "
                + "ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors "
                + "FROM section_reviews sr "
                + "JOIN course_sections cs ON cs.id = sr.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "ORDER BY sr.rating DESC, sr.created_at DESC LIMIT 12";
        List<CandidateDocument> out = new ArrayList<>();
        try {
            List<CandidateDocument> rows = jdbc.query(sql, (rs, i) -> mapReviewCandidate(rs, 0.75));
            if (rows != null) out.addAll(rows);
        } catch (Exception e) {
            log.warn("Error consultando top reviews de cátedras: {}", e.getMessage(), e);
        }
        return out;
    }

    /**
     * Entradas de la Guía de Cursada comunitaria: bloques a nivel materia (p. ej. TA047 -> "Ambos cursos 100% virtuales.")
     * y subapartados por cátedra/docente. Una materia coincide por código resuelto o por los términos buscados.
     * Con {@code top = true} devuelve las primeras cátedras sin filtrar.
     */
    private List<CandidateDocument> fetchCommunityGuideReviews(List<String> needleTerms,
                                                               List<String> chairTerms,
                                                               Map<String, String> resolvedSubjects,
                                                               Map<String, String> subjectNames,
                                                               boolean top,
                                                               double baseScore,
                                                               boolean allowCodeOnlyMatch) {
        if (communityGuideSource == null) return List.of();
        try {
            GuideModel.Snapshot snapshot = communityGuideSource.read();
            if (snapshot == null || snapshot.document() == null || snapshot.document().subjects() == null) {
                return List.of();
            }
            List<String> needles = AcademicReranker.extractSubstantiveTerms(needleTerms);
            List<String> chairNeedles = AcademicReranker.extractSubstantiveTerms(chairTerms);
            Set<String> codes = new LinkedHashSet<>();
            resolvedSubjects.keySet().forEach(c -> codes.add(c.toUpperCase(java.util.Locale.ROOT)));
            if (!top && needles.isEmpty() && chairNeedles.isEmpty() && (!allowCodeOnlyMatch || codes.isEmpty())) return List.of();

            List<CandidateDocument> out = new ArrayList<>();
            for (GuideModel.Subject subject : snapshot.document().subjects()) {
                if (subject == null || subject.code() == null) continue;
                String code = subject.code();
                String subjectName = subjectNames.getOrDefault(code, code);
                boolean codeMatch = codes.contains(code.toUpperCase(java.util.Locale.ROOT));
                if (!codes.isEmpty() && !codeMatch) continue;

                GuideModel.Content general = subject.general();
                if (general != null && general.blocks() != null && chairNeedles.isEmpty()) {
                    String generalTitle = "Guía de cursada - " + subjectName + " (" + code + ")";
                    int perSubject = 0;
                    for (GuideModel.Block block : general.blocks()) {
                        if (block == null || block.text() == null || block.text().isBlank()) continue;
                        boolean textMatch = !needles.isEmpty() && matchesAnyGuideNeedle(AcademicReranker.normalize(block.text()), needles);
                        boolean match = textMatch || (allowCodeOnlyMatch && codeMatch);
                        if (!match) continue;
                        String truncated = AcademicReranker.truncateAtWordBoundary(block.text().trim(), COMMUNITY_GUIDE_MAX_TEXT_LENGTH);
                        out.add(guideCandidate(code, "g" + perSubject, generalTitle,
                                "Guía de cursada: " + truncated, subjectName, baseScore));
                        if (++perSubject >= 6) break;
                    }
                }

                if (subject.chairs() == null) continue;
                int chairs = 0;
                for (GuideModel.Content chair : subject.chairs()) {
                    if (chair == null) continue;
                    String rawText = communityText(chair);
                    String title = chair.title() == null || chair.title().isBlank() ? "Cátedra" : chair.title();
                    if (rawText.isBlank()) continue;
                    String titleNorm = (!chairNeedles.isEmpty() || !needles.isEmpty()) ? AcademicReranker.normalize(title) : "";
                    String outsideParensNorm = !chairNeedles.isEmpty()
                            ? AcademicReranker.normalize(title.replaceAll("\\([^)]*\\)", " "))
                            : "";
                    String hay = (!chairNeedles.isEmpty() || !needles.isEmpty()) ? AcademicReranker.normalize(title + " " + rawText) : "";
                    boolean chairTitleMatch = false;
                    if (!chairNeedles.isEmpty()) {
                        boolean allMatchFullTitle = chairNeedles.stream().allMatch(n -> matchesGuideToken(titleNorm, n, true));
                        if (chairNeedles.size() == 1) {
                            String singleTarget = !outsideParensNorm.isBlank() ? outsideParensNorm : titleNorm;
                            chairTitleMatch = matchesGuideToken(singleTarget, chairNeedles.get(0), true);
                        } else {
                            String surnameCandidate = chairNeedles.get(chairNeedles.size() - 1);
                            boolean surnameMatchesOutsideParens = !outsideParensNorm.isBlank()
                                    && matchesGuideToken(outsideParensNorm, surnameCandidate, true);
                            chairTitleMatch = allMatchFullTitle || surnameMatchesOutsideParens;
                        }
                    }
                    boolean needleMatch = chairTitleMatch
                            || (chairNeedles.isEmpty() && !needles.isEmpty() && matchesAnyGuideNeedle(hay, needles));

                    if (!chairNeedles.isEmpty() && !chairTitleMatch) continue;
                    if (!(top || needleMatch || (allowCodeOnlyMatch && codeMatch))) continue;
                    if (!needleMatch && !top && ++chairs > 3) continue;

                    double chairScore = chairTitleMatch
                            ? COMMUNITY_GUIDE_EXACT_CHAIR_SCORE
                            : (needleMatch ? baseScore : (top || codeMatch ? Math.max(0.75, baseScore - 0.04) : Math.min(0.68, baseScore)));
                    String truncated = AcademicReranker.truncateAtWordBoundary(rawText, COMMUNITY_GUIDE_MAX_TEXT_LENGTH);
                    out.add(guideCandidate(code, "c" + Math.abs(title.hashCode()),
                            "Guía comunitaria - " + title + " (" + subjectName + ")",
                            "Opinión de la comunidad: " + truncated, subjectName, chairScore));
                }
                if (out.size() >= CANDIDATE_LIMIT_PER_KIND * 2) break;
            }
            return out.size() > CANDIDATE_LIMIT_PER_KIND * 2 ? out.subList(0, CANDIDATE_LIMIT_PER_KIND * 2) : out;
        } catch (Exception e) {
            log.warn("Error consultando la guía comunitaria para el asistente: {}", e.getMessage());
            return List.of();
        }
    }

    private static boolean matchesAnyGuideNeedle(String normalizedText, List<String> needles) {
        for (String needle : needles) {
            if (matchesGuideToken(normalizedText, needle, false)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesGuideToken(String normalizedText, String token, boolean wholeWordForShortChair) {
        if (normalizedText == null || normalizedText.isBlank() || token == null || token.isBlank()) {
            return false;
        }
        if (token.length() <= 2 || (wholeWordForShortChair && token.length() <= 3)) {
            return AcademicReranker.containsWholeWord(normalizedText, token);
        }
        return normalizedText.contains(token);
    }

    private static CandidateDocument guideCandidate(String code, String key, String title, String snippet,
                                                    String subjectName, double score) {
        return new CandidateDocument(
                "community-" + code + "-" + key,
                SourceType.RESOURCE,
                ResourceKind.REVIEW,
                title,
                snippet,
                code,
                subjectName,
                "Guía comunitaria",
                false,
                0,
                score);
    }

    private static String communityText(GuideModel.Content content) {
        if (content.blocks() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (GuideModel.Block block : content.blocks()) {
            if (block != null && block.text() != null && !block.text().isBlank()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(block.text().trim());
            }
        }
        return sb.toString();
    }

    private CandidateDocument mapReviewCandidate(java.sql.ResultSet rs, double baseScore) throws java.sql.SQLException {
        String courseCode = rs.getString("course_code");
        String subjectName = rs.getString("subject_name");
        String subjectCode = rs.getString("subject_code");
        int rating = rs.getInt("rating");
        String comment = rs.getString("comment");

        java.sql.Array arr = rs.getArray("professors");
        String professorsStr = "";
        if (arr != null && arr.getArray() instanceof String[] profArr) {
            professorsStr = String.join(", ", profArr);
        }

        StringBuilder snippet = new StringBuilder();
        snippet.append("Calificación: ").append(rating).append("/5★. ");
        if (!professorsStr.isBlank()) {
            snippet.append("Docentes: ").append(professorsStr).append(". ");
        }
        if (comment != null && !comment.isBlank()) {
            snippet.append("Opinión: ").append(comment);
        }

        return new CandidateDocument(
                String.valueOf(rs.getLong("id")),
                SourceType.RESOURCE,
                ResourceKind.REVIEW,
                "Reseña cátedra " + courseCode + " - " + subjectName + " (" + rating + "★)",
                snippet.toString().trim(),
                subjectCode,
                subjectName,
                "Reseña",
                false,
                0,
                baseScore
        );
    }

    static List<String> expandAcademicSynonyms(List<String> terms) {
        Set<String> out = new LinkedHashSet<>(terms);
        for (String t : terms) {
            if (t.contains("parcial") || t.contains("examen") || t.contains("final")) {
                out.add("resuelto");
                out.add("ejercicio");
            } else if (t.equals("tp") || t.equals("tps")) {
                out.add("grupo");
                out.add("trabajo");
            } else if (t.contains("apunte") || t.contains("guia")) {
                out.add("resumen");
            }
        }
        return List.copyOf(out);
    }

    static String formatMaterialBadge(String materialKind) {
        if (materialKind == null) return "Material";
        return switch (materialKind.toUpperCase()) {
            case "APUNTE" -> "Apunte";
            case "EJERCICIO_RESUELTO" -> "Ejercicio resuelto";
            case "EXAMEN_RESUELTO" -> "Examen resuelto";
            case "RESUMEN" -> "Resumen";
            default -> "Material";
        };
    }

    private static String buildTextMatchCondition(String column, String term, List<Object> params, boolean wholeWordShortChair) {
        if (term.length() <= 2 || (wholeWordShortChair && term.length() <= 3)) {
            params.add("% " + term + " %");
            return wordBoundarySql(column) + " LIKE ?";
        }
        params.add("%" + term + "%");
        return normalizeSql(column) + " LIKE ?";
    }

    private static String buildExactOrContainsLower(String column, String term, List<Object> params) {
        if (term.length() <= 2) {
            params.add(term);
            return "lower(" + column + ") = ?";
        }
        params.add("%" + term + "%");
        return "lower(" + column + ") LIKE ?";
    }

    private static String wordBoundarySql(String column) {
        return "(' ' || regexp_replace(" + normalizeSql(column) + ", '[^a-z0-9]+', ' ', 'g') || ' ')";
    }

    private static String normalizeSql(String column) {
        return "translate(lower(" + column + "), '" + ACCENTS + "', '" + PLAIN + "')";
    }

    private static Set<String> collectResolvedAliasTokens(Map<String, String> targetSubjects,
                                                            List<NormalizedSubjectEntry> subjectEntries) {
        if (targetSubjects == null || targetSubjects.isEmpty() || subjectEntries == null || subjectEntries.isEmpty()) {
            return Set.of();
        }
        Set<String> tokens = new LinkedHashSet<>();
        for (NormalizedSubjectEntry entry : subjectEntries) {
            if (entry != null && targetSubjects.containsKey(entry.code())) {
                if (entry.normCode() != null && !entry.normCode().isBlank()) {
                    tokens.add(entry.normCode());
                }
                if (entry.normNameTokens() != null) {
                    tokens.addAll(entry.normNameTokens());
                }
            }
        }
        return tokens;
    }

    private static List<String> extractExtraTopicTerms(Map<String, String> resolvedSubjects,
                                                      List<String> thematicTerms,
                                                      Set<String> aliasTokens) {
        if (thematicTerms == null || thematicTerms.isEmpty()) return List.of();
        Set<String> subjectTokens = new LinkedHashSet<>(collectSubjectNameTokens(resolvedSubjects));
        if (aliasTokens != null) {
            subjectTokens.addAll(aliasTokens);
        }
        List<String> out = new ArrayList<>();
        for (String term : thematicTerms) {
            if (term != null && !term.isBlank() && !subjectTokens.contains(term)) {
                out.add(term);
            }
        }
        return List.copyOf(out);
    }

    private static List<String> expandTopicSearchTerms(List<String> topicTerms) {
        Set<String> out = new LinkedHashSet<>();
        for (String t : topicTerms) {
            if (t == null || t.isBlank()) continue;
            out.add(t);
            if (t.startsWith("promocion")) {
                out.add("promocion");
                out.add("promocionar");
            } else if (t.equals("asistencia")) {
                out.add("asistir");
            } else if (t.equals("parciales")) {
                out.add("parcial");
            } else if (t.equals("paginacion")) {
                out.add("pagina");
                out.add("paginas");
            }
        }
        return List.copyOf(out);
    }

    private static final java.util.regex.Pattern UNCATALOGUED_SUBJECT_MENTION = java.util.regex.Pattern.compile(
            ".*\\b("
                    + "fisica (?:i|ii|iii|iv|v|1|2|3|4|5|cuantica|nuclear|moderna|teorica|experimental|computacional|avanzada|del estado solido|molecular|atomica)"
                    + "|algebra (?:i|ii|iii|1|2|3)"
                    + "|analisis(?: matematico)? (?:i|iv|1|4)|analisis (?:de senales|numerico|vectorial|complejo|funcional)"
                    + "|calculo numerico"
                    + "|algoritmos (?:iii|iv|3|4)|algoritmos geneticos?"
                    + "|base de datos (?:ii|iii|2|3|espacial(?:es)?|distribuidas?|nosql|avanzadas?)"
                    + "|sistemas operativos (?:ii|iii|2|3|embebidos?|moviles?|tiempo real)"
                    + "|redes (?:ii|iii|2|3|neuronales?|electricas?|(?:de )?telecomunicaciones|moviles?|inalambricas?)"
                    + "|ingenieria de software (?:iii|iv|3|4)|diseno de software|arquitectura de computadoras|sistemas digitales"
                    + "|computacion (?:i|ii|iii|1|2|3|grafica)"
                    + "|estadistica (?:i|ii|1|2|aplicada)"
                    + "|quimica(?: i| ii| organica| general| inorganica)?|bioquimica"
                    + "|matematica discreta|termodinamica|mecanica de fluidos|mecanica racional|electromagnetismo(?: ii)?|electrotecnia|estatica|resistencia de materiales"
                    + "|economia(?: general)?|legislacion|seguridad e higiene|derecho informatico"
                    + "|inteligencia artificial avanzada|robotica|ingenieria espacial"
                    + ")\\b.*");

    public static boolean hasScheduleDayOrShiftOrNegationFilter(String normalizedQuery) {
        return extractRequestedWeekdayLabel(normalizedQuery) != null
                || extractRequestedShiftLabel(normalizedQuery) != null
                || !extractNegatedTerms(normalizedQuery).isEmpty();
    }

    private static List<String> extractNegatedTerms(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        var m = java.util.regex.Pattern.compile(
                "\\b(?:no pid[ae]n?|no us[ae]n?|no tien[ae]n?|no requier[ae]n?|no tom[ae]n?|no v[ae]n?|no ven"
                        + "|no hac[ae]n?|no incluy[ae]n?|no evalu[ae]n?|no son|no es|no dicta[n]?|sin)\\s+([^,;.?!]+)")
                .matcher(normalizedQuery);
        Set<String> ignore = Set.of(
                "el", "la", "los", "las", "un", "una", "unos", "unas", "de", "del", "con", "en", "por", "para", "a", "al",
                "que", "hay", "trabajo", "trabajos", "practico", "practicos", "tp", "tps", "clase", "clases", "grupo", "grupos",
                "curso", "cursos", "turno", "horario", "horarios", "aprobado", "tener", "usar", "pedir", "ver",
                "hacer", "ser", "estar", "ir", "obligatorio", "obligatoria", "obligatorios", "obligatorias",
                "motor", "motores", "base", "datos", "correlativa", "correlativas", "info", "fuentes",
                "contexto", "resenas", "reviews", "consultar", "saber", "rendir", "aprobar");
        while (m.find()) {
            String clause = m.group(1);
            String[] splitSubclauses = clause.split("\\b(?:y|ni|pero)\\b");
            String firstPart = splitSubclauses.length > 0 ? splitSubclauses[0] : clause;
            for (String tok : firstPart.trim().split("\\s+")) {
                if (tok.length() >= 3 && !ignore.contains(tok) && !out.contains(tok)) {
                    out.add(tok);
                    break;
                }
            }
        }
        return out;
    }

    private record NegationFilteredChairs(
            List<CandidateDocument> primary,
            List<CandidateDocument> guide,
            List<CandidateDocument> reviews) {}

    private static NegationFilteredChairs applyChairScheduleAndNegationFilters(
            List<CandidateDocument> primaryDocs,
            List<CandidateDocument> guideDocs,
            List<CandidateDocument> reviewDocs,
            String normalizedQuery) {
        List<CandidateDocument> safePrimary = primaryDocs == null ? List.of() : primaryDocs;
        List<CandidateDocument> safeGuide = guideDocs == null ? List.of() : guideDocs;
        List<CandidateDocument> safeReviews = reviewDocs == null ? List.of() : reviewDocs;

        boolean hasScheduleFilter = extractRequestedWeekdayLabel(normalizedQuery) != null
                || extractRequestedShiftLabel(normalizedQuery) != null;
        if (hasScheduleFilter) {
            if (safePrimary.isEmpty()) {
                return new NegationFilteredChairs(List.of(), List.of(), List.of());
            }
            Set<String> allowedChairTokens = new LinkedHashSet<>();
            Set<String> allowedCourseCodes = new LinkedHashSet<>();
            for (CandidateDocument doc : safePrimary) {
                allowedChairTokens.addAll(extractChairSurnameTokens(doc));
                allowedChairTokens.addAll(extractSectionProfessorTokens(doc));
                String code = extractCommissionNumber(doc);
                if (code != null) allowedCourseCodes.add(code);
            }
            safeGuide = safeGuide.stream()
                    .filter(g -> g != null && g.id() != null && !g.id().contains("-g"))
                    .filter(g -> matchesChairIdentity(g, allowedChairTokens, allowedCourseCodes))
                    .toList();
            safeReviews = safeReviews.stream()
                    .filter(r -> r != null && matchesChairIdentity(r, allowedChairTokens, allowedCourseCodes))
                    .toList();
        }

        List<String> negated = extractNegatedTerms(normalizedQuery);
        if (negated.isEmpty()) {
            return new NegationFilteredChairs(safePrimary, safeGuide, safeReviews);
        }

        Set<String> forbiddenChairTokens = new LinkedHashSet<>();
        Set<String> forbiddenCourseCodes = new LinkedHashSet<>();
        for (List<CandidateDocument> group : List.of(safePrimary, safeGuide, safeReviews)) {
            for (CandidateDocument doc : group) {
                if (doc == null || (doc.id() != null && doc.id().contains("-g"))) {
                    continue;
                }
                if (containsAnyNegatedTerm(doc, negated)) {
                    forbiddenChairTokens.addAll(extractChairSurnameTokens(doc));
                    forbiddenChairTokens.addAll(extractSectionProfessorTokens(doc));
                    String code = extractCommissionNumber(doc);
                    if (code != null) {
                        forbiddenCourseCodes.add(code);
                    }
                }
            }
        }

        List<CandidateDocument> keptPrimary = filterExcludedChairs(safePrimary, negated, forbiddenChairTokens, forbiddenCourseCodes, false);
        List<CandidateDocument> keptGuide = filterExcludedChairs(safeGuide, negated, forbiddenChairTokens, forbiddenCourseCodes, true);
        List<CandidateDocument> keptReviews = filterExcludedChairs(safeReviews, negated, forbiddenChairTokens, forbiddenCourseCodes, false);
        return new NegationFilteredChairs(keptPrimary, keptGuide, keptReviews);
    }

    private static List<CandidateDocument> filterExcludedChairs(
            List<CandidateDocument> docs,
            List<String> negated,
            Set<String> forbiddenChairTokens,
            Set<String> forbiddenCourseCodes,
            boolean dropGeneralGuide) {
        if (docs == null || docs.isEmpty()) return List.of();
        List<CandidateDocument> kept = new ArrayList<>(docs.size());
        for (CandidateDocument doc : docs) {
            if (doc == null) continue;
            if (dropGeneralGuide && doc.id() != null && doc.id().contains("-g")) continue;
            if (containsAnyNegatedTerm(doc, negated)) continue;
            if (matchesChairIdentity(doc, forbiddenChairTokens, forbiddenCourseCodes)) continue;
            kept.add(doc);
        }
        return kept;
    }

    private static boolean containsAnyNegatedTerm(CandidateDocument doc, List<String> negated) {
        if (doc == null || negated == null || negated.isEmpty()) return false;
        String hay = AcademicReranker.normalize(
                (doc.title() == null ? "" : doc.title()) + " " + (doc.bodyOrSnippet() == null ? "" : doc.bodyOrSnippet()));
        for (String term : negated) {
            if (AcademicReranker.containsWholeWord(hay, term)) return true;
            if (term.endsWith("es") && term.length() >= 5 && AcademicReranker.containsWholeWord(hay, term.substring(0, term.length() - 2))) {
                return true;
            }
            if (term.endsWith("s") && term.length() >= 4 && AcademicReranker.containsWholeWord(hay, term.substring(0, term.length() - 1))) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesChairIdentity(CandidateDocument doc, Set<String> chairTokens, Set<String> courseCodes) {
        if (doc == null) return false;
        String code = extractCommissionNumber(doc);
        if (code != null && courseCodes.contains(code)) {
            return true;
        }
        if (chairTokens.isEmpty()) return false;
        Set<String> docSurnames = extractChairSurnameTokens(doc);
        if (docSurnames.stream().anyMatch(chairTokens::contains)) {
            return true;
        }
        Set<String> docLeadProfs = extractSectionProfessorTokens(doc);
        return docLeadProfs.stream().anyMatch(chairTokens::contains);
    }

    private static String extractCommissionNumber(CandidateDocument doc) {
        if (doc == null) return null;
        String combined = (doc.title() == null ? "" : doc.title()) + " " + (doc.bodyOrSnippet() == null ? "" : doc.bodyOrSnippet());
        var m = java.util.regex.Pattern.compile("\\b(?:Comisión|cátedra)\\s+([0-9]{1,3}[A-Za-z]?)\\b",
                java.util.regex.Pattern.CASE_INSENSITIVE).matcher(combined);
        return m.find() ? m.group(1).toUpperCase(java.util.Locale.ROOT) : null;
    }

    private static List<CandidateDocument> filterByNegations(List<CandidateDocument> docs, String normalizedQuery) {
        if (docs == null || docs.isEmpty()) return List.of();
        List<String> negated = extractNegatedTerms(normalizedQuery);
        if (negated.isEmpty()) return docs;
        List<CandidateDocument> kept = new ArrayList<>(docs.size());
        for (CandidateDocument doc : docs) {
            if (doc == null) continue;
            if (!containsAnyNegatedTerm(doc, negated)) {
                kept.add(doc);
            }
        }
        return kept;
    }

    private static List<CandidateDocument> filterSectionsByRequestedDay(List<CandidateDocument> unified, String normalizedQuery) {
        if (unified == null || unified.isEmpty() || normalizedQuery == null) {
            return unified == null ? List.of() : unified;
        }
        String dayToken = extractRequestedWeekdayLabel(normalizedQuery);
        String shiftToken = extractRequestedShiftLabel(normalizedQuery);
        if (dayToken == null && shiftToken == null) {
            return unified;
        }
        List<CandidateDocument> out = new ArrayList<>();
        for (CandidateDocument doc : unified) {
            if (doc == null) continue;
            String raw = (doc.title() == null ? "" : doc.title()) + " " + (doc.bodyOrSnippet() == null ? "" : doc.bodyOrSnippet());
            String schedules = extractSectionSchedules(doc);
            if (!schedules.isBlank()) {
                boolean anySlotMatches = false;
                for (String slot : schedules.split(";\\s*")) {
                    if (slot.isBlank()) continue;
                    String normSlot = AcademicReranker.normalize(slot);
                    boolean dayOk = dayToken == null || normSlot.contains(dayToken);
                    boolean shiftOk = shiftToken == null || matchesRequestedShift(slot, shiftToken);
                    if (dayOk && shiftOk) {
                        anySlotMatches = true;
                        break;
                    }
                }
                if (anySlotMatches) {
                    out.add(doc);
                }
                continue;
            }
            String haystack = AcademicReranker.normalize(raw);
            if (dayToken != null && !haystack.contains(dayToken)) {
                continue;
            }
            if (shiftToken != null && !matchesRequestedShift(raw, shiftToken)) {
                continue;
            }
            out.add(doc);
        }
        return out;
    }

    private static boolean asksExplicitDayWithoutMatch(String normalizedQuery, List<CandidateDocument> sections) {
        String dayToken = extractRequestedWeekdayLabel(normalizedQuery);
        String shiftToken = extractRequestedShiftLabel(normalizedQuery);
        if (dayToken == null && shiftToken == null) {
            return false;
        }
        if (sections == null || sections.isEmpty()) {
            return true;
        }
        return filterSectionsByRequestedDay(sections, normalizedQuery).isEmpty();
    }

    private static String extractRequestedWeekdayLabel(String normalizedQuery) {
        if (normalizedQuery == null) return null;
        if (normalizedQuery.matches(".*\\bdomingos?\\b.*")) return "domingo";
        if (normalizedQuery.matches(".*\\bsabados?\\b.*")) return "sabado";
        return ar.edu.uba.fiuba.connect.assistant.routing.AcademicPlanIntent.dayOf(normalizedQuery);
    }

    private static String extractRequestedShiftLabel(String normalizedQuery) {
        if (normalizedQuery == null) return null;
        if (normalizedQuery.matches(".*\\b(?:turno manana|a la manana|por la manana|de manana)\\b.*")) return "manana";
        if (normalizedQuery.matches(".*\\b(?:turno tarde|a la tarde|por la tarde|de tarde)\\b.*")) return "tarde";
        if (normalizedQuery.matches(".*\\b(?:turno noche|a la noche|por la noche|de noche|nocturn[oa]s?)\\b.*")) return "noche";
        return null;
    }

    private static boolean matchesRequestedShift(String rawText, String shiftToken) {
        if (rawText == null || rawText.isBlank()) return false;
        // Start time comes before "–" or "-" in formatted schedules: "Lunes · 19:00–22:00"
        var m = java.util.regex.Pattern.compile("(\\d{2}):\\d{2}\\s*[–-]").matcher(rawText);
        boolean foundAny = false;
        while (m.find()) {
            foundAny = true;
            int hour = Integer.parseInt(m.group(1));
            if ("manana".equals(shiftToken) && hour < 13) return true;
            if ("tarde".equals(shiftToken) && hour >= 13 && hour < 18) return true;
            if ("noche".equals(shiftToken) && hour >= 18) return true;
        }
        return !foundAny && AcademicReranker.normalize(rawText).contains(shiftToken);
    }

    private static boolean hasExplicitUncataloguedSubjectMention(String normalizedQuery) {
        return normalizedQuery != null && UNCATALOGUED_SUBJECT_MENTION.matcher(normalizedQuery).matches();
    }

    private static boolean isModifiedUncataloguedSubjectQuery(String normalizedQuery, Map<String, String> resolvedSubjects) {
        if (normalizedQuery == null || resolvedSubjects == null || resolvedSubjects.isEmpty()) {
            return false;
        }
        return (resolvedSubjects.size() == 1 && resolvedSubjects.containsKey("03") && hasExplicitUncataloguedSubjectMention(normalizedQuery))
                || (resolvedSubjects.size() == 1 && resolvedSubjects.containsKey("TA044")
                        && normalizedQuery.matches(".*\\bbase de datos (?:ii|iii|2|3)\\b.*"))
                || (resolvedSubjects.size() == 1 && resolvedSubjects.containsKey("TA043")
                        && normalizedQuery.matches(".*\\bsistemas operativos (?:ii|iii|2|3)\\b.*"))
                || (resolvedSubjects.size() == 1 && resolvedSubjects.containsKey("TA048")
                        && normalizedQuery.matches(".*\\bredes (?:ii|iii|2|3)\\b.*"));
    }

    private static java.util.OptionalInt extractCalendarMonth(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return java.util.OptionalInt.empty();
        }
        String padded = " " + normalizedQuery + " ";
        if (padded.contains(" enero ")) return java.util.OptionalInt.of(1);
        if (padded.contains(" febrero ")) return java.util.OptionalInt.of(2);
        if (padded.contains(" marzo ")) return java.util.OptionalInt.of(3);
        if (padded.contains(" abril ")) return java.util.OptionalInt.of(4);
        if (padded.contains(" mayo ")) return java.util.OptionalInt.of(5);
        if (padded.contains(" junio ")) return java.util.OptionalInt.of(6);
        if (padded.contains(" julio ")) return java.util.OptionalInt.of(7);
        if (padded.contains(" agosto ")) return java.util.OptionalInt.of(8);
        if (padded.contains(" septiembre ") || padded.contains(" setiembre ")) return java.util.OptionalInt.of(9);
        if (padded.contains(" octubre ")) return java.util.OptionalInt.of(10);
        if (padded.contains(" noviembre ")) return java.util.OptionalInt.of(11);
        if (padded.contains(" diciembre ")) return java.util.OptionalInt.of(12);
        return java.util.OptionalInt.empty();
    }

    private static List<String> extractPrerequisiteSubjectTerms(List<String> terms) {
        if (terms == null || terms.isEmpty()) return List.of();
        Set<String> prereqStop = Set.of(
                "correlativa", "correlativas", "requisito", "requisitos",
                "necesito", "requiere", "requieren", "previa", "previas", "cursar", "aprobar");
        List<String> out = new ArrayList<>();
        for (String t : terms) {
            if (t != null && !t.isBlank() && !prereqStop.contains(t)) {
                out.add(t);
            }
        }
        return List.copyOf(out);
    }

    private static List<String> extractCalendarSearchTerms(List<String> thematicTerms, String normalizedQuery) {
        Set<String> allowedCalendarTerms = Set.of(
                "inscripcion", "desinscripcion", "parcial", "integradora", "recuperacion",
                "clases", "tramite", "encuesta", "certificado", "prorroga", "excepcion",
                "verano", "receso", "invierno", "feriado", "prioridad", "oferta", "especiales");
        boolean asksSpecialTables = normalizedQuery != null && normalizedQuery.matches(".*\\bespecial(?:es)?\\b.*");
        Set<String> specific = new LinkedHashSet<>();
        if (thematicTerms != null) {
            for (String raw : thematicTerms) {
                if (raw == null || raw.isBlank()) continue;
                String mapped = switch (raw) {
                    case "inscripciones", "inscripcion", "inscribirse", "inscribirme", "inscribir", "inscribo", "anotarse", "anotarme", "anoto" ->
                            "inscripcion";
                    case "desinscripciones", "desinscripcion", "desinscribirse", "desinscribirme", "desinscribir", "desinscribo", "baja" ->
                            "desinscripcion";
                    case "parciales", "parcial" -> "parcial";
                    case "integradoras", "integradora", "finales", "final", "mesas", "mesa" ->
                            asksSpecialTables ? "especiales" : "integradora";
                    case "especial", "especiales" -> "especiales";
                    case "recuperatorios", "recuperatorio", "recuperaciones", "recuperacion" ->
                            "recuperacion";
                    case "clases", "clase", "cursada" -> "clases";
                    case "tramites", "tramite" -> "tramite";
                    case "encuestas", "encuesta" -> "encuesta";
                    case "certificados", "certificado" -> "certificado";
                    case "prorrogas", "prorroga" -> "prorroga";
                    case "excepciones", "excepcion", "correlatividades" -> "excepcion";
                    case "prioridades", "prioridad", "turnos" -> "prioridad";
                    case "verano" -> "verano";
                    default -> raw;
                };
                if (allowedCalendarTerms.contains(mapped)) {
                    specific.add(mapped);
                }
            }
        }
        if (specific.isEmpty() && normalizedQuery != null) {
            if (asksSpecialTables) specific.add("especiales");
            else if (normalizedQuery.contains("desinscripcion") || normalizedQuery.contains("desinscrib")
                    || normalizedQuery.matches(".*\\bde baja\\b.*")) specific.add("desinscripcion");
            else if (normalizedQuery.contains("inscripcion") || normalizedQuery.contains("inscrib")) specific.add("inscripcion");
            else if (normalizedQuery.contains("parcial")) specific.add("parcial");
            else if (normalizedQuery.contains("integradora") || normalizedQuery.contains("final")) specific.add("integradora");
            else if (normalizedQuery.contains("clases")
                    || normalizedQuery.matches(".*\\b(?:cuatrimestre|cuatri|1c|2c)\\b.*")) specific.add("clases");
            else if (normalizedQuery.contains("verano")) specific.add("verano");
        }
        return List.copyOf(specific);
    }

    private List<CandidateDocument> filterCandidatesToSubjects(List<CandidateDocument> candidates,
                                                               Map<String, String> targetSubjects,
                                                               Map<String, Set<String>> subjectAliases) {
        if (candidates == null || candidates.isEmpty() || targetSubjects == null || targetSubjects.isEmpty()) {
            return candidates == null ? List.of() : candidates;
        }
        Set<String> allowedKeys = new LinkedHashSet<>();
        for (Map.Entry<String, String> e : targetSubjects.entrySet()) {
            String upper = e.getKey().trim().toUpperCase(java.util.Locale.ROOT);
            allowedKeys.add("code:" + upper);
            for (String alias : subjectAliases.getOrDefault(upper, Set.of())) {
                allowedKeys.add("code:" + alias);
            }
            if (e.getValue() != null && !e.getValue().isBlank()) {
                allowedKeys.add("name:" + AcademicReranker.normalize(e.getValue()));
            }
        }
        List<CandidateDocument> filtered = new ArrayList<>(candidates.size());
        for (CandidateDocument doc : candidates) {
            if (doc == null) continue;
            if (doc.subjectCode() == null || doc.subjectCode().isBlank()) {
                if (doc.resourceKind() != ResourceKind.ACADEMIC_EVENT) {
                    filtered.add(doc);
                } else {
                    String titleNorm = AcademicReranker.normalize(doc.title());
                    if (targetSubjects.values().stream().anyMatch(name -> titleNorm.contains(AcademicReranker.normalize(name)))) {
                        filtered.add(doc);
                    }
                }
                continue;
            }
            Set<String> docKeys = extractSubjectKeys(doc, subjectAliases);
            if (sharesSubject(allowedKeys, docKeys)) {
                filtered.add(doc);
            }
        }
        return filtered;
    }
}
