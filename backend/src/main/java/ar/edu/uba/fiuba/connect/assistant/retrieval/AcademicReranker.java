package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AcademicContext;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.AssistantSource;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.EligibleSubject;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.RetrievalResult;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.SourceRouteResolver;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Motor puro de re-ranking académico y filtrado por umbral de relevancia (CA 4 y CA 5).
 * Sin dependencias de Spring ni base de datos para poder testearlo en forma aislada.
 */
@Component
public class AcademicReranker {

    /**
     * Umbral mínimo de relevancia (0..1) para considerar una fuente válida.
     * Si ninguna fuente supera este umbral se informa ausencia de contexto sin invocar al LLM.
     */
    public static final double MIN_RELEVANCE_THRESHOLD = 0.35;
    public static final int MAX_RESULTS = 8;
    public static final double CURRENT_COURSE_BOOST = 0.25;
    public static final double APPROVED_COURSE_BOOST = 0.05;
    public static final double HISTORY_TOPIC_BOOST = 0.45;
    public static final double OUTDATED_PENALTY = 0.15;

    /**
     * Palabras de tipo/intención que no identifican un tema o cátedra específica.
     * Si la consulta tiene términos temáticos además de estos markers, se exige
     * coincidencia con al menos un término temático para evitar falsos positivos.
     */
    public static final Set<String> ENTITY_INTENT_MARKERS = Set.of(
            "catedra", "catedras", "curso", "cursos", "comision", "comisiones",
            "materia", "materias", "apunte", "apuntes", "material", "materiales", "estudio",
            "resumen", "resumenes", "parcial", "parciales", "final", "finales",
            "ejercicio", "ejercicios", "resuelto", "resueltos", "referencia", "referencias",
            "opinion", "opiniones", "opinas", "opina", "opinan", "opinar", "opino",
            "resena", "resenas", "review", "reviews",
            "docente", "docentes", "profesor", "profesores", "profe", "profes", "ayudante", "ayudantes", "jtp",
            "calificacion", "calificaciones", "calificar",
            "recomendas", "recomenda", "recomiendas", "recomienda", "recomiendan", "recomiendo",
            "recomendar", "recomendacion", "recomendaciones",
            "modalidad", "modalidades", "cursada", "cursadas", "guia", "promocion",
            "horario", "horarios", "turno", "turnos", "sede", "sedes", "dia", "dias",
            "fecha", "fechas", "calendario", "agenda", "evento", "eventos",
            "oportunidad", "oportunidades", "taller", "talleres", "charla", "charlas",
            "actividad", "actividades", "pasantia", "pasantias", "beca", "becas",
            "feria", "ferias", "seminario", "seminarios", "jornada", "jornadas",
            "grupo", "grupos", "tp", "tps", "trabajo", "trabajos",
            "cambio", "cambios", "cambiar", "cambiarme", "cambiarse", "intercambio", "intercambios", "intercambiar",
            "permuta", "permutas", "permutar", "solicitud", "solicitudes",
            "puntaje", "puntajes", "rating", "estrellas",
            "disponible", "disponibles", "buscando", "gente", "persona", "personas", "alguien",
            "unirme", "sumarme", "sumar", "integrante", "integrantes", "miembro", "miembros"
    );

