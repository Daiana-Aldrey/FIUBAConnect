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
                || isPersonalCommissionEnrollmentQuery(normalizedQuery)) {
            return new RetrievalResult(List.of(), false, false);
        }

        boolean eligibilityQuery = intent == QueryPlan.DomainIntent.ELIGIBILITY_AND_PREREQUISITES
                || AcademicReranker.isCourseEligibilityQuery(normalizedQuery);
        boolean academicProfileStatusQuery = isAcademicProfileStatusQuery(normalizedQuery);
        boolean personalNotificationQuery = intent == QueryPlan.DomainIntent.PERSONAL_NOTIFICATIONS
                || isPersonalNotificationQuery(normalizedQuery);
        boolean personalConnectionQuery = intent == QueryPlan.DomainIntent.PERSONAL_CONNECTIONS
                || isPersonalConnectionQuery(normalizedQuery);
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
        if (resolvedSubjects.isEmpty() && plan.subjectQuery() != null) {
            resolvedSubjects = resolveSubjectsFromEntries(AcademicReranker.normalize(plan.subjectQuery()), subjectEntries);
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
        boolean explicitFollowUp = plan.isFollowUp() || AcademicReranker.isReferential(normalizedQuery);
        boolean currentIsExamMaterial = isExamMaterialQuery(normalizedQuery);
        boolean allowsImplicitHistorySubject = intent == QueryPlan.DomainIntent.SCHEDULES
                || intent == QueryPlan.DomainIntent.PROFESSORSHIPS
                || intent == QueryPlan.DomainIntent.REVIEWS
                || intent == QueryPlan.DomainIntent.FORUMS_AND_MATERIALS;
        if (resolvedSubjects.isEmpty()
                && (explicitFollowUp || (effectiveThematicTerms.isEmpty() && allowsImplicitHistorySubject))
                && history != null) {
            int lastUserIdx = -1;
            boolean blockedByTopicChange = false;
            for (int i = history.size() - 1; i >= 0; i--) {
                ChatMessage msg = history.get(i);
                if (msg == null || msg.role() != ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole.USER
                        || msg.content() == null || msg.content().isBlank()) {
                    continue;
                }
                lastUserIdx = i;
                String prevNorm = AcademicReranker.normalize(msg.content());
                Map<String, String> prevResolved = resolveSubjectsFromEntries(prevNorm, subjectEntries);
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
                if (effectiveThematicTerms.isEmpty() && !currentIsExamMaterial) {
                    List<String> prevTerms = AcademicReranker.extractThematicTerms(
                            AcademicReranker.extractTerms(msg.content(), List.of()));
                    if (!prevTerms.isEmpty()) {
                        thematicTerms = prevTerms;
                        substantiveTerms = AcademicReranker.extractSubstantiveTerms(prevTerms);
                        effectiveThematicTerms = !substantiveTerms.isEmpty() ? substantiveTerms : prevTerms;
                    }
                }
                break;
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
        List<String> chairTerms = extractChairFilterTerms(plan, resolvedSubjects);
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
                boolean specificSubjectPrereq = prerequisiteQuery && !resolvedSubjects.isEmpty()
                        && !normalizedQuery.matches(".*\\b(me faltan|me quedan|puedo cursar|me puedo anotar|puedo anotarme)\\b.*");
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
                    candidates.addAll(fetchSubjectPrerequisites(entityTerms, safeContext));
                    if (asksForProfessorships) {
                        ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                                normalizedQuery, safeContext, false, 0.75, 0.74);
                        candidates.addAll(bundle.unified());
                    }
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
                    }
                    candidates.addAll(fetchSubjects(!substantiveTerms.isEmpty() ? substantiveTerms : entityTerms, safeContext, true));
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
            case PROFESSORSHIPS -> {
                boolean conciseListing = chairTerms.isEmpty();
                ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                        normalizedQuery, safeContext, ambiguous, 0.85, 0.84, conciseListing);
                candidates.addAll(toReviewsResources(bundle.unified()));
                if (!conciseListing) {
                    List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                            guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.86);
                    candidates.addAll(enrichGuideCandidatesWithSections(guideDocs, bundle.sections()));
                    if (candidates.isEmpty()) {
                        candidates.addAll(fetchReviewsForSubjectAndChair(
                                entityTerms, targetSubjects, chairTerms, safeContext, 0.82));
                    }
                }
            }
            case SCHEDULES -> {
                boolean schedulesOnly = isStrictSchedulesOnlyQuery(normalizedQuery);
                ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                        normalizedQuery, safeContext, ambiguous, 0.85, 0.84, false, schedulesOnly);
                if (schedulesOnly) {
                    candidates.addAll(toReviewsResources(bundle.unified()));
                } else {
                    List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                            guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.86);
                    List<CandidateDocument> enrichedGuide = enrichGuideCandidatesWithSections(guideDocs, bundle.sections());
                    List<CandidateDocument> reviews = fetchReviewsForSubjectAndChair(
                            entityTerms, targetSubjects, chairTerms, safeContext, 0.84);

                    List<CandidateDocument> unified = toReviewsResources(bundle.unified());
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
                        guideNeedles, chairTerms, targetSubjects, subjectNames, topReviews, 0.84);
                List<CandidateDocument> enrichedGuide = enrichGuideCandidatesWithSections(guideDocs, bundle.sections());
                List<CandidateDocument> unified = toReviewsResources(bundle.unified());
                if (reviews.isEmpty() && (!unified.isEmpty() || !enrichedGuide.isEmpty())) {
                    unified = appendMissingCommunityRatingNote(unified);
                    if (unified.isEmpty()) {
                        enrichedGuide = appendMissingCommunityRatingNote(enrichedGuide);
                    }
                }
                candidates.addAll(reviews);
                candidates.addAll(enrichedGuide);
                candidates.addAll(unified);
            }
            case AGENDA -> {
                if (isOpportunityIntentQuery(normalizedQuery)) {
                    List<String> oppTerms = AcademicReranker.extractSubstantiveTerms(effectiveThematicTerms);
                    candidates.addAll(fetchOpportunities(oppTerms));
                    if (oppTerms.isEmpty()) {
                        rankTerms = List.of();
                    }
                } else {
                    boolean upcomingWindowQuery = isUpcomingEventsQuery(normalizedQuery) || entityTerms.isEmpty();
                    candidates.addAll(fetchUpcomingAcademicEvents());
                    if (upcomingWindowQuery) {
                        candidates.addAll(fetchUserEvents(safeContext.userId(), List.of(), true));
                        rankTerms = List.of();
                    } else {
                        candidates.addAll(fetchAcademicEvents(entityTerms));
                        candidates.addAll(fetchUserEvents(safeContext.userId(), entityTerms, false));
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
                } else {
                    candidates.addAll(fetchPostsAndMaterials(focusTerms != null ? focusTerms : searchTerms, safeContext, ambiguous));
                    candidates.addAll(fetchSubjects(entityTerms, safeContext, ambiguous));
                    ChairBundle bundle = fetchChairBundle(entityTerms, targetSubjects, chairTerms, strictChairFilter,
                            normalizedQuery, safeContext, ambiguous, 0.75, 0.74);
                    candidates.addAll(bundle.unified());
                    candidates.addAll(fetchReviews(focusTerms != null ? focusTerms : effectiveThematicTerms, safeContext, 0.75));
                    if (!targetSubjects.isEmpty() || isGuideIntentQuery(normalizedQuery)) {
                        List<CandidateDocument> guideDocs = fetchCommunityGuideReviews(
                                guideNeedles, chairTerms, targetSubjects, subjectNames, false, 0.78);
                        candidates.addAll(enrichGuideCandidatesWithSections(guideDocs, bundle.sections()));
                    }
                    if (prerequisiteQuery && !effectiveThematicTerms.isEmpty()) {
                        candidates.addAll(fetchSubjectPrerequisites(entityTerms, safeContext));
                    }
                    candidates.addAll(fetchAcademicEvents(focusTerms != null ? focusTerms : searchTerms));
                    candidates.addAll(fetchWorkGroups(focusTerms != null ? focusTerms : searchTerms, safeContext));
                }
            }
        }

        int maxResults = switch (intent) {
            case CAMPUS_MAP -> 20;
            case PROFESSORSHIPS, SCHEDULES, REVIEWS, COURSE_EXCHANGES -> EXTENDED_MAX_RESULTS;
            default -> AcademicReranker.MAX_RESULTS;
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
            if (!strictChairFilter && profs.isEmpty() && sections.isEmpty()
                    && !mentionsProfessorshipOrCommission(normalizedQuery)
                    && !isReviewIntentQuery(normalizedQuery)) {
                profs = fetchProfessorships(entityTerms, Map.of(), List.of(), context, ambiguous, profBaseScore);
                sections = fetchCourseSections(entityTerms, Map.of(), List.of(), context, sectionBaseScore);
            }
        } else {
            profs = fetchProfessorships(entityTerms, targetSubjects, List.of(), context, ambiguous, profBaseScore);
            sections = fetchCourseSections(entityTerms, targetSubjects, List.of(), context, sectionBaseScore);
        }
        return new ChairBundle(unifyProfessorshipsAndSections(profs, sections, conciseListing, schedulesOnly), sections);
    }

    private static List<String> extractChairFilterTerms(QueryPlan plan, Map<String, String> resolvedSubjects) {
        if (plan == null || plan.chairOrProfessorQuery() == null || plan.chairOrProfessorQuery().isBlank()) {
            return List.of();
        }
        Set<String> subjectTokens = collectSubjectNameTokens(resolvedSubjects);
        List<String> extracted = AcademicReranker.extractSubstantiveTerms(
                AcademicReranker.extractThematicTerms(
                        AcademicReranker.extractTerms(plan.chairOrProfessorQuery(), List.of())));
        List<String> out = new ArrayList<>();
        for (String term : extracted) {
            if (!subjectTokens.contains(term)) {
                out.add(term);
            }
        }
        return List.copyOf(out);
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
            List<NormalizedSubjectEntry> entries = buildNormalizedSubjectEntries(out);
            SubjectCatalogCache fresh = new SubjectCatalogCache(Map.copyOf(out), entries, now + STATIC_CACHE_TTL_MS);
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
            String normName = AcademicReranker.normalize(e.getValue());
            String normCode = AcademicReranker.normalize(e.getKey());
            Set<String> tokens = normName.isBlank()
                    ? Set.of()
                    : Set.copyOf(java.util.Arrays.asList(normName.split("\\s+")));
            entries.add(new NormalizedSubjectEntry(e.getKey(), e.getValue(), normName, normCode, tokens));
        }
        return List.copyOf(entries);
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
        String padded = " " + normalizedQuery + " ";
        record MatchSpan(NormalizedSubjectEntry entry, int spanLength, int start, int end) {}
        List<MatchSpan> matched = new ArrayList<>();
        for (NormalizedSubjectEntry entry : entries) {
            String normName = entry.normName();
            String normCode = entry.normCode();
            int nameIdx = normName.length() >= 4 ? padded.indexOf(" " + normName + " ") : -1;
            int codeIdx = normCode.length() >= 4 ? padded.indexOf(" " + normCode + " ") : -1;
            if (nameIdx >= 0) {
                matched.add(new MatchSpan(entry, normName.length(), nameIdx, nameIdx + normName.length() + 1));
            } else if (codeIdx >= 0) {
                matched.add(new MatchSpan(entry, normCode.length(), codeIdx, codeIdx + normCode.length() + 1));
            }
        }
        Map<String, String> out = new java.util.LinkedHashMap<>();
        for (MatchSpan m : matched) {
            String mNormName = m.entry().normName();
            Set<String> mTokens = m.entry().normNameTokens();
            boolean shadowed = matched.stream().anyMatch(other -> {
                if (other == m) return false;
                String otherNormName = other.entry().normName();
                if (otherNormName.length() <= mNormName.length() && other.spanLength() <= m.spanLength()) {
                    return false;
                }
                if ((" " + otherNormName + " ").contains(" " + mNormName + " ")) {
                    return true;
                }
                boolean overlapsInQuery = m.start() < other.end() && other.start() < m.end()
                        && other.spanLength() > m.spanLength();
                if (overlapsInQuery) {
                    return true;
                }
                Set<String> otherTokens = other.entry().normNameTokens();
                return otherNormName.length() > mNormName.length()
                        && !mTokens.isEmpty()
                        && otherTokens.containsAll(mTokens);
            });
            if (!shadowed) {
                out.put(m.entry().code(), m.entry().name());
            }
        }
        return out;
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

    public static PlatformNavigationTarget resolvePlatformNavigation(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return null;
        }
        if (normalizedQuery.matches(".*\\b(planificador|combinar horarios?|planific\\w*.*\\b(cursada|cuatrimestre|horarios?|materias?)\\b|armar (mis? |las? |los? |la |el )?(cursada|cuatrimestre|horarios?)|\\b(donde|como)\\b.*\\bplanific\\w*)\\b.*")) {
            return new PlatformNavigationTarget(
                    "Podés planificar tu cursada, combinar horarios y elegir comisiones desde la sección **Planificador** de FIUBA Connect.",
                    new PlatformAction("Armar mi cursada", "Planificá horarios y comisiones del cuatrimestre.", "/planificador", PlatformActionType.PLAN_SCHEDULE)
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
        boolean asksWhereOrHowToUse = normalizedQuery.matches(".*\\b(donde|en que seccion|que seccion|pasos para|como (hago|puedo|veo|miro|consulto|reviso|agrego|sumo|anoto|armo|busco|encuentro|subo|cargo|comparto|aporto|publico|dejo|escribo|creo|edito|modifico|actualizo|cambio|personalizo|califico|realizo|gestiono|uso)|como se (crea|publica|sube|carga|comparte|edita|cambia|actualiza|hace|usa)|hay alguna seccion|tiene alguna seccion)\\b.*")
                && !normalizedQuery.contains("donde se cursa")
                && !normalizedQuery.contains("donde cursa");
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
        if (normalizedQuery.matches(".*\\b(situacion academica|(mi )?plan( de estudios)?|materias? aprobadas?|avance de (la )?carrera|historial academico|creditos aprobados?|correlativas|mi promedio|mis notas|promedio de notas)\\b.*")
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
        if (normalizedQuery.matches(".*\\b(oportunidades?|talleres?|taller|charlas?|actividades?|pasantias?|becas?|ferias?|seminarios?|jornadas?)\\b.*")) {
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
            boolean asksHowToUploadMaterial = normalizedQuery.matches(".*\\b((subir|subo|sube|cargar|cargo|compartir|comparto|aportar|aporto|adjuntar|adjunto|publicar|publico|publica)\\b.*\\b(material|materiales|apunte|apuntes|parcial|parciales|final|finales|resumen|resumenes|guia|guias|archivo|archivos|pdf)\\b|\\b(material|materiales|apunte|apuntes)\\b.*\\b(subir|sube|cargar|carga|compartir|comparte|aportar|publicar|publica))\\b.*");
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

    static boolean isUpcomingEventsQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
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
                                                           boolean ambiguous) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();

        String titleNorm = normalizeSql("p.title");
        String bodyNorm = normalizeSql("p.body");
        String subjectNorm = normalizeSql("fs.name");
        String commentNorm = normalizeSql("c.body");
        String profNameNorm = normalizeSql("p_chair.name");
        String teacherNameNorm = normalizeSql("coalesce(pp.professor_name, '')");

        for (String term : terms) {
            String like = "%" + term + "%";
            clauses.add("(" + titleNorm + " LIKE ? OR " + bodyNorm + " LIKE ? OR " + subjectNorm + " LIKE ? OR lower(p.subject_code) LIKE ?"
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
        }

        if (ambiguous && context.hasCurrentCourses() && !context.forumSubjectsCursando().isEmpty()) {
            String placeholders = String.join(",", context.forumSubjectsCursando().stream().map(s -> "?").toList());
            clauses.add("p.subject_code IN (" + placeholders + ")");
            params.addAll(context.forumSubjectsCursando());
        }

        if (clauses.isEmpty()) {
            return List.of();
        }

        String sql = "SELECT p.id, p.type, p.material_kind, p.title, p.body, p.subject_code, fs.name AS subject_name, p.outdated, "
                + POST_NET_VOTES_SQL
                + "FROM posts p "
                + "JOIN forum_subjects fs ON fs.code = p.subject_code "
                + "WHERE p.parent_id IS NULL AND (" + String.join(" OR ", clauses) + ") "
                + "ORDER BY p.outdated ASC, net_votes DESC, p.created_at DESC "
                + "LIMIT " + CANDIDATE_LIMIT_PER_KIND;

        try {
            return jdbc.query(sql, (rs, i) -> mapPostOrMaterialRow(rs, 0.0), params.toArray());
        } catch (DataAccessException e) {
            log.warn("Error consultando posts/materiales para el asistente: {}", e.getMessage());
            return List.of();
        }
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

        for (String term : terms) {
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
        return new CandidateDocument(
                String.valueOf(rs.getLong("id")),
                type,
                null,
                rs.getString("title"),
                rs.getString("body"),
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
                                                  boolean ambiguous) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String nameNorm = normalizeSql("fs.name");

        for (String term : terms) {
            String like = "%" + term + "%";
            clauses.add("(" + nameNorm + " LIKE ? OR lower(fs.code) LIKE ?)");
            params.add(like);
            params.add(like);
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

        String whereClause = "(" + String.join(" OR ", clauses) + ")";
        if (filterByChair && targetSubjects != null && !targetSubjects.isEmpty()) {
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

        String whereClause = "(" + String.join(" OR ", clauses) + ")";
        if (filterByChair && targetSubjects != null && !targetSubjects.isEmpty()) {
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
        List<CandidateDocument> leadMatches = new ArrayList<>();
        for (CandidateDocument section : sections) {
            String headerNorm = AcademicReranker.normalize(extractSectionHeader(section));
            boolean codeMatch = chairTerms.stream().anyMatch(t -> matchesGuideToken(headerNorm, t, true));
            Set<String> leadProfTokens = extractSectionProfessorTokens(section);
            boolean leadMatch = chairTerms.stream().anyMatch(leadProfTokens::contains);
            if (codeMatch || leadMatch) {
                leadMatches.add(section);
            }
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
        String source = snippet;
        int docIdx = snippet.indexOf("Docentes:");
        if (docIdx >= 0) {
            String rest = snippet.substring(docIdx + "Docentes:".length());
            int endIdx = rest.indexOf(". Horarios:");
            if (endIdx < 0) endIdx = rest.indexOf(". Sede:");
            if (endIdx < 0) endIdx = rest.indexOf(". Modalidad:");
            if (endIdx < 0) endIdx = rest.indexOf('.');
            source = endIdx >= 0 ? rest.substring(0, endIdx) : rest;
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
        return normalizedQuery.contains("catedra")
                || normalizedQuery.contains("curso")
                || normalizedQuery.contains("cursos")
                || normalizedQuery.contains("comision")
                || normalizedQuery.contains("comisiones")
                || normalizedQuery.contains("docente")
                || normalizedQuery.contains("profesor")
                || normalizedQuery.contains("profe");
    }

    private List<CandidateDocument> fetchAcademicEvents(List<String> terms) {
        if (terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String titleNorm = normalizeSql("title");
        String descNorm = normalizeSql("description");
        String catNorm = normalizeSql("category");

        for (String term : terms) {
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
        List<String> topicTerms = terms == null ? List.of() : terms.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(AcademicReranker::normalize)
                .filter(t -> !OPPORTUNITY_STOP_TERMS.contains(t))
                .distinct()
                .limit(6)
                .toList();

        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        clauses.add("category IN ('CHARLAS', 'TALLERES', 'ACTIVIDADES')");
        clauses.add("end_date >= CURRENT_DATE");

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
        if (userId == null) return List.of();
        String dateFilter = nextSevenDaysOnly
                ? "start_date >= CURRENT_DATE AND start_date <= (CURRENT_DATE + 7)"
                : "COALESCE(end_date, start_date) >= CURRENT_DATE";
        String sql = "SELECT id, title, description, category, start_date, end_date, start_time "
                + "FROM user_events "
                + "WHERE user_id = ? AND " + dateFilter + " "
                + "ORDER BY start_date ASC LIMIT 8";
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
                        matchesTerm ? 0.82 : 0.76
                );
            }, userId);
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
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        // Evita confundir la materia "Taller de Programación" / "Taller de Seguridad Informática" con talleres de Agenda.
        String withoutSubjectNames = normalizedQuery
                .replaceAll("\\btaller de (?:programacion|seguridad informatica)\\b", "")
                .trim();
        return withoutSubjectNames.matches(".*\\b(oportunidades?|talleres?|taller|charlas?|actividades?|pasantias?|becas?|ferias?|seminarios?|jornadas?)\\b.*");
    }

    public static boolean isCalendarIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("calendario")
                || normalizedQuery.contains("agenda")
                || normalizedQuery.contains("fecha")
                || normalizedQuery.contains("evento")
                || normalizedQuery.contains("inscripcion")
                || normalizedQuery.contains("cuatrimestre")
                || isOpportunityIntentQuery(normalizedQuery);
    }

    public static boolean isWorkGroupIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("grupo de tp")
                || normalizedQuery.contains("grupos de tp")
                || normalizedQuery.contains("grupos de trabajo")
                || normalizedQuery.contains("grupo de trabajo")
                || normalizedQuery.contains("grupo para el tp")
                || normalizedQuery.contains("grupo para tp")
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
        if (normalizedQuery == null || normalizedQuery.isBlank() || isPlatformNavigationQuery(normalizedQuery)) {
            return false;
        }
        return normalizedQuery.matches(".*\\b(cuantos? creditos?|creditos? aprobados?|que creditos|mis creditos|creditos tengo|creditos llevo|creditos me faltan)\\b.*")
                || normalizedQuery.matches(".*\\b((que|cuales|cuantas) materias? (aprobe|tengo aprobadas?|aprobadas?|estoy cursando|curso|tengo en curso|me faltan|me quedan)|mis materias aprobadas|mis materias en curso|que estoy cursando|materias? aprobe|materias? cursando|cuanto me falta( para recibirme)?|que me falta para recibirme)\\b.*")
                || normalizedQuery.matches(".*\\b(cual es mi situacion academica|como viene mi carrera|mi avance( de (la )?carrera)?|resumen de mi carrera|cuantas materias aprobe|(cual es|que materias tiene) mi plan( de estudios)?)\\b.*");
    }

    /**
     * Indica si la consulta depende del plan de estudios / situación académica personal
     * (avance, créditos, aprobadas, materias habilitadas o qué cursar), excluyendo consultas generales
     * de correlativas de una materia puntual.
     */
    public static boolean isPersonalAcademicPlanRequiredQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || isPlatformNavigationQuery(normalizedQuery)) {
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
                || normalizedQuery.matches(".*\\b((que|cuales) (materias?|catedras?|espacios?) (sigo|estoy siguiendo)|mis espacios seguidos|que sigo en el foro)\\b.*");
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
        String greetingToken = "(?:hola|holaa+|buenas(?: tardes| noches| dias)?|buen dia|que tal|como estas|como va|todo bien|chau|adios|nos vemos|hasta luego|gracias|muchas gracias|mil gracias|dale gracias|ok|oka|okay|genial|joya|perfecto|dale|entendido|listo|claro|buenisimo|excelente|no entendi|no me sirve|nada mas)";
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
                || normalizedQuery.matches(".*\\b(quien sos|que sos|sos un bot|sos una ia|sos humano|que podes hacer|que sabes hacer|en que me podes ayudar|para que servis|como funcionas|como te uso)\\b.*");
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
                + "|mi biblioteca|que guarde en mi biblioteca|mis favoritos|guarde en favoritos|mis publicaciones|mis posts|que publique|(?:publicaciones|posts) hice(?: en el foro)?"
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
        if (isPersonalCommissionEnrollmentQuery(normalizedQuery) || isPersonalDataGapQuery(normalizedQuery)) {
            return true;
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

    /** Consultas externas a FIUBA Connect (clima, deportes, transporte, SIU Guaraní, trámites administrativos). */
    public static boolean isExternalOutOfScopeQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        boolean hasForumOrStudySignal = normalizedQuery.matches(
                ".*\\b(apunte|apuntes|resumen|resumenes|parcial|parciales|foro|foros|material|materiales|ejercicio|ejercicios|tp|tps)\\b.*");
        if (hasForumOrStudySignal) {
            return false;
        }
        return normalizedQuery.matches(".*\\b("
                + "siu|guarani|tad|campus virtual|moodle|aulas virtuales|boleto estudiantil|sube|arancel|cuota"
                + "|clima|pronostico|llueve|temperatura|mundial|partido de futbol"
                + "|colectivo|subte|tren|a que hora abre la facultad|a que hora cierra la facultad"
                + "|telefono de alumnos|mail de alumnos|hay paro|que hora es"
                + "|(?:donde queda|donde esta|direccion de|ubicacion de) (?:la )?sede (?:las heras|paseo colon|ciudad universitaria)"
                + ")\\b.*");
    }

    public static boolean isPrerequisiteQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("correlativa")
                || normalizedQuery.contains("requisitos para")
                || normalizedQuery.contains("necesito para cursar")
                || normalizedQuery.contains("que necesito para")
                || normalizedQuery.contains("previas");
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
                || normalizedQuery.contains("permuta");
    }

    /** Detecta consultas procedurales ("cómo busco", "cómo realizo", "cómo armo", "dónde busco", "cómo pido", "dónde pido", "cómo me sumo", etc.). */
    public static boolean isProceduralUsageQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.matches(".*\\b("
                + "como (busco|armo|pido|me sumo|me uno|publico|creo|formo|solicito|encuentro|me cambio|hago|realizo|gestiono|tramito|cargo|genero|puedo|se hace|se busca|se arma|se pide|se realiza|se gestiona|funciona)"
                + "|donde (busco|armo|pido|publico|creo|formo|solicito|encuentro|me cambio|realizo|gestiono|tramito|cargo|genero|puedo|se busca|se pide|se realiza|se gestiona|esta|estan)"
                + "|en que seccion|desde donde|pasos para"
                + ")\\b.*");
    }

    private List<CandidateDocument> fetchSubjectPrerequisites(List<String> terms, AcademicContext context) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String nameNorm = normalizeSql("s.name");

        for (String term : terms) {
            String like = "%" + term + "%";
            clauses.add("(" + nameNorm + " LIKE ? OR lower(s.code) LIKE ?)");
            params.add(like);
            params.add(like);
        }

        String careerFilter = "";
        if (context != null && context.careerCode() != null && context.planCode() != null) {
            careerFilter = " AND s.career_code = ? AND s.plan_code = ?";
            params.add(context.careerCode());
            params.add(context.planCode());
        }

        String sql = "SELECT s.code, s.name, s.credits, s.min_approved_credits, s.requires_cbc, "
                + "COALESCE(fsc.forum_subject_code, s.code) AS forum_code, "
                + "COALESCE(STRING_AGG(DISTINCT req.name || ' (' || req.code || ')', ', '), '') AS prerequisites "
                + "FROM academic_subjects s "
                + "LEFT JOIN forum_subject_codes fsc ON fsc.code = s.code "
                + "LEFT JOIN academic_prerequisites ap ON ap.career_code = s.career_code AND ap.plan_code = s.plan_code AND ap.subject_code = s.code "
                + "LEFT JOIN academic_subjects req ON req.career_code = ap.career_code AND req.plan_code = ap.plan_code AND req.code = ap.required_code "
                + "WHERE (" + String.join(" OR ", clauses) + ")" + careerFilter + " "
                + "GROUP BY s.code, s.name, s.credits, s.min_approved_credits, s.requires_cbc, fsc.forum_subject_code "
                + "ORDER BY s.name ASC LIMIT 5";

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
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("opinion")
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
                || normalizedQuery.contains("recomendas")
                || normalizedQuery.contains("recomenda")
                || normalizedQuery.contains("recomiendas")
                || normalizedQuery.contains("recomiendan")
                || normalizedQuery.contains("recomiendo")
                || normalizedQuery.contains("recomendar");
    }

    public static boolean isReviewIntentQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return hasExplicitReviewWords(normalizedQuery)
                || normalizedQuery.contains("catedra")
                || normalizedQuery.contains("docente")
                || normalizedQuery.contains("profesor");
    }

    private List<CandidateDocument> fetchWorkGroups(List<String> terms, AcademicContext context) {
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String propNorm = normalizeSql("wg.proposal");
        String subjNorm = normalizeSql("asub.name");
        String codeNorm = normalizeSql("cs.course_code");

        for (String term : terms) {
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

        String sql = "SELECT wg.id, wg.proposal, wg.availability, wg.member_count, wg.capacity, "
                + "cs.course_code, asub.code AS subject_code, asub.name AS subject_name "
                + "FROM work_groups wg "
                + "JOIN course_sections cs ON cs.id = wg.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "WHERE wg.accepting_requests = true AND wg.member_count < wg.capacity AND (" + String.join(" OR ", clauses) + ") "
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
                clauses.add("(" + String.join(" OR ", chairClauses) + ")");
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
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> clauses = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        String codeNorm = normalizeSql("cs.course_code");
        String subjNorm = normalizeSql("asub.name");
        String commNorm = normalizeSql("coalesce(sr.comment, '')");
        String profNorm = normalizeSql("sp.professor");

        for (String term : terms) {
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

        String sql = "SELECT sr.id, sr.rating, "
                + "sr.comment, cs.course_code, asub.code AS subject_code, asub.name AS subject_name, "
                + "ARRAY(SELECT sp.professor FROM section_professors sp WHERE sp.section_id = cs.id ORDER BY sp.professor) AS professors "
                + "FROM section_reviews sr "
                + "JOIN course_sections cs ON cs.id = sr.section_id "
                + "JOIN academic_subjects asub ON asub.id = cs.subject_id "
                + "WHERE " + String.join(" OR ", clauses) + " "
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
                                                               double baseScore) {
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
            if (!top && needles.isEmpty() && chairNeedles.isEmpty() && codes.isEmpty()) return List.of();

            List<CandidateDocument> out = new ArrayList<>();
            for (GuideModel.Subject subject : snapshot.document().subjects()) {
                if (subject == null || subject.code() == null) continue;
                String code = subject.code();
                String subjectName = subjectNames.getOrDefault(code, code);
                boolean codeMatch = codes.contains(code.toUpperCase(java.util.Locale.ROOT));
                if (!codes.isEmpty() && !codeMatch) continue;

                GuideModel.Content general = subject.general();
                if (general != null && general.blocks() != null) {
                    String generalTitle = "Guía de cursada - " + subjectName + " (" + code + ")";
                    int perSubject = 0;
                    for (GuideModel.Block block : general.blocks()) {
                        if (block == null || block.text() == null || block.text().isBlank()) continue;
                        boolean match = codeMatch || (!top && !needles.isEmpty() && matchesAnyGuideNeedle(AcademicReranker.normalize(block.text()), needles));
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
                    String hay = (!chairNeedles.isEmpty() || !needles.isEmpty()) ? AcademicReranker.normalize(title + " " + rawText) : "";
                    boolean chairTitleMatch = !chairNeedles.isEmpty()
                            && chairNeedles.stream().anyMatch(n -> matchesGuideToken(titleNorm, n, true));
                    boolean chairNeedleMatch = !chairNeedles.isEmpty()
                            && chairNeedles.stream().anyMatch(n -> matchesGuideToken(hay, n, true));
                    boolean needleMatch = chairTitleMatch
                            || chairNeedleMatch
                            || (!needles.isEmpty() && matchesAnyGuideNeedle(hay, needles));

                    if (!chairNeedles.isEmpty() && !chairTitleMatch && !chairNeedleMatch) continue;
                    if (!(top || needleMatch || codeMatch)) continue;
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
}
