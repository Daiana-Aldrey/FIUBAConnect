package ar.edu.uba.fiuba.connect.assistant.llm;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.EligibleSubject;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.LlmProvider;
import ar.edu.uba.fiuba.connect.assistant.grounding.AssistantPrompts;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker;
import ar.edu.uba.fiuba.connect.assistant.retrieval.JdbcRetrievalService;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Proveedor determinístico local para desarrollo y entornos sin API key de LLM.
 * Sintetiza respuestas útiles en Markdown citando exclusivamente las fuentes recuperadas.
 */
@Component("deterministicLlmProvider")
public class DeterministicLlmProvider implements LlmProvider {

    @Override
    public Optional<String> complete(String systemPrompt, List<ChatMessage> conversation) {
        return Optional.empty();
    }

    @Override
    public boolean isAvailable() {
        return false;
    }

    @Override
    public String name() {
        return "deterministic-fallback";
    }

    public static String buildDeterministicAnswer(String query,
                                                  AcademicContext context,
                                                  RetrievalResult retrieval) {
        if (retrieval == null || !retrieval.hasSufficientContext()
                || retrieval.sources() == null || retrieval.sources().isEmpty()) {
            return AssistantPrompts.NO_CONTEXT_ANSWER;
        }

        List<AssistantSource> sources = retrieval.sources();
        String normQuery = AcademicReranker.normalize(query);
        if (JdbcRetrievalService.isAcademicProfileStatusQuery(normQuery) && context != null && context.complete()) {
            return buildAcademicProfileStatusAnswer(normQuery, context, sources);
        }
        if (JdbcRetrievalService.isPersonalNotificationQuery(normQuery)
                || JdbcRetrievalService.isPersonalConnectionQuery(normQuery)) {
            return buildPersonalStatusAnswer(normQuery, sources);
        }
        boolean eligibilityQuery = AcademicReranker.isCourseEligibilityQuery(normQuery)
                && (!JdbcRetrievalService.isPrerequisiteQuery(normQuery)
                || normQuery.matches(".*\\b(me faltan|me quedan|puedo cursar|me puedo anotar|puedo anotarme)\\b.*"));
        if (eligibilityQuery && context != null && context.complete() && context.hasEligibleSubjects()) {
            return buildEligibleSubjectsAnswer(context, sources);
        }

        boolean isCampusMap = sources.stream().anyMatch(s -> s.resourceKind() == ResourceKind.CAMPUS_MAP);
        if (isCampusMap) {
            return buildCampusMapAnswer(normQuery, sources, retrieval.resolvedSubjectName());
        }
        boolean reviewIntent = JdbcRetrievalService.isReviewIntentQuery(normQuery);
        boolean workGroupIntent = JdbcRetrievalService.isWorkGroupIntentQuery(normQuery);
        boolean exchangeIntent = JdbcRetrievalService.isCommissionExchangeQuery(normQuery);
        boolean procedural = JdbcRetrievalService.isProceduralUsageQuery(normQuery);
        boolean schedulesOnly = !workGroupIntent && !exchangeIntent
                && JdbcRetrievalService.isStrictSchedulesOnlyQuery(normQuery);
        StringBuilder sb = new StringBuilder();
        if (schedulesOnly) {
            sb.append("Horarios por comisión en **FIUBA Connect**:\n\n");
            appendSourceBullets(sb, sources, false);
            return sb.toString().trim();
        }

        if (procedural && workGroupIntent) {
            sb.append(AssistantPrompts.WORK_GROUPS_PROCEDURAL_GUIDE).append("\n\n");
        } else if (procedural && exchangeIntent) {
            sb.append(AssistantPrompts.COMMISSION_EXCHANGE_PROCEDURAL_GUIDE).append("\n\n");
        }

        String resolvedSubjectName = retrieval.hasResolvedSubjectName() ? retrieval.resolvedSubjectName().trim() : null;
        boolean conciseMaterialList = JdbcRetrievalService.isClearMaterialSearchQuery(normQuery);
        sb.append(buildDomainIntro(normQuery, sources.size(), retrieval.appliedAcademicBoost(), resolvedSubjectName)).append("\n\n");

        appendSourceBullets(sb, sources, conciseMaterialList);
        boolean hasWrittenReviews = sources.stream().anyMatch(s -> "Reseña".equalsIgnoreCase(s.badge()));
        boolean hasSectionsOrChairs = sources.stream().anyMatch(s ->
                s.resourceKind() == ResourceKind.REVIEW || s.resourceKind() == ResourceKind.PROFESSORSHIP);
        if (reviewIntent && !hasWrittenReviews && hasSectionsOrChairs) {
            sb.append("\nTodavía no hay reseñas escritas cargadas para estas cátedras/comisiones en **FIUBA Connect**. "
                    + "Podés consultar la información o dejar la primera reseña en **Reviews de docentes y cátedras**.");
        } else if ((workGroupIntent || exchangeIntent)
                && resolvedSubjectName == null
                && (context == null || !context.hasCurrentCourses())
                && !retrieval.appliedAcademicBoost()) {
            sb.append("\nComo todavía no cargaste materias en curso en **Situación Académica**, te muestro opciones abiertas generales. "
                    + "Podés cargar tus cursadas para filtrar por tus materias o abrir las tarjetas de abajo.");
        } else if (!conciseMaterialList) {
            sb.append("\nPodés abrir cualquiera de las tarjetas de abajo para ir directo al contenido en la plataforma.");
        }
        return sb.toString();
    }