    private static final int MAX_TERMS = 8;
    private static final int MAX_SNIPPET_LENGTH = 950;
    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{M}+");
    private static final Pattern NON_DECIMAL_DOT_PATTERN = Pattern.compile("(?<!\\d)\\.(?!\\d)|\\.(?!\\d)|(?<!\\d)\\.");
    private static final Pattern NON_ALNUM_DOT_PATTERN = Pattern.compile("[^a-z0-9.]+");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern REFERENTIAL_FOLLOWUP_PATTERN = Pattern.compile(
            ".*\\by\\s+(?:(?:hay|tienen?|tenes|existe[ns]?|de|que dicen(?: las?| los?)?|cuales? son(?: las?| los?)?|se puede)\\s+)?(?:(?:el|la|los|las|un|una)\\s+)?(apunte|apuntes|parcial|parciales|final|finales|resumen|resumenes|catedra|catedras|profe|profes|docente|docentes|material|materiales|horario|horarios|sede|sedes|modalidad|review|reviews|resena|resenas|opinion|opiniones|promocion|promocionar)\\b.*");
    private static final Pattern REFERENTIAL_ATTR_VERB_PATTERN = Pattern.compile(
            ".*\\b(tiene|tienen|se cursa|se dicta|dicen|opinan|recomiendan|promociona|se puede promocionar)\\b.*");
    private static final Pattern REFERENTIAL_ATTR_TARGET_PATTERN = Pattern.compile(
            ".*\\b(horario|horarios|sede|sedes|modalidad|puntaje|calificacion|opinion|opiniones|review|reviews|resena|resenas|promocion|promocionar)\\b.*");

    private static final Set<String> ROMAN_NUMERALS = Set.of(
            "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x"
    );

    private static final Set<String> STOPWORDS = Set.copyOf(List.of(
            "a", "al", "algo", "algun", "alguna", "algunas", "alguno", "algunos", "ante", "como",
            "con", "cual", "cuales", "cuando", "de", "del", "desde", "donde", "dos", "el", "ella", "en",
            "entre", "era", "es", "esa", "esas", "ese", "eso", "esos", "esta", "estan", "estas",
            "este", "esto", "estos", "fue", "ha", "hay", "hola", "la", "las", "le", "les", "lo",
            "los", "mas", "me", "mi", "mis", "mucho", "muy", "nada", "ni", "no", "nos", "o",
            "para", "pero", "por", "porque", "que", "quien", "quienes", "se", "ser", "si", "sin", "sobre",
            "son", "su", "sus", "tambien", "te", "tengo", "ti", "tiene", "tienen", "todo", "tu",
            "tus", "un", "una", "unas", "uno", "unos", "y", "ya", "yo", "quiero", "necesito",
            "puedo", "pueden", "buscar", "busco", "ver", "saber", "materia", "materias",
            "cuatrimestre", "proximo", "proxima", "proximos", "proximas", "siguiente", "siguientes",
            "dice", "dicen", "dijo", "comenta", "comentan", "habla", "hablan", "sabes", "saben", "conoces", "conocen",
            "mostrame", "mostrar", "decime", "decir", "dame", "dar", "contame", "listame", "listar",
            "mejores", "mejor", "buenas", "buenos", "malas", "malos", "recomendadas", "recomendados",
            "opinas", "opina", "opinan", "opinar", "opino",
            "recomendas", "recomenda", "recomiendas", "recomienda", "recomiendan", "recomiendo",
            "recomendar", "disponible", "disponibles", "buscando", "gente", "persona", "personas",
            "alguien", "unirme", "sumarme", "sumar", "sumo", "armo", "armar", "pido", "pedir",
            "solicito", "solicitar", "publico", "publicar", "creo", "crear", "formo", "formar",
            "encuentro", "encontrar", "hago", "hacer", "realizo", "realizar", "realiza",
            "gestiono", "gestionar", "gestiona", "tramito", "tramitar", "tramita",
            "genero", "generar", "cargo", "cargar", "seccion", "integrante", "integrantes",
            "da", "dan", "das", "cursa", "cursan", "dicta", "dictan",
            "ir", "va", "van", "vas", "ve", "vs", "ud", "uds", "eh", "oh",
            // Conversación, voseo, interrogativos y auxiliares sin carga temática propia
            "buen", "bueno", "malo", "bien", "mal", "gracias", "favor", "porfa", "chau", "adios",
            "ok", "oka", "genial", "dale", "che", "perdona", "disculpa",
            "sos", "soy", "estoy", "estamos", "fui", "fuiste", "fueron", "sera",
            "tenes", "tenemos", "tuve", "tuvo", "tuvieron", "tenga", "tengan",
            "podes", "podemos", "puede", "pueda", "puedan", "podria", "podrias", "podrian", "pudiera", "pude",
            "debo", "debes", "debe", "deben", "haces", "hacemos", "hace", "hacen", "hacia", "hice", "hiciste",
            "decis", "dime", "sabemos", "conoce", "quiere", "queres", "queremos", "quisiera", "queria", "gustaria",
            "necesitas", "necesita", "necesitamos", "sirve", "sirven", "funciona", "funcionan",
            "pasa", "paso", "pasar", "queda", "quedan", "estuvo", "habia", "hubo", "haya", "existe", "existen",
            "seria", "seran", "sea", "sean", "estaria", "estarian",
            "empieza", "empiezan", "arranca", "arrancan", "termina", "terminan", "abre", "abren", "cierra", "cierran",
            "dura", "duran", "suele", "suelen", "permite", "permiten", "deja", "dejan", "toma", "toman",
            "pide", "piden", "exige", "exigen", "requiere", "requieren", "vale", "cuesta",
            "entra", "entran", "salen", "sale", "viene", "vienen",
            "cuanto", "cuanta", "cuantos", "cuantas", "adonde", "hoy", "ayer", "manana", "ahora",
            "siempre", "nunca", "nadie", "alguien", "ninguno", "ninguna", "ningun", "cualquier", "cualquiera",
            "toda", "todos", "todas", "cada",
            "otro", "otra", "otros", "otras", "cosa", "cosas", "vez", "veces", "solo", "sola",
            "solamente", "ademas", "incluso", "aunque", "mientras", "segun", "hacia", "hasta",
            "durante", "mediante", "contra", "bajo", "tras", "igual", "parece", "pienso",
            "acerca", "respecto", "forma", "manera", "modo", "momento",
            "ano", "anos", "mes", "meses", "semana", "semanas", "etapa", "etapas", "instancia", "instancias",
            "ayuda", "ayudar", "ayudas", "ayudame", "duda", "dudas", "consulta", "consultas",
            "pregunta", "preguntas", "info", "informacion"
    ));

