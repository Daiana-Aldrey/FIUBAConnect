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
        boolean eligibilityQuery = AcademicReranker.isCourseEligibilityQuery(normQuery);
        if (eligibilityQuery && context != null && context.complete() && context.hasEligibleSubjects()) {
            return buildEligibleSubjectsAnswer(context, sources);
        }

        boolean schedulesOnly = JdbcRetrievalService.isStrictSchedulesOnlyQuery(normQuery);
        StringBuilder sb = new StringBuilder();
        if (schedulesOnly) {
            sb.append("Horarios por comisión en **FIUBA Connect**:\n\n");
            appendSourceBullets(sb, sources);
            return sb.toString().trim();
        }

        sb.append("Encontré **").append(sources.size())
                .append(sources.size() == 1 ? " resultado relevante**" : " resultados relevantes**")
                .append(" en **FIUBA Connect** para tu consulta");
        if (retrieval.appliedAcademicBoost()) {
            sb.append(" (priorizando contenido de tus materias en curso)");
        }
        sb.append(":\n\n");

        appendSourceBullets(sb, sources);
        boolean reviewIntent = JdbcRetrievalService.isReviewIntentQuery(normQuery);
        boolean hasWrittenReviews = sources.stream().anyMatch(s -> "Reseña".equalsIgnoreCase(s.badge()));
        boolean hasSectionsOrChairs = sources.stream().anyMatch(s ->
                s.resourceKind() == ResourceKind.REVIEW || s.resourceKind() == ResourceKind.PROFESSORSHIP);
        if (reviewIntent && !hasWrittenReviews && hasSectionsOrChairs) {
            sb.append("\nTodavía no hay reseñas escritas cargadas para estas cátedras/comisiones en **FIUBA Connect**. "
                    + "Podés consultar la información o dejar la primera reseña en **Reviews de docentes y cátedras**.");
        } else if ((JdbcRetrievalService.isWorkGroupIntentQuery(normQuery) || JdbcRetrievalService.isCommissionExchangeQuery(normQuery))
                && (context == null || !context.hasCurrentCourses())
                && !retrieval.appliedAcademicBoost()) {
            sb.append("\nComo todavía no cargaste materias en curso en **Situación Académica**, te muestro opciones abiertas generales. "
                    + "Podés cargar tus cursadas para filtrar por tus materias o abrir las tarjetas de abajo.");
        } else {
            sb.append("\nPodés abrir cualquiera de las tarjetas de abajo para ir directo al contenido en la plataforma.");
        }
        return sb.toString();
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

    private static void appendSourceBullets(StringBuilder sb, List<AssistantSource> sources) {
        for (int i = 0; i < sources.size(); i++) {
            AssistantSource s = sources.get(i);
            sb.append("- [").append(i + 1).append("] **").append(s.title()).append("**");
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
            if (s.snippet() != null && !s.snippet().isBlank()) {
                sb.append(": ").append(formatSnippetForMarkdown(s.snippet()));
            }
            sb.append('\n');
        }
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
        String prefix = snippet.substring(0, horIdx).trim();
        String suffix = endIdx >= 0 ? afterHorarios.substring(endIdx).trim() : "";
        if (suffix.startsWith(".")) {
            suffix = suffix.substring(1).trim();
        }
        StringBuilder out = new StringBuilder();
        if (!prefix.isEmpty()) {
            out.append(prefix).append('\n');
        }
        out.append("  **Horarios:**");
        for (String item : schedulesPart.split(";\\s*")) {
            if (!item.isBlank()) {
                out.append("\n  - ").append(item.trim());
            }
        }
        if (!suffix.isEmpty()) {
            out.append("\n  ").append(formatSnippetForMarkdown(suffix));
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