    private static String buildDomainIntro(String normQuery,
                                           int count,
                                           boolean appliedAcademicBoost,
                                           String resolvedSubjectName) {
        String boostNote = appliedAcademicBoost ? " (priorizando contenido de tus materias en curso)" : "";
        String subjectNote = (resolvedSubjectName != null && !resolvedSubjectName.isBlank())
                ? " para **" + resolvedSubjectName + "**"
                : "";
        if (JdbcRetrievalService.isPersonalLibraryQuery(normQuery)) {
            return "Materiales y publicaciones guardadas" + subjectNote + " en **Mi biblioteca** de **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isWorkGroupIntentQuery(normQuery)) {
            return "Grupos de trabajo abiertos" + subjectNote + " en **FIUBA Connect**" + boostNote + ":";
        }
        if (JdbcRetrievalService.isCommissionExchangeQuery(normQuery)) {
            return "Solicitudes activas de cambio de comisión" + subjectNote + " en **FIUBA Connect**" + boostNote + ":";
        }
        if (JdbcRetrievalService.isOpportunityIntentQuery(normQuery)) {
            return "Oportunidades, charlas y talleres vigentes en **Agenda académica** de **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isPersonalAgendaQuery(normQuery)) {
            return "Tus eventos próximos en **Agenda personal** de **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isCalendarIntentQuery(normQuery)) {
            return "Fechas y eventos en **Agenda académica** de **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isSchedulesOrModalityQuery(normQuery)) {
            return "Información de cursada (horarios, modalidad y sede) en **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.hasExplicitReviewWords(normQuery)) {
            return "Reseñas y opiniones de la comunidad en **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.mentionsProfessorshipOrCommission(normQuery)) {
            return "Cátedras y comisiones registradas en **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isReviewIntentQuery(normQuery)) {
            return "Reseñas y opiniones de la comunidad en **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isPrerequisiteQuery(normQuery)) {
            return "Correlativas y requisitos registrados en **FIUBA Connect**:";
        }
        if (JdbcRetrievalService.isClearMaterialSearchQuery(normQuery)) {
            return "Materiales y exámenes disponibles en los foros de **FIUBA Connect**:";
        }
        return "Encontré **" + count + (count == 1 ? " resultado relevante**" : " resultados relevantes**")
                + " en **FIUBA Connect** para tu consulta" + boostNote + ":";
    }