    private static final Set<String> REFERENTIAL_EXPLICIT_HINTS = Set.of(
            "esa", "ese", "eso", "esas", "esos", "misma", "mismo", "mismas", "mismos",
            "ahi", "alli", "de ella", "de la misma", "del mismo", "de esa", "de ese", "de esos", "de esas"
    );

    public record CandidateDocument(
            String id,
            SourceType type,
            ResourceKind resourceKind,
            String title,
            String bodyOrSnippet,
            String subjectCode,
            String subjectName,
            String badge,
            boolean outdated,
            int netVotes,
            double baseLexicalScore) {}

    public RetrievalResult rankAndFilter(List<CandidateDocument> candidates,
                                         List<String> queryTerms,
                                         AcademicContext context,
                                         SourceRouteResolver routeResolver,
                                         boolean ambiguousAcademicQuery) {
        return rankAndFilter(candidates, queryTerms, List.of(), context, routeResolver, ambiguousAcademicQuery);
    }

    public RetrievalResult rankAndFilter(List<CandidateDocument> candidates,
                                         List<String> queryTerms,
                                         List<String> historyTerms,
                                         AcademicContext context,
                                         SourceRouteResolver routeResolver,
                                         boolean ambiguousAcademicQuery) {
        return rankAndFilter(candidates, queryTerms, historyTerms, context, routeResolver, ambiguousAcademicQuery, MAX_RESULTS);
    }

