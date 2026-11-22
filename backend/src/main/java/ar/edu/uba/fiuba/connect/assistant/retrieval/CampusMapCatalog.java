package ar.edu.uba.fiuba.connect.assistant.retrieval;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ResourceKind;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.SourceType;
import ar.edu.uba.fiuba.connect.assistant.retrieval.AcademicReranker.CandidateDocument;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Catálogo en memoria de los ambientes reales cargados en el plano de Sede Paseo Colón
 * ({@code classpath:/campus_map_places.json}). Solo responde sobre espacios y aulas existentes en el mapa.
 */
public final class CampusMapCatalog {

    private static final String RESOURCE_PATH = "/campus_map_places.json";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final CampusMapCatalog DEFAULT_INSTANCE = loadFromClasspath();

    private static final Collator NATURAL_ES = createNaturalCollator();

    private static final Set<String> NON_ENTITY_TOKENS = Set.of(
            "donde", "queda", "quedan", "esta", "estan", "ubicacion", "ubica", "ubican",
            "piso", "pisos", "nivel", "niveles", "mapa", "plano", "planos",
            "facultad", "sede", "paseo", "colon", "edificio", "sector", "ala",
            "cual", "cuales", "que", "hay", "tiene", "tienen", "como", "llego",
            "ir", "ver", "buscar", "encuentro", "encontrar", "del", "las", "los",
            "una", "uno", "para", "por", "con", "sin", "sobre", "serie", "rango",
            "aula", "aulas", "espacio", "espacios", "lugar", "lugares", "habitacion"
    );

    private static final Pattern EXPLICIT_MAP_ENTITY = Pattern.compile(
            ".*\\b(aulas?|gabinete|salon de actos|salon polideportivo|polideportivo|biblioteca"
                    + "|comedor|fotocopiadora|eudeba|cei|hall central|banos?|bano|ascensor(?:es)?"
                    + "|decanato|vicedecanato|tesoreria|mesa de entradas|oficina del decano"
                    + "|departamento naval|departamento de (?:computacion|fisica|matematica|electronica"
                    + "|quimica|idiomas|deportes|alumnos|ingenieria mecanica|ingenieria sanitaria)"
                    + "|instituto de ingenieria (?:biomedica|sanitaria))\\b.*");

    private static final Pattern MAP_WORD = Pattern.compile(
            ".*\\b(mapa(?:s)?(?: de la facultad| de paseo colon| interactivo| de aulas)?|plano(?:s)? de (?:la facultad|paseo colon|pisos?))\\b.*");

    private static final Pattern LOCATION_WITH_SPACE = Pattern.compile(
            ".*\\b(donde queda\\w*|donde esta\\w*|en que piso|que piso|cual piso|como llego|ubicacion|sector|ala)\\b.*"
                    + "\\b(piso|subsuelo|planta baja|paseo colon|edificio|taller|laboratorio|oficina|departamento|instituto|[1-5]\\d{2}[a-z]?|e\\d{1,2}|l\\d{1,2})\\b.*");

    private static final Pattern ROOM_CODE_QUERY = Pattern.compile(
            "\\b(?:(?:aula|gabinete|sala)\\s+([a-z]\\d{1,2}|[1-9]\\d{2}[a-z]?)|(?:el|la)?\\s*(e\\d{1,2}|l\\d{1,2}|[1-9]\\d{2}[a-z]?))\\b");

    private static final Pattern SERIES_NUMBER_PATTERN = Pattern.compile(
            ".*(?:\\b(?:aulas|las(?:\\s+aulas)?(?:\\s+del)?|serie|rango)\\s+(?:del\\s+)?([1-5]00)\\b|\\baula\\s+del\\s+([1-5]00)\\b).*");

    private static final Pattern SERIES_E_PATTERN = Pattern.compile(
            ".*\\b(?:aulas?|las(?:\\s+aulas)?)\\s+e\\b.*");

    private static final Pattern SERIES_L_PATTERN = Pattern.compile(
            ".*\\b(?:aulas?|las(?:\\s+aulas)?)\\s+l\\b.*");