    private static String buildEligibleSubjectsAnswer(AcademicContext context, List<AssistantSource> sources) {
        List<EligibleSubject> eligible = context.materiasHabilitadas();
        StringBuilder sb = new StringBuilder();
        sb.append("Según tu situación académica registrada en **FIUBA Connect**, tenés **")
                .append(eligible.size())
                .append(eligible.size() == 1 ? " materia habilitada**" : " materias habilitadas**")
                .append(" para cursar:\n\n");

        for (EligibleSubject subject : eligible) {
            int sourceIndex = findSourceIndex(sources, subject);
            sb.append("- **").append(subject.name()).append("** (`").append(subject.code()).append("`)");
            if (sourceIndex > 0) {
                sb.append(" [").append(sourceIndex).append(']');
            }
            sb.append('\n');
        }

        List<AssistantSource> catedras = sources.stream()
                .filter(s -> s.resourceKind() == ResourceKind.PROFESSORSHIP || "Cátedra".equalsIgnoreCase(s.badge()))
                .toList();
        if (!catedras.isEmpty()) {
            sb.append("\nCátedras disponibles para estas materias:\n");
            for (AssistantSource c : catedras) {
                int idx = sources.indexOf(c) + 1;
                sb.append("- [").append(idx).append("] **").append(c.title()).append("**");
                if (c.snippet() != null && !c.snippet().isBlank()) {
                    sb.append(": ").append(c.snippet());
                }
                sb.append('\n');
            }
        }

        sb.append("\nPodés abrir las tarjetas de abajo para ir al foro o cátedra de cada materia o revisar el detalle completo en **Situación Académica**.");
        return sb.toString();
    }

    private static String buildCampusMapAnswer(String normQuery, List<AssistantSource> sources, String seriesLabel) {
        StringBuilder sb = new StringBuilder();
        if (seriesLabel != null && !seriesLabel.isBlank()) {
            sb.append("Aulas y espacios registrados en **").append(seriesLabel)
                    .append("** del plano de **FIUBA Connect** (Sede Paseo Colón):\n\n");
        } else {
            sb.append("Ubicación en el plano de **FIUBA Connect** (Sede Paseo Colón):\n\n");
        }
        boolean hasHours = false;
        for (int i = 0; i < sources.size(); i++) {
            AssistantSource s = sources.get(i);
            sb.append("- [").append(i + 1).append("] **").append(s.title()).append("**");
            if (s.snippet() != null && !s.snippet().isBlank()) {
                sb.append(": ").append(s.snippet());
                if (s.snippet().contains("Horario:")) {
                    hasHours = true;
                }
            }
            sb.append('\n');
        }
        boolean asksHours = normQuery != null && normQuery.matches(".*\\b(hora|horas|horario|horarios|abre|abren|cierra|cierran|atencion|atiende|atienden)\\b.*");
        if (asksHours && !hasHours) {
            sb.append("\nFIUBA Connect no registra horarios de atención para este espacio en el mapa; podés ver su ubicación exacta en el plano.");
        } else {
            sb.append("\nPodés abrir cualquiera de las tarjetas de abajo para ver el espacio señalado directamente en **Mapa de la facultad**.");
        }
        return sb.toString();
    }