    public RetrievalResult rankAndFilter(List<CandidateDocument> candidates,
                                         List<String> queryTerms,
                                         List<String> historyTerms,
                                         AcademicContext context,
                                         SourceRouteResolver routeResolver,
                                         boolean ambiguousAcademicQuery,
                                         int maxResults) {
        if (candidates == null || candidates.isEmpty() || routeResolver == null) {
            return new RetrievalResult(List.of(), false, false);
        }

        List<String> terms = queryTerms == null ? List.of() : queryTerms;
        List<String> safeHistoryTerms = historyTerms == null ? List.of() : historyTerms;
        List<String> thematicTerms = extractThematicTerms(terms);
        if (thematicTerms.isEmpty() && !safeHistoryTerms.isEmpty()) {
            thematicTerms = extractThematicTerms(safeHistoryTerms);
        }
        List<String> substantiveTerms = extractSubstantiveTerms(thematicTerms);
        List<String> requiredTerms = !substantiveTerms.isEmpty() ? substantiveTerms : thematicTerms;

        boolean hasCourses = context != null && context.hasCurrentCourses();
        boolean hasEligible = context != null && context.hasEligibleSubjects();
        boolean appliedAnyBoost = false;
        record ScoredSource(AssistantSource source, double rawScore, boolean historyBoosted) {}
        List<ScoredSource> scored = new ArrayList<>();

        for (CandidateDocument candidate : candidates) {
            if (candidate == null || candidate.type() == null) continue;

            NormalizedCandidate normCandidate = NormalizedCandidate.of(candidate);

            // Los resultados estructurados devueltos por QueryPlan (baseLexicalScore >= 0.80) se respetan sin exigir
            // coincidencia literal con verbos/sinónimos de la pregunta; para el resto se exige término sustantivo.
            if (candidate.baseLexicalScore() < 0.80 && !requiredTerms.isEmpty() && !matchesAnyTerm(normCandidate, requiredTerms)) {
                continue;
            }

            double score = candidate.baseLexicalScore() > 0.0
                    ? Math.min(1.0, candidate.baseLexicalScore())
                    : computeLexicalScore(candidate, normCandidate, terms);

            if (candidate.outdated()) {
                score -= OUTDATED_PENALTY;
            }

            boolean historyBoosted = false;
            if (!safeHistoryTerms.isEmpty() && matchesAnyTerm(normCandidate, safeHistoryTerms)) {
                score += HISTORY_TOPIC_BOOST;
                historyBoosted = true;
            }
            boolean boosted = false;
            if (hasCourses && belongsToCurrentCourses(candidate.subjectCode(), context)) {
                score += CURRENT_COURSE_BOOST;
                boosted = true;
                appliedAnyBoost = true;
            } else if (ambiguousAcademicQuery && hasEligible && belongsToEligibleSubjects(candidate.subjectCode(), context)) {
                // Boost de ranking para materias habilitadas en consultas de cursada sin marcar como materia en curso.
                score += CURRENT_COURSE_BOOST;
            } else if (ambiguousAcademicQuery && context != null && belongsToApprovedCourses(candidate.subjectCode(), context)) {
                score += APPROVED_COURSE_BOOST;
            }

            double finalScore = round3(Math.max(0.0, Math.min(1.0, score)));
            if (finalScore < MIN_RELEVANCE_THRESHOLD) {
                continue;
            }

            Optional<String> resolvedRoute = routeResolver.resolve(
                    candidate.type(), candidate.resourceKind(), candidate.id(),
                    candidate.subjectCode(), candidate.subjectName(), candidate.badge());
            if (resolvedRoute.isEmpty() || !routeResolver.isValidRoute(resolvedRoute.get())) {
                continue;
            }

            scored.add(new ScoredSource(new AssistantSource(
                    candidate.id(),
                    candidate.type(),
                    candidate.resourceKind(),
                    safeTitle(candidate.title()),
                    truncateSnippet(candidate.bodyOrSnippet()),
                    resolvedRoute.get(),
                    finalScore,
                    candidate.subjectCode(),
                    candidate.subjectName(),
                    candidate.badge(),
                    boosted
            ), score, historyBoosted));
        }

        if (scored.isEmpty()) {
            return new RetrievalResult(List.of(), false, false);
        }

        scored.sort(Comparator
                .comparing(ScoredSource::historyBoosted, Comparator.reverseOrder())
                .thenComparing(Comparator.comparingDouble(ScoredSource::rawScore).reversed())
                .thenComparing(s -> s.source().boostedByAcademicContext(), Comparator.reverseOrder())
                .thenComparing(s -> s.source().title() == null ? "" : s.source().title()));

        int effectiveLimit = maxResults > 0 ? maxResults : MAX_RESULTS;
        List<AssistantSource> top = scored.stream()
                .limit(effectiveLimit)
                .map(ScoredSource::source)
                .toList();
        boolean effectiveBoost = appliedAnyBoost && top.stream().anyMatch(AssistantSource::boostedByAcademicContext);
        return new RetrievalResult(top, true, effectiveBoost);
    }