    private static final Pattern FLOOR_FILTER_PATTERN = Pattern.compile(
            "\\b(subsuelo|planta baja|primer piso|piso 1|1\\s*piso|1er piso|1o piso"
                    + "|segundo piso|piso 2|2\\s*piso|2do piso|2o piso"
                    + "|tercer piso|piso 3|3\\s*piso|3er piso|3o piso"
                    + "|cuarto piso|piso 4|4\\s*piso|4to piso|4o piso"
                    + "|quinto piso|piso 5|5\\s*piso|5to piso|5o piso)\\b");

    public record CampusPlaceEntry(
            String id,
            String name,
            String code,
            String category,
            String floorId,
            String floorLabel,
            String sector,
            String hours,
            String description,
            String officialName,
            List<String> aliases) {}

    public enum MatchKind {
        EXACT_ROOM,
        SERIES_OR_FLOOR,
        NAMED_PLACE,
        MAP_NAVIGATION,
        NOT_FOUND
    }

    public record MapSearchResult(
            MatchKind kind,
            List<CandidateDocument> candidates,
            String missingRoomCode,
            String seriesLabel) {}

    private final List<CampusPlaceEntry> places;

    CampusMapCatalog(List<CampusPlaceEntry> places) {
        this.places = places == null ? List.of() : List.copyOf(places);
    }

    public static CampusMapCatalog defaultCatalog() {
        return DEFAULT_INSTANCE;
    }