    private static String buildAcademicProfileStatusAnswer(String normQuery,
                                                           AcademicContext context,
                                                           List<AssistantSource> sources) {
        AssistantSource profileSource = sources.get(0);
        String snippet = profileSource.snippet() == null ? "" : profileSource.snippet();
        StringBuilder sb = new StringBuilder();
        String careerLabel = context.careerName() != null ? context.careerName() : "tu carrera";
        if (context.planCode() != null) {
            careerLabel += " (Plan " + context.planCode() + ")";
        }

        if (normQuery.contains("credito")) {
            int approvedCount = context.materiasAprobadas() == null ? 0 : context.materiasAprobadas().size();
            int currentCount = context.materiasCursando() == null ? 0 : context.materiasCursando().size();
            sb.append("Según tu historial en **Situación Académica** para **").append(careerLabel).append("**, tenés **")
                    .append(context.creditosAprobados()).append(" créditos aprobados** [1].\n\n")
                    .append("- Materias aprobadas registradas: **").append(approvedCount).append("**\n")
                    .append("- Materias en curso: **").append(currentCount).append("**");
        } else if (normQuery.contains("aprob")) {
            if (context.materiasAprobadas() == null || context.materiasAprobadas().isEmpty()) {
                sb.append("Todavía no tenés materias aprobadas registradas en **").append(careerLabel).append("** (**0 créditos aprobados**) [1].");
            } else {
                String list = extractSectionValue(snippet, "Materias aprobadas");
                if (list.isBlank()) {
                    list = String.join(", ", context.materiasAprobadas());
                }
                sb.append("Tenés **").append(context.materiasAprobadas().size())
                        .append(context.materiasAprobadas().size() == 1 ? " materia aprobada**" : " materias aprobadas**")
                        .append(" y **").append(context.creditosAprobados()).append(" créditos aprobados** en **")
                        .append(careerLabel).append("** [1]:\n\n- ").append(list);
            }
        } else if (normQuery.contains("cursando") || normQuery.contains("en curso") || normQuery.contains("que curso")) {
            if (!context.hasCurrentCourses()) {
                sb.append("Todavía no tenés materias en curso cargadas en **").append(careerLabel).append("** [1].");
            } else {
                String list = extractSectionValue(snippet, "Materias en curso");
                if (list.isBlank()) {
                    list = String.join(", ", context.materiasCursando());
                }
                sb.append("Actualmente estás cursando **").append(context.materiasCursando().size())
                        .append(context.materiasCursando().size() == 1 ? " materia**" : " materias**")
                        .append(" en **").append(careerLabel).append("** [1]:\n\n- ").append(list);
            }
        } else {
            sb.append("Resumen de tu **Situación Académica** en **").append(careerLabel).append("** [1]:\n\n")
                    .append("- ").append(snippet);
        }

        sb.append("\n\nPodés ver o actualizar el detalle completo desde la tarjeta de **Situación Académica** abajo.");
        return sb.toString();
    }

    private static String buildPersonalStatusAnswer(String normQuery, List<AssistantSource> sources) {
        AssistantSource primary = sources.get(0);
        StringBuilder sb = new StringBuilder();
        sb.append("**").append(primary.title()).append("** [1]");
        if (primary.snippet() != null && !primary.snippet().isBlank()) {
            sb.append(":\n\n- ").append(primary.snippet());
        }
        if (JdbcRetrievalService.isPersonalNotificationQuery(normQuery)) {
            sb.append("\n\nPodés abrir **Notificaciones** abajo para revisar el detalle, configurar tus preferencias o administrar tus espacios seguidos.");
        } else {
            sb.append("\n\nPodés abrir **Conexiones** abajo para aceptar o rechazar solicitudes y gestionar tus contactos.");
        }
        return sb.toString();
    }

    private static String extractSectionValue(String snippet, String prefix) {
        if (snippet == null || snippet.isBlank()) return "";
        int idx = snippet.indexOf(prefix);
        if (idx < 0) return "";
        int colonIdx = snippet.indexOf(':', idx);
        if (colonIdx < 0) return "";
        String after = snippet.substring(colonIdx + 1).trim();
        int stopIdx = earliestIndex(after, ". Materias en curso", ". Materias habilitadas", ". Créditos aprobados");
        if (stopIdx >= 0) {
            after = after.substring(0, stopIdx).trim();
        }
        if (after.endsWith(".")) {
            after = after.substring(0, after.length() - 1).trim();
        }
        return after;
    }

    private static int findSourceIndex(List<AssistantSource> sources, EligibleSubject subject) {
        for (int i = 0; i < sources.size(); i++) {
            AssistantSource source = sources.get(i);
            if (source.subjectCode() != null && (source.subjectCode().equals(subject.forumCode())
                    || source.subjectCode().equals(subject.code()))) {
                return i + 1;
            }
        }
        return -1;
    }