    private record NormalizedCandidate(String title, String body, String subject, String badge) {
        static NormalizedCandidate of(CandidateDocument candidate) {
            return new NormalizedCandidate(
                    normalize(candidate.title()),
                    normalize(candidate.bodyOrSnippet()),
                    normalize((candidate.subjectName() == null ? "" : candidate.subjectName())
                            + " " + (candidate.subjectCode() == null ? "" : candidate.subjectCode())),
                    normalize(candidate.badge())
            );
        }
    }

    /** Calcula un score léxico normalizado [0..1] ponderando título > materia > badge > cuerpo + votos. */
    public static double computeLexicalScore(CandidateDocument candidate, List<String> terms) {
        if (terms == null || terms.isEmpty()) {
            return 0.0;
        }
        return computeLexicalScore(candidate, NormalizedCandidate.of(candidate), terms);
    }

    private static double computeLexicalScore(CandidateDocument candidate,
                                              NormalizedCandidate norm,
                                              List<String> terms) {
        if (terms == null || terms.isEmpty()) {
            return 0.0;
        }
        String normTitle = norm.title();
        String normBody = norm.body();
        String normSubject = norm.subject();
        String normBadge = norm.badge();

        double matchedWeight = 0.0;
        double maxWeight = 0.0;

        for (String term : terms) {
            if (term == null || term.isBlank()) continue;
            maxWeight += 1.0;
            double termScore = 0.0;
            if (containsTerm(normTitle, term)) {
                termScore = Math.max(termScore, 1.0);
            }
            if (containsTerm(normSubject, term)) {
                termScore = Math.max(termScore, 0.85);
            }
            if (containsTerm(normBadge, term)) {
                termScore = Math.max(termScore, 0.65);
            }
            if (containsTerm(normBody, term)) {
                termScore = Math.max(termScore, 0.50);
            }
            matchedWeight += termScore;
        }

        if (maxWeight == 0.0 || matchedWeight == 0.0) {
            return 0.0;
        }

        double base = matchedWeight / maxWeight;
        double voteBonus = candidate.netVotes() > 0 ? Math.min(0.05, candidate.netVotes() * 0.01) : 0.0;
        return Math.min(1.0, base + voteBonus);
    }

    private static boolean containsTerm(String haystack, String term) {
        if (haystack.isBlank() || term.isBlank()) return false;
        if (term.length() <= 2) {
            return containsWholeWord(haystack, term);
        }
        if (term.length() <= 4) {
            return containsWholeWord(haystack, term)
                    || containsWholeWord(haystack, term + "s")
                    || containsWholeWord(haystack, term + "es");
        }
        if (containsInflectedWord(haystack, term)) return true;
        if (term.endsWith("s")) {
            String singular = term.substring(0, term.length() - 1);
            if (containsInflectedWord(haystack, singular)) return true;
        }
        if (term.length() >= 6 && term.endsWith("es")) {
            String singularEs = term.substring(0, term.length() - 2);
            if (containsInflectedWord(haystack, singularEs)) return true;
        }
        return false;
    }

    /** Coincidencia al inicio de palabra admitiendo solo sufijos cortos de flexión (evita "programa" -> "programacion"). */
    private static boolean containsInflectedWord(String normalizedHaystack, String term) {
        if (normalizedHaystack == null || normalizedHaystack.isBlank() || term == null || term.isBlank()) {
            return false;
        }
        int from = 0;
        int len = term.length();
        while (from <= normalizedHaystack.length() - len) {
            int idx = normalizedHaystack.indexOf(term, from);
            if (idx < 0) return false;
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(normalizedHaystack.charAt(idx - 1));
            if (leftOk) {
                int end = idx + len;
                int wordEnd = end;
                while (wordEnd < normalizedHaystack.length() && Character.isLetterOrDigit(normalizedHaystack.charAt(wordEnd))) {
                    wordEnd++;
                }
                int extra = wordEnd - end;
                if (extra == 0) {
                    return true;
                }
                String suffix = normalizedHaystack.substring(end, wordEnd);
                if (!suffix.startsWith("cion") && !suffix.startsWith("ria")
                        && (extra <= 2 || suffix.equals("ito") || suffix.equals("ita")
                                || suffix.equals("itos") || suffix.equals("itas")
                                || suffix.equals("able") || suffix.equals("ables"))) {
                    return true;
                }
            }
            from = idx + 1;
        }
        return false;
    }

