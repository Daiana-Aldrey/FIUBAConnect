package ar.edu.uba.fiuba.connect.assistant.grounding;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.AnswerGenerator;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.LlmProvider;
import ar.edu.uba.fiuba.connect.assistant.llm.DeterministicLlmProvider;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;
import ar.edu.uba.fiuba.connect.assistant.retrieval.CampusMapCatalog;
import ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Generador de respuestas ancladas a fuentes recuperadas (CA 5).
 * Si {@code retrieval.hasSufficientContext()} es false, responde de forma controlada sin llamar al LLM.
 */
@Service
public class GroundedAnswerGenerator implements AnswerGenerator {

    private final LlmProvider llmProvider;

    public GroundedAnswerGenerator(LlmProvider llmProvider) {
        this.llmProvider = llmProvider;
    }

    @Override
    public String generate(String query,
                           List<ChatMessage> history,
                           AcademicContext context,
                           RetrievalResult retrieval) {
        if (retrieval == null || !retrieval.hasSufficientContext()
                || retrieval.sources() == null || retrieval.sources().isEmpty()) {
            String normQuery = AcademicReranker.normalize(query);
            String resolvedSubjectName = retrieval != null ? retrieval.resolvedSubjectName() : null;
            return resolveEmptyContextAnswer(
                    normQuery,
                    context,
                    resolvedSubjectName,
                    JdbcRetrievalService.resolvePlatformNavigation(normQuery)
            );
        }

        if (llmProvider != null && llmProvider.isAvailable() && shouldUseLlmForAnswer(query)) {
            List<ChatMessage> conversation = new ArrayList<>();
            if (history != null) {
                for (ChatMessage msg : history) {
                    if (msg != null && msg.role() != null && msg.content() != null && !msg.content().isBlank()) {
                        String sanitizedContent = AssistantPrompts.stripPromptTags(msg.content());
                        if (!sanitizedContent.isBlank()) {
                            conversation.add(new ChatMessage(msg.role(), sanitizedContent));
                        }
                    }
                }
            }
            String userPrompt = AssistantPrompts.buildUserPrompt(query, context, retrieval.sources());
            conversation.add(new ChatMessage(ChatRole.USER, userPrompt));

            Optional<String> raw = llmProvider.complete(AssistantPrompts.SYSTEM_PROMPT, conversation);
            if (raw.isPresent()) {
                String sanitized = AssistantPrompts.sanitizeLlmAnswer(raw.get(), retrieval.sources().size());
                if (sanitized != null) {
                    return sanitized;
                }
            }
        }

        return DeterministicLlmProvider.buildDeterministicAnswer(query, context, retrieval);
    }