    private static Collator createNaturalCollator() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("es-AR"));
        collator.setStrength(Collator.PRIMARY);
        return collator;
    }

    private static CampusMapCatalog loadFromClasspath() {
        try (InputStream is = CampusMapCatalog.class.getResourceAsStream(RESOURCE_PATH)) {
            if (is == null) {
                return new CampusMapCatalog(List.of());
            }
            List<CampusPlaceEntry> loaded = MAPPER.readValue(is, new TypeReference<>() {});
            return new CampusMapCatalog(loaded);
        } catch (IOException e) {
            return new CampusMapCatalog(List.of());
        }
    }

    /**
     * Detecta preguntas genéricas de orientación/onboarding (sin aula puntual, serie, piso ni departamento específico),
     * como "¿Cómo encuentro mi aula?", "¿Dónde está el departamento?" o "¿Dónde veo el mapa?".
     */
    public static boolean isCampusMapOnboardingQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        if (normalizedQuery.contains("donde se cursa") || normalizedQuery.contains("donde cursa")) {
            return false;
        }
        boolean asksLocationOrDiscovery = normalizedQuery.matches(
                ".*\\b(donde|en que seccion|que seccion|como (encuentro|encontrar|busco|buscar|ubico|ubicar|veo|ver|uso|usar|llego|llegar|se|puedo|hago))\\b.*");
        if (!asksLocationOrDiscovery) {
            return false;
        }
        if (SERIES_E_PATTERN.matcher(normalizedQuery).matches()
                || SERIES_L_PATTERN.matcher(normalizedQuery).matches()
                || SERIES_NUMBER_PATTERN.matcher(normalizedQuery).matches()) {
            return false;
        }
        if (extractRequestedRoomCode(normalizedQuery) != null || detectFloorId(normalizedQuery) != null) {
            return false;
        }
        boolean mentionsGenericMapTopic = MAP_WORD.matcher(normalizedQuery).matches()
                || normalizedQuery.matches(".*\\b(aulas?|departamentos?|laboratorios?|espacios?|planos?|mapa)\\b.*");
        if (!mentionsGenericMapTopic) {
            return false;
        }
        List<String> specificEntityTokens = extractEntityTokens(normalizedQuery).stream()
                .filter(token -> !token.equals("departamento") && !token.equals("laboratorio"))
                .toList();
        return specificEntityTokens.isEmpty();
    }

    /**
     * Determina si la consulta refiere al mapa de la facultad, pisos o ubicación física de aulas/espacios
     * en Sede Paseo Colón, evitando falsos positivos sobre materias, horarios de cátedras o agenda.
     */
    public static boolean isCampusMapQuery(String normalizedQuery) {
        if (normalizedQuery == null || normalizedQuery.isBlank()) {
            return false;
        }
        if (normalizedQuery.contains("donde se cursa") || normalizedQuery.contains("donde cursa")) {
            return false;
        }
        if (normalizedQuery.matches(".*\\b(talleres?|charlas?|oportunidades?)\\b.*")
                && !normalizedQuery.contains("taller de mecanica")
                && !normalizedQuery.contains("piso")
                && !normalizedQuery.contains("subsuelo")
                && !normalizedQuery.contains("mapa")) {
            return false;
        }
        if (EXPLICIT_MAP_ENTITY.matcher(normalizedQuery).matches()) {
            return true;
        }
        if (MAP_WORD.matcher(normalizedQuery).matches()) {
            return true;
        }
        if (LOCATION_WITH_SPACE.matcher(normalizedQuery).matches()) {
            return true;
        }
        return normalizedQuery.matches(".*\\b(que|cuales) (espacios|lugares|cosas|hay) (hay )?en el (subsuelo|primer piso|segundo piso|tercer piso|cuarto piso|quinto piso|piso [1-5])\\b.*")
                || normalizedQuery.matches(".*\\b(que|cuales) (espacios|lugares|cosas|hay) (hay )?en planta baja\\b.*");
    }

    public MapSearchResult search(String rawQuery) {
        String norm = AcademicReranker.normalize(rawQuery);
        if (norm.isBlank() || places.isEmpty()) {
            return new MapSearchResult(MatchKind.NOT_FOUND, List.of(), null, null);
        }

        // 1. Consultas de serie / rango de aulas ("aulas del 100", "las 200", "aulas E", "aulas L").
        if (SERIES_E_PATTERN.matcher(norm).matches()) {
            List<CampusPlaceEntry> matches = places.stream()
                    .filter(p -> "subsuelo".equals(p.floorId()) && p.code() != null && p.code().startsWith("E"))
                    .sorted(naturalEntryOrder())
                    .toList();
            return seriesOutcome("Serie E (Subsuelo)", matches);
        }
        if (SERIES_L_PATTERN.matcher(norm).matches()) {
            List<CampusPlaceEntry> matches = places.stream()
                    .filter(p -> "piso-1".equals(p.floorId()) && p.code() != null && p.code().startsWith("L"))
                    .sorted(naturalEntryOrder())
                    .toList();
            return seriesOutcome("Serie L (1.º piso)", matches);
        }
        Matcher seriesNum = SERIES_NUMBER_PATTERN.matcher(norm);
        if (seriesNum.matches()) {
            String hundreds = seriesNum.group(1) != null ? seriesNum.group(1) : seriesNum.group(2);
            String targetFloor = "piso-" + hundreds.charAt(0);
            String targetFloorLabel = hundreds.charAt(0) + ".º piso";
            char prefixDigit = hundreds.charAt(0);
            List<CampusPlaceEntry> matches = places.stream()
                    .filter(p -> targetFloor.equals(p.floorId())
                            && p.code() != null
                            && !p.code().isEmpty()
                            && p.code().charAt(0) == prefixDigit)
                    .sorted(naturalEntryOrder())
                    .toList();
            return seriesOutcome("Serie " + hundreds + " (" + targetFloorLabel + ")", matches);
        }

        // 2. Búsqueda de código de aula concreto (ej. 201, 199, E3, L11, 211A).
        String requestedCode = extractRequestedRoomCode(norm);
        if (requestedCode != null) {
            List<CampusPlaceEntry> exact = places.stream()
                    .filter(p -> p.code() != null && p.code().equalsIgnoreCase(requestedCode))
                    .sorted(naturalEntryOrder())
                    .toList();
            if (exact.isEmpty()) {
                return new MapSearchResult(MatchKind.NOT_FOUND, List.of(), requestedCode.toUpperCase(Locale.ROOT), null);
            }
            return new MapSearchResult(MatchKind.EXACT_ROOM, toCandidates(exact, 0.96), null, null);
        }

        // 3. Consultas sobre un piso entero ("qué aulas hay en el subsuelo / 4to piso / planta baja").
        String requestedFloor = detectFloorId(norm);
        List<String> entityTokens = extractEntityTokens(norm);
        if (requestedFloor != null && (entityTokens.isEmpty() || norm.contains("aulas") || norm.contains("que hay"))) {
            boolean onlyAulas = norm.contains("aula");
            List<CampusPlaceEntry> onFloor = places.stream()
                    .filter(p -> requestedFloor.equals(p.floorId()))
                    .filter(p -> !onlyAulas || "aula".equalsIgnoreCase(p.category()))
                    .sorted(naturalEntryOrder())
                    .limit(20)
                    .toList();
            if (!onFloor.isEmpty()) {
                String label = onFloor.get(0).floorLabel();
                return new MapSearchResult(MatchKind.SERIES_OR_FLOOR, toCandidates(onFloor, 0.90), null, label);
            }
        }

        // 4. Búsqueda por nombre, alias o departamento (ej. biblioteca, comedor, baños, depto computación).
        if (!entityTokens.isEmpty()) {
            List<CampusPlaceEntry> matched = matchNamedPlaces(norm, entityTokens, requestedFloor);
            if (!matched.isEmpty()) {
                return new MapSearchResult(MatchKind.NAMED_PLACE, toCandidates(matched, 0.92), null, null);
            }
            return new MapSearchResult(MatchKind.NOT_FOUND, List.of(), null, null);
        }

        // 5. Consulta general sobre dónde ver el mapa de la facultad.
        if (MAP_WORD.matcher(norm).matches()) {
            return new MapSearchResult(MatchKind.MAP_NAVIGATION, List.of(), null, null);
        }

        return new MapSearchResult(MatchKind.NOT_FOUND, List.of(), null, null);
    }

    private MapSearchResult seriesOutcome(String label, List<CampusPlaceEntry> matches) {
        if (matches.isEmpty()) {
            return new MapSearchResult(MatchKind.NOT_FOUND, List.of(), null, label);
        }
        return new MapSearchResult(MatchKind.SERIES_OR_FLOOR, toCandidates(matches, 0.94), null, label);
    }

    private List<CampusPlaceEntry> matchNamedPlaces(String normQuery,
                                                    List<String> entityTokens,
                                                    String floorFilter) {
        record ScoredPlace(CampusPlaceEntry entry, int score) {}
        Map<String, ScoredPlace> bestByNameAndFloor = new LinkedHashMap<>();

        for (CampusPlaceEntry entry : places) {
            if (floorFilter != null && !floorFilter.equals(entry.floorId())) {
                continue;
            }
            String normName = AcademicReranker.normalize(entry.name());
            String normOfficial = entry.officialName() != null ? AcademicReranker.normalize(entry.officialName()) : "";
            StringBuilder searchable = new StringBuilder(normName);
            if (!normOfficial.isBlank()) {
                searchable.append(' ').append(normOfficial);
            }
            if (entry.aliases() != null) {
                for (String alias : entry.aliases()) {
                    searchable.append(' ').append(AcademicReranker.normalize(alias));
                }
            }
            String haystack = searchable.toString().trim();

            int matchedTokens = 0;
            for (String token : entityTokens) {
                if (haystack.contains(token)) {
                    matchedTokens++;
                }
            }
            if (matchedTokens == 0) continue;

            // Si hay varios tokens sustantivos, exigir coincidencia fuerte para no traer falsos positivos.
            if (entityTokens.size() >= 2 && matchedTokens < entityTokens.size()
                    && !haystack.contains(String.join(" ", entityTokens))) {
                continue;
            }

            int score = matchedTokens * 10;
            if (normName.equals(String.join(" ", entityTokens))) {
                score += 30;
            } else if (normQuery.contains(normName) && normName.length() >= 4) {
                score += 20;
            }
            String dedupeKey = entry.floorId() + "::" + entry.name();
            ScoredPlace existing = bestByNameAndFloor.get(dedupeKey);
            if (existing == null || score > existing.score()) {
                bestByNameAndFloor.put(dedupeKey, new ScoredPlace(entry, score));
            }
        }

        return bestByNameAndFloor.values().stream()
                .sorted(Comparator.<ScoredPlace>comparingInt(ScoredPlace::score).reversed()
                        .thenComparing(ScoredPlace::entry, naturalEntryOrder()))
                .map(ScoredPlace::entry)
                .limit(12)
                .toList();
    }

    private static String extractRequestedRoomCode(String norm) {
        Matcher matcher = ROOM_CODE_QUERY.matcher(norm);
        while (matcher.find()) {
            String candidate = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            if (candidate != null && !candidate.isBlank()) {
                return candidate.toUpperCase(Locale.ROOT);
            }
        }
        return null;
    }

    private static String detectFloorId(String norm) {
        if (norm.contains("subsuelo")) return "subsuelo";
        if (norm.contains("planta baja")) return "planta-baja";
        Matcher m = FLOOR_FILTER_PATTERN.matcher(norm);
        if (!m.find()) return null;
        String token = m.group(1);
        if (token.contains("1") || token.contains("primer")) return "piso-1";
        if (token.contains("2") || token.contains("segundo")) return "piso-2";
        if (token.contains("3") || token.contains("tercer")) return "piso-3";
        if (token.contains("4") || token.contains("cuarto")) return "piso-4";
        if (token.contains("5") || token.contains("quinto")) return "piso-5";
        return null;
    }

    private static List<String> extractEntityTokens(String norm) {
        List<String> tokens = new ArrayList<>();
        for (String raw : norm.split("\\s+")) {
            String clean = raw.replaceAll("[^a-z0-9]", "");
            if (clean.length() < 3) continue;
            if (NON_ENTITY_TOKENS.contains(clean)) continue;
            tokens.add(normalizeSingularSpanish(clean));
        }
        return tokens;
    }

    private static String normalizeSingularSpanish(String token) {
        if ("banos".equals(token)) return "bano";
        if ("ascensores".equals(token)) return "ascensor";
        if ("oficinas".equals(token)) return "oficina";
        if ("departamentos".equals(token)) return "departamento";
        if ("laboratorios".equals(token)) return "laboratorio";
        return token;
    }

    private static Comparator<CampusPlaceEntry> naturalEntryOrder() {
        return (a, b) -> {
            if (a.code() != null && b.code() != null) {
                int codeCmp = compareCodes(a.code(), b.code());
                if (codeCmp != 0) return codeCmp;
            }
            return NATURAL_ES.compare(a.name(), b.name());
        };
    }

    private static int compareCodes(String a, String b) {
        String prefixA = a.replaceAll("\\d.*$", "");
        String prefixB = b.replaceAll("\\d.*$", "");
        int pCmp = NATURAL_ES.compare(prefixA, prefixB);
        if (pCmp != 0) return pCmp;
        String numPartA = a.substring(prefixA.length()).replaceAll("\\D.*$", "");
        String numPartB = b.substring(prefixB.length()).replaceAll("\\D.*$", "");
        if (!numPartA.isEmpty() && !numPartB.isEmpty()) {
            int numCmp = Integer.compare(Integer.parseInt(numPartA), Integer.parseInt(numPartB));
            if (numCmp != 0) return numCmp;
        }
        return NATURAL_ES.compare(a, b);
    }

    private static List<CandidateDocument> toCandidates(List<CampusPlaceEntry> entries, double baseScore) {
        List<CandidateDocument> docs = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            CampusPlaceEntry entry = entries.get(i);
            StringBuilder snippet = new StringBuilder();
            snippet.append("Sede Paseo Colón · ").append(entry.floorLabel());
            if (entry.sector() != null && !entry.sector().isBlank()) {
                snippet.append(" · ").append(entry.sector());
            }
            if (entry.hours() != null && !entry.hours().isBlank()) {
                snippet.append(". Horario: ").append(entry.hours());
            }
            if (entry.description() != null && !entry.description().isBlank()) {
                snippet.append(". ").append(entry.description());
            }
            double score = Math.max(0.75, baseScore - (i * 0.004));
            docs.add(new CandidateDocument(
                    entry.floorId() + ":" + entry.id(),
                    SourceType.RESOURCE,
                    ResourceKind.CAMPUS_MAP,
                    entry.name(),
                    snippet.toString(),
                    null,
                    null,
                    entry.floorLabel(),
                    false,
                    0,
                    score
            ));
        }
        return docs;
    }
}