    /** Coincidencia al inicio de palabra (evita falsos positivos en medio de otras palabras, ej. "nota" en "anotarse"). */
    public static boolean containsWordPrefix(String normalizedHaystack, String term) {
        if (normalizedHaystack == null || normalizedHaystack.isBlank() || term == null || term.isBlank()) {
            return false;
        }
        int from = 0;
        int len = term.length();
        while (from <= normalizedHaystack.length() - len) {
            int idx = normalizedHaystack.indexOf(term, from);
            if (idx < 0) return false;
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(normalizedHaystack.charAt(idx - 1));
            if (leftOk) {
                return true;
            }
            from = idx + 1;
        }
        return false;
    }

    /** Coincidencia por palabra completa en texto normalizado (evita falsos positivos con términos de 2 caracteres). */
    public static boolean containsWholeWord(String normalizedHaystack, String term) {
        if (normalizedHaystack == null || normalizedHaystack.isBlank() || term == null || term.isBlank()) {
            return false;
        }
        int from = 0;
        int len = term.length();
        while (from <= normalizedHaystack.length() - len) {
            int idx = normalizedHaystack.indexOf(term, from);
            if (idx < 0) return false;
            boolean leftOk = idx == 0 || !Character.isLetterOrDigit(normalizedHaystack.charAt(idx - 1));
            int end = idx + len;
            boolean rightOk = end == normalizedHaystack.length()
                    || !Character.isLetterOrDigit(normalizedHaystack.charAt(end));
            if (leftOk && rightOk) {
                return true;
            }
            from = idx + 1;
        }
        return false;
    }

    private static boolean belongsToCurrentCourses(String subjectCode, AcademicContext context) {
        if (subjectCode == null || subjectCode.isBlank()) return false;
        Set<String> forumCourses = context.forumSubjectsCursando() == null ? Set.of() : context.forumSubjectsCursando();
        Set<String> planCourses = context.materiasCursando() == null ? Set.of() : context.materiasCursando();
        return forumCourses.contains(subjectCode) || planCourses.contains(subjectCode);
    }

    private static boolean belongsToApprovedCourses(String subjectCode, AcademicContext context) {
        if (subjectCode == null || subjectCode.isBlank()) return false;
        Set<String> approved = context.materiasAprobadas() == null ? Set.of() : context.materiasAprobadas();
        return approved.contains(subjectCode);
    }

    private static boolean belongsToEligibleSubjects(String subjectCode, AcademicContext context) {
        if (subjectCode == null || subjectCode.isBlank() || context.materiasHabilitadas() == null) return false;
        for (EligibleSubject eligible : context.materiasHabilitadas()) {
            if (subjectCode.equals(eligible.code()) || subjectCode.equals(eligible.forumCode())) {
                return true;
            }
        }
        return false;
    }

    /** Devuelve únicamente los términos temáticos (excluyendo markers de tipo/intención). */
    public static List<String> extractThematicTerms(List<String> terms) {
        if (terms == null || terms.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String term : terms) {
            if (term != null && !term.isBlank() && !ENTITY_INTENT_MARKERS.contains(term)) {
                out.add(term);
            }
        }
        return List.copyOf(out);
    }