    /**
     * Resuelve la respuesta controlada cuando no hubo contexto recuperado o la respuesta quedó vacía.
     */
    public static String resolveEmptyContextAnswer(String normQuery,
                                                   AcademicContext context,
                                                   String resolvedSubjectName,
                                                   JdbcRetrievalService.PlatformNavigationTarget navigation) {
        boolean hasCurrentCourses = context != null && context.hasCurrentCourses();
        boolean procedural = JdbcRetrievalService.isProceduralUsageQuery(normQuery);

        if (JdbcRetrievalService.isExternalOutOfScopeQuery(normQuery)) {
            return AssistantPrompts.NO_CONTEXT_ANSWER;
        }
        if (navigation != null) {
            return navigation.answer();
        }
        if (JdbcRetrievalService.isPersonalAssignedInstructorQuery(normQuery)) {
            return AssistantPrompts.NO_PERSONAL_INSTRUCTOR_ANSWER;
        }
        if (JdbcRetrievalService.isPersonalCommissionEnrollmentQuery(normQuery)) {
            return AssistantPrompts.NO_PERSONAL_COMMISSION_ANSWER;
        }
        if (JdbcRetrievalService.isPersonalAgendaQuery(normQuery)) {
            return AssistantPrompts.NO_PERSONAL_AGENDA_EVENTS_ANSWER;
        }
        if (JdbcRetrievalService.isOpportunityIntentQuery(normQuery)) {
            return AssistantPrompts.NO_OPPORTUNITIES_ANSWER;
        }
        if (JdbcRetrievalService.isCalendarIntentQuery(normQuery)) {
            if (resolvedSubjectName != null && !resolvedSubjectName.isBlank()) {
                return AssistantPrompts.buildMissingCalendarSubjectDateAnswer(resolvedSubjectName);
            }
            return JdbcRetrievalService.isUpcomingEventsQuery(normQuery)
                    ? AssistantPrompts.NO_UPCOMING_EVENTS_ANSWER
                    : AssistantPrompts.NO_CALENDAR_EVENT_MATCH_ANSWER;
        }
        if (JdbcRetrievalService.isPersonalLibraryQuery(normQuery)) {
            return AssistantPrompts.buildEmptyPersonalLibraryAnswer(resolvedSubjectName);
        }
        if (JdbcRetrievalService.isPersonalDataGapQuery(normQuery)) {
            return AssistantPrompts.buildPersonalDataGapAnswer(normQuery);
        }
        if (JdbcRetrievalService.isUnsupportedPersonalOrOutOfContextQuery(normQuery)) {
            // Consulta personal ambigua: respuesta por defecto en lugar de suponer qué dato pide.
            return AssistantPrompts.NO_CONTEXT_ANSWER;
        }
        if (JdbcRetrievalService.isConversationalOrMetaQuery(normQuery)) {
            return AssistantPrompts.CONVERSATIONAL_HELP_ANSWER;
        }
        if (CampusMapCatalog.isCampusMapQuery(normQuery)) {
            return AssistantPrompts.buildMissingCampusRoomAnswer(resolvedSubjectName);
        }
        if (JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)) {
            return AssistantPrompts.buildWorkGroupsEmptyAnswer(resolvedSubjectName, hasCurrentCourses, procedural);
        }
        if (JdbcRetrievalService.isCommissionExchangeQuery(normQuery)) {
            return AssistantPrompts.buildCommissionExchangeEmptyAnswer(resolvedSubjectName, hasCurrentCourses, procedural);
        }
        if (JdbcRetrievalService.isReviewIntentQuery(normQuery)
                && !JdbcRetrievalService.isStrictSchedulesOnlyQuery(normQuery)) {
            if (JdbcRetrievalService.hasScheduleDayOrShiftOrNegationFilter(normQuery)
                    && !JdbcRetrievalService.hasExplicitReviewWords(normQuery)) {
                return AssistantPrompts.NO_SCHEDULE_FILTER_MATCH_ANSWER;
            }
            if (JdbcRetrievalService.hasExplicitReviewWords(normQuery)) {
                return AssistantPrompts.NO_REVIEWS_ANSWER;
            }
            return AssistantPrompts.NO_CONTEXT_ANSWER;
        }
        if (JdbcRetrievalService.hasScheduleDayOrShiftOrNegationFilter(normQuery)) {
            return AssistantPrompts.NO_SCHEDULE_FILTER_MATCH_ANSWER;
        }
        if (JdbcRetrievalService.isPersonalAcademicPlanRequiredQuery(normQuery)) {
            if (context != null && context.complete()
                    && AcademicReranker.isCourseEligibilityQuery(normQuery)
                    && !JdbcRetrievalService.isPrerequisiteQuery(normQuery)
                    && !context.hasEligibleSubjects()) {
                return AssistantPrompts.NO_ELIGIBLE_SUBJECTS_ANSWER;
            }
            return AssistantPrompts.NO_ACADEMIC_PROFILE_ANSWER;
        }
        return AssistantPrompts.NO_CONTEXT_ANSWER;
    }

    /**
     * Usa respuesta determinística por defecto para minimizar costo/latencia y cuota de API.
     * Solo invoca al LLM cuando la consulta es muy ambigua y no corresponde a un dominio estructurado claro.
     */
    public static boolean shouldUseLlmForAnswer(String query) {
        String norm = AcademicReranker.normalize(query);
        if (norm.isBlank()) {
            return false;
        }
        boolean clearStructuredDomain = JdbcRetrievalService.isPlatformNavigationQuery(norm)
                || JdbcRetrievalService.isPersonalAssignedInstructorQuery(norm)
                || CampusMapCatalog.isCampusMapQuery(norm)
                || JdbcRetrievalService.isPersonalNotificationQuery(norm)
                || JdbcRetrievalService.isPersonalConnectionQuery(norm)
                || JdbcRetrievalService.isPersonalLibraryQuery(norm)
                || JdbcRetrievalService.isAcademicProfileStatusQuery(norm)
                || AcademicReranker.isCourseEligibilityQuery(norm)
                || JdbcRetrievalService.isPrerequisiteQuery(norm)
                || JdbcRetrievalService.isWorkGroupIntentQuery(norm)
                || JdbcRetrievalService.isCommissionExchangeQuery(norm)
                || JdbcRetrievalService.isCalendarIntentQuery(norm)
                || JdbcRetrievalService.isStrictSchedulesOnlyQuery(norm)
                || JdbcRetrievalService.isSchedulesOrModalityQuery(norm)
                || JdbcRetrievalService.isReviewIntentQuery(norm)
                || JdbcRetrievalService.mentionsProfessorshipOrCommission(norm)
                || JdbcRetrievalService.isClearMaterialSearchQuery(norm);
        return !clearStructuredDomain;
    }
}