    private static void appendSourceBullets(StringBuilder sb, List<AssistantSource> sources, boolean conciseMaterialList) {
        for (int i = 0; i < sources.size(); i++) {
            AssistantSource s = sources.get(i);
            boolean chairOrSection = isChairOrSectionSource(s);
            sb.append("- [").append(i + 1).append("] **").append(s.title()).append("**");
            if (conciseMaterialList && !chairOrSection) {
                sb.append('\n');
                continue;
            }
            if (!chairOrSection) {
                boolean hasMeta = (s.badge() != null && !s.badge().isBlank())
                        || (s.subjectName() != null && !s.subjectName().isBlank());
                if (hasMeta) {
                    sb.append(" (");
                    if (s.badge() != null && !s.badge().isBlank()) {
                        sb.append('*').append(s.badge()).append('*');
                    }
                    if (s.subjectName() != null && !s.subjectName().isBlank()) {
                        if (s.badge() != null && !s.badge().isBlank()) {
                            sb.append(" · ");
                        }
                        sb.append(s.subjectName());
                    }
                    sb.append(')');
                }
            }
            String snippet = chairOrSection
                    ? cleanChairOrSectionSnippet(s)
                    : (s.snippet() == null ? "" : s.snippet().trim());
            if (!snippet.isBlank()) {
                sb.append(chairOrSection ? " - " : ": ").append(formatSnippetForMarkdown(snippet));
            }
            sb.append('\n');
        }
    }

    private static boolean isChairOrSectionSource(AssistantSource s) {
        if (s == null) return false;
        return s.resourceKind() == ResourceKind.PROFESSORSHIP
                || "Cátedra".equalsIgnoreCase(s.badge())
                || "Comisión".equalsIgnoreCase(s.badge());
    }

    private static String cleanChairOrSectionSnippet(AssistantSource s) {
        if (s == null || s.snippet() == null || s.snippet().isBlank()) {
            return "";
        }
        String snippet = JdbcRetrievalService.stripChairSpaceIntro(s.snippet());
        if (snippet.regionMatches(true, 0, "Comisiones:", 0, "Comisiones:".length())) {
            snippet = snippet.substring("Comisiones:".length()).trim();
        }
        int emDashIdx = snippet.indexOf(" — ");
        if (emDashIdx > 0 && s.title() != null) {
            String chairPrefix = snippet.substring(0, emDashIdx).trim();
            if (!chairPrefix.isEmpty()
                    && AcademicReranker.normalize(s.title()).startsWith(AcademicReranker.normalize(chairPrefix))) {
                snippet = snippet.substring(emDashIdx + " — ".length()).trim();
            }
        }
        if (s.title() != null && s.subjectName() != null && !s.subjectName().isBlank()) {
            int dashIdx = s.title().indexOf(" - ");
            String titleHeader = dashIdx > 0 ? s.title().substring(0, dashIdx).trim() : s.title().trim();
            String redundantSectionIntro = titleHeader + " para " + s.subjectName().trim() + ".";
            if (snippet.equalsIgnoreCase(redundantSectionIntro)) {
                return "";
            }
        }
        return snippet;
    }

    private static String formatSnippetForMarkdown(String snippet) {
        int horIdx = snippet.indexOf("Horarios: ");
        if (horIdx < 0) {
            return snippet;
        }
        String afterHorarios = snippet.substring(horIdx + "Horarios: ".length());
        int endIdx = earliestIndex(afterHorarios, ". Sede:", ". Modalidad:", ". Puntaje", ". Comisión");
        if (endIdx < 0 && afterHorarios.endsWith(".")) endIdx = afterHorarios.length() - 1;
        String schedulesPart = (endIdx >= 0 ? afterHorarios.substring(0, endIdx) : afterHorarios).trim();
        if (!schedulesPart.contains("; ") && !schedulesPart.contains("·")) {
            return snippet;
        }
        String prefix = snippet.substring(0, horIdx).trim()
                .replaceAll("\\.\\s+(Comisión\\b)", ".\n\n  $1");
        String suffix = endIdx >= 0 ? afterHorarios.substring(endIdx).trim() : "";
        if (suffix.startsWith(".")) {
            suffix = suffix.substring(1).trim();
        }
        StringBuilder out = new StringBuilder();
        if (!prefix.isEmpty()) {
            out.append(prefix).append(' ');
        }
        out.append("**Horarios:**");
        for (String item : schedulesPart.split(";\\s*")) {
            if (!item.isBlank()) {
                out.append("\n  - ").append(item.trim());
            }
        }
        if (!suffix.isEmpty()) {
            out.append("\n\n  ").append(formatSnippetForMarkdown(suffix));
        }
        return out.toString();
    }

    private static int earliestIndex(String text, String... markers) {
        int best = -1;
        for (String marker : markers) {
            int idx = text.indexOf(marker);
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }
}