    /** Términos temáticos sustantivos (>= 2 caracteres, excluyendo stopwords y números romanos cortos como "ii"). */
    public static List<String> extractSubstantiveTerms(List<String> thematicTerms) {
        if (thematicTerms == null || thematicTerms.isEmpty()) return List.of();
        List<String> out = new ArrayList<>();
        for (String term : thematicTerms) {
            if (term != null && term.length() >= 2 && !ROMAN_NUMERALS.contains(term) && !STOPWORDS.contains(term)) {
                out.add(term);
            }
        }
        return List.copyOf(out);
    }

    /**
     * Extrae términos temáticos heredados de mensajes USER previos solo cuando la consulta actual
     * sea claramente referencial/elíptica (ej. contiene "esa", "ese", "esa materia", "de la misma",
     * o no tiene ningún término temático propio).
     */
    public static List<String> extractHistoryTerms(String query, List<ChatMessage> history) {
        if (history == null || history.isEmpty()) return List.of();
        String normQuery = normalize(query);
        Set<String> queryOnly = new LinkedHashSet<>();
        addTokens(normQuery, queryOnly);
        boolean referential = isReferential(normQuery);

        // Si la pregunta actual tiene términos propios y NO es elíptica/referencial, es independiente.
        if (!referential && !queryOnly.isEmpty()) {
            return List.of();
        }

        Set<String> inherited = new LinkedHashSet<>();
        for (int i = history.size() - 1; i >= 0 && inherited.size() < MAX_TERMS; i--) {
            ChatMessage msg = history.get(i);
            if (msg != null && msg.role() == ChatRole.USER && msg.content() != null) {
                Set<String> msgTokens = new LinkedHashSet<>();
                addTokens(normalize(msg.content()), msgTokens);
                for (String token : extractThematicTerms(List.copyOf(msgTokens))) {
                    if (!queryOnly.contains(token)) {
                        inherited.add(token);
                    }
                    if (inherited.size() >= MAX_TERMS) break;
                }
                if (!inherited.isEmpty()) break;
            }
        }
        return List.copyOf(inherited);
    }

    private static boolean matchesAnyTerm(NormalizedCandidate candidate, List<String> terms) {
        for (String term : terms) {
            if (term == null || term.isBlank()) continue;
            if (containsTerm(candidate.title(), term)
                    || containsTerm(candidate.subject(), term)
                    || containsTerm(candidate.body(), term)) {
                return true;
            }
        }
        return false;
    }

    /** Minúsculas, sin tildes ni puntuación extra; conserva puntos entre dígitos (p. ej. 75.06). */
    public static String normalize(String text) {
        if (text == null || text.isBlank()) return "";
        String decomposed = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        String withoutMarks = DIACRITICS_PATTERN.matcher(decomposed).replaceAll("");
        String cleanDots = NON_DECIMAL_DOT_PATTERN.matcher(withoutMarks).replaceAll(" ");
        return NON_ALNUM_DOT_PATTERN.matcher(cleanDots).replaceAll(" ").trim();
    }

    /**
     * Extrae términos significativos de la consulta y, cuando la consulta es claramente referencial o carece
     * de términos temáticos propios, incorpora términos de los últimos mensajes USER del historial (CA 1).
     */
    public static List<String> extractTerms(String query, List<ChatMessage> history) {
        Set<String> terms = new LinkedHashSet<>();
        addTokens(normalize(query), terms);

        boolean referential = isReferential(normalize(query));

        boolean needsHistory = terms.isEmpty() || referential;
        if (needsHistory && history != null && !history.isEmpty()) {
            for (int i = history.size() - 1; i >= 0 && terms.size() < MAX_TERMS; i--) {
                ChatMessage msg = history.get(i);
                if (msg != null && msg.role() == ChatRole.USER && msg.content() != null) {
                    addTokens(normalize(msg.content()), terms);
                }
            }
        }

        List<String> list = new ArrayList<>(terms);
        return list.size() > MAX_TERMS ? list.subList(0, MAX_TERMS) : List.copyOf(list);
    }

    private static void addTokens(String normalized, Set<String> target) {
        if (normalized == null || normalized.isBlank()) return;
        for (String token : normalized.split("\\s+")) {
            if (target.size() >= MAX_TERMS) break;
            if (token.length() < 2) continue;
            if (STOPWORDS.contains(token)) continue;
            target.add(token);
        }
    }

    public static boolean isReferential(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        String padded = " " + normalizedQuery + " ";
        for (String hint : REFERENTIAL_EXPLICIT_HINTS) {
            if (padded.contains(" " + hint + " ")) return true;
        }
        // Frases elípticas tipo "y apuntes", "y hay parciales", "y horarios", "y sede"
        if (REFERENTIAL_FOLLOWUP_PATTERN.matcher(padded).matches()) {
            return true;
        }
        // Preguntas elípticas de atributo sin sujeto explícito (ej. "¿Qué horarios tiene?", "¿Qué sede tiene?", "¿En qué sede se cursa?")
        if (REFERENTIAL_ATTR_VERB_PATTERN.matcher(padded).matches()
                && REFERENTIAL_ATTR_TARGET_PATTERN.matcher(padded).matches()) {
            Set<String> tokens = new LinkedHashSet<>();
            addTokens(normalizedQuery, tokens);
            if (extractThematicTerms(List.copyOf(tokens)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** Detecta consultas sobre materias habilitadas, correlativas o qué puede cursar el estudiante. */
    public static boolean isCourseEligibilityQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        if (JdbcRetrievalService.isCommissionExchangeQuery(normalizedQuery)) return false;
        if (normalizedQuery.matches(".*\\b(cuando|fechas?|periodos?|calendario|agenda)\\b.*")
                && !normalizedQuery.contains("puedo cursar")
                && !normalizedQuery.contains("habilitad")) {
            return false;
        }
        return normalizedQuery.contains("puedo cursar")
                || normalizedQuery.contains("puede cursar")
                || normalizedQuery.contains("que cursar")
                || normalizedQuery.contains("que materias cursar")
                || normalizedQuery.contains("que materias puedo")
                || normalizedQuery.contains("que me conviene cursar")
                || normalizedQuery.contains("materias me conviene")
                || normalizedQuery.contains("que me conviene")
                || normalizedQuery.contains("que me queda por cursar")
                || normalizedQuery.contains("que me falta cursar")
                || normalizedQuery.contains("habilitada")
                || normalizedQuery.contains("habilitado")
                || normalizedQuery.contains("correlativ")
                || normalizedQuery.contains("para cursar")
                || normalizedQuery.contains("disponibles para cursar")
                || normalizedQuery.contains("en que me puedo anotar")
                || normalizedQuery.contains("me puedo anotar")
                || normalizedQuery.contains("puedo anotarme")
                || normalizedQuery.contains("me puedo inscribir")
                || normalizedQuery.contains("puedo inscribir")
                || normalizedQuery.contains("inscribirme")
                || normalizedQuery.contains("habilita para cursar");
    }

    /** Detecta consultas generales/ambiguas donde el perfil académico del estudiante desempata (CA 4). */
    public static boolean isAmbiguousAcademicQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) return false;
        return normalizedQuery.contains("parcial")
                || normalizedQuery.contains("final")
                || normalizedQuery.contains("apunte")
                || normalizedQuery.contains("resumen")
                || normalizedQuery.contains("ejercicio")
                || isCourseEligibilityQuery(normalizedQuery);
    }

    private static String safeTitle(String title) {
        return title == null || title.isBlank() ? "Contenido en FIUBA Connect" : title.trim();
    }

    public static String truncateAtWordBoundary(String raw, int maxLength) {
        if (raw == null || raw.isBlank()) return "";
        String collapsed = WHITESPACE_PATTERN.matcher(raw).replaceAll(" ").trim();
        if (collapsed.length() <= maxLength) return collapsed;
        int cut = maxLength - 1;
        int lastSpace = collapsed.lastIndexOf(' ', cut);
        if (lastSpace > (maxLength * 2) / 3) {
            cut = lastSpace;
        }
        return collapsed.substring(0, cut).trim() + "…";
    }

    private static String truncateSnippet(String raw) {
        return truncateAtWordBoundary(raw, MAX_SNIPPET_LENGTH);
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
