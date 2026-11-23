package ar.edu.uba.fiuba.connect.assistant.retrieval;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Emparejador estructural de materias del catálogo con resolución exacta, por código/alias legacy
 * y con tolerancia acotada a errores tipográficos (Damerau-Levenshtein), manteniendo invariantes
 * estrictos sobre numerales romanos/arábigos de nivel y sufijos disciplinares para no confundir
 * materias inexistentes con materias reales.
 */
final class SubjectFuzzyMatcher {

    private SubjectFuzzyMatcher() {}

    record Entry(String code, String name, String normName, String normCode, Set<String> normTokens) {}

    private static final Set<String> CONNECTOR_TOKENS = Set.of(
            "al", "con", "de", "del", "el", "en", "la", "las", "los", "o", "para", "por", "su", "y");

    private static final Set<String> LEVEL_SUFFIX_TOKENS = Set.of(
            "a", "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x",
            "1", "2", "3", "4", "5", "6", "7", "8", "9", "10");

    private static final Map<String, String> ARABIC_TO_ROMAN_LEVEL = Map.of(
            "1", "i", "2", "ii", "3", "iii", "4", "iv", "5", "v", "6", "vi");

    private static final Map<String, String> ROMAN_TO_CANONICAL = Map.of(
            "i", "i", "ii", "ii", "iii", "iii", "iv", "iv", "v", "v", "vi", "vi");

    static final Pattern UNCATALOGUED_TAIL_PATTERN = Pattern.compile(
            "^(?:i|ii|iii|iv|v|vi|vii|viii|ix|x"
                    + "|[1-9](?!\\s*cuatrimestre\\b)"
                    + "|neuronales?|electricas?|(?:de\\s+)?telecomunicaciones|moviles?|inalambricas?"
                    + "|embebid[oa]s?|espacial(?:es)?|distribuidas?|nosql|aplicad[oa]s?|geneticos?"
                    + "|cuantica|nuclear|moderna|atomica|molecular|avanzad[oa]s?|del\\s+estado\\s+solido)\\b.*");

    private static final Set<String> UNCATALOGUED_MODIFIER_FIRST_TOKENS = Set.of(
            "neuronales", "neuronal", "electricas", "electrica", "telecomunicaciones",
            "moviles", "movil", "inalambricas", "inalambrica", "embebidos", "embebidas", "embebido", "embebida",
            "espaciales", "espacial", "distribuidas", "distribuida", "nosql",
            "aplicada", "aplicadas", "aplicado", "aplicados", "geneticos", "genetico",
            "cuantica", "nuclear", "moderna", "atomica", "molecular", "avanzada", "avanzadas", "avanzado", "avanzados");

    private static final Pattern SHORT_NUMERIC_CODE_CONTEXT_BEFORE = Pattern.compile(
            ".*\\b(?:materia|asignatura|codigo|de|tiene|sobre|cursar|aprobar|habilita|aprobada|aprobado|aprobe|en|para|suma|sumar|da|otorga|aporta|vale)$");

    private static final Pattern SHORT_NUMERIC_CODE_BLOCK_AFTER = Pattern.compile(
            "^(?:creditos?|horas?|dias?|semanas?|anos?|meses?|cuatrimestre|enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre|de\\s+(?:enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre))\\b.*");

    /**
     * Resuelve materias del catálogo combinando coincidencia exacta (nombre, nombre corto sin paréntesis,
     * código o alias) y coincidencia fuzzy cuando corresponde o cuando una coincidencia fuzzy cubre un
     * nombre más específico (p. ej. "Física para Infromática" sobre "Física").
     */
    static Map<String, String> resolveSubjects(String normalizedQuery, List<Entry> entries) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || entries == null || entries.isEmpty()) {
            return Map.of();
        }
        String padded = " " + normalizedQuery + " ";
        record MatchSpan(Entry entry, int spanLength, int start, int end, int tokenCount) {}
        List<MatchSpan> matched = new ArrayList<>();

        for (Entry entry : entries) {
            if (entry == null) continue;
            String normName = entry.normName();
            String normCode = entry.normCode();
            int nameIdx = normName.length() >= 4 ? padded.indexOf(" " + normName + " ") : -1;
            if (nameIdx >= 0 && !endsWithLevelSuffix(normName)) {
                String tail = padded.substring(nameIdx + normName.length() + 2);
                if (UNCATALOGUED_TAIL_PATTERN.matcher(tail).matches()) {
                    nameIdx = -1;
                }
            }

            int codeIdx = -1;
            if (normCode.length() >= 4) {
                codeIdx = padded.indexOf(" " + normCode + " ");
            } else if (normCode.matches("^\\d{2}$")) {
                int candidateIdx = padded.indexOf(" " + normCode + " ");
                while (candidateIdx >= 0) {
                    String before = padded.substring(0, candidateIdx).trim();
                    String after = padded.substring(candidateIdx + normCode.length() + 2).trim();
                    if (SHORT_NUMERIC_CODE_CONTEXT_BEFORE.matcher(before).matches()
                            && !SHORT_NUMERIC_CODE_BLOCK_AFTER.matcher(after).matches()) {
                        codeIdx = candidateIdx;
                        break;
                    }
                    candidateIdx = padded.indexOf(" " + normCode + " ", candidateIdx + 1);
                }
            }

            if (nameIdx >= 0) {
                matched.add(new MatchSpan(entry, normName.length(), nameIdx, nameIdx + normName.length() + 1, entry.normTokens().size()));
            } else if (codeIdx >= 0) {
                matched.add(new MatchSpan(entry, normCode.length(), codeIdx, codeIdx + normCode.length() + 1, entry.normTokens().size()));
            }
        }

        Map<String, String> exactOut = new LinkedHashMap<>();
        List<MatchSpan> surviving = new ArrayList<>();
        for (MatchSpan m : matched) {
            String mNormName = m.entry().normName();
            Set<String> mTokens = m.entry().normTokens();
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
                Set<String> otherTokens = other.entry().normTokens();
                return otherNormName.length() > mNormName.length()
                        && !mTokens.isEmpty()
                        && otherTokens.containsAll(mTokens);
            });
            if (!shadowed) {
                exactOut.put(m.entry().code(), m.entry().name());
                surviving.add(m);
            }
        }

        if (exactOut.isEmpty()) {
            return matchFuzzy(normalizedQuery, entries);
        }

        // Si hubo coincidencia exacta de un prefijo corto (p. ej. "Física" o "Redes"), verificar si
        // existe un match fuzzy estrictamente más específico (p. ej. "Física para Infromática", "Redes Conplejas").
        Map<String, String> fuzzyOut = matchFuzzy(normalizedQuery, entries);
        if (!fuzzyOut.isEmpty()) {
            Map<String, Entry> byCode = new LinkedHashMap<>();
            for (Entry e : entries) {
                if (e != null) {
                    byCode.putIfAbsent(e.code(), e);
                }
            }
            Map<String, String> upgraded = new LinkedHashMap<>(exactOut);
            for (MatchSpan s : surviving) {
                Set<String> exactTokens = s.entry().normTokens();
                for (Map.Entry<String, String> f : fuzzyOut.entrySet()) {
                    Entry fEntry = byCode.get(f.getKey());
                    if (fEntry != null && !fEntry.code().equals(s.entry().code())
                            && fEntry.normTokens().size() > exactTokens.size()
                            && fEntry.normTokens().containsAll(exactTokens)) {
                        upgraded.remove(s.entry().code());
                        upgraded.put(f.getKey(), f.getValue());
                    }
                }
            }
            return upgraded;
        }
        return exactOut;
    }

    static Map<String, String> matchFuzzy(String normalizedQuery, List<Entry> entries) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || entries == null || entries.isEmpty()) {
            return Map.of();
        }
        String[] rawTokens = normalizedQuery.split("\\s+");
        List<String> queryTokens = Arrays.stream(rawTokens)
                .filter(t -> !t.isBlank())
                .toList();
        if (queryTokens.isEmpty()) {
            return Map.of();
        }

        record FuzzyHit(Entry entry, int totalDistance, int substantiveCount) {}
        List<FuzzyHit> hits = new ArrayList<>();

        for (Entry entry : entries) {
            if (entry == null || entry.normName().isBlank()) continue;
            List<String> subjTokens = Arrays.stream(entry.normName().split("\\s+"))
                    .filter(t -> !t.isBlank() && !CONNECTOR_TOKENS.contains(t))
                    .toList();
            if (subjTokens.isEmpty()) continue;

            int totalDistance = 0;
            int longMatched = 0;
            boolean usedArabicToRoman = false;
            boolean allMatched = true;
            int prevMatchedQueryIdx = -1;
            int lastMatchedQueryIdx = -1;

            for (int idx = 0; idx < subjTokens.size(); idx++) {
                String sTok = subjTokens.get(idx);
                if (LEVEL_SUFFIX_TOKENS.contains(sTok) || sTok.length() <= 2) {
                    int matchedIdx = -1;
                    if (idx > 0 && LEVEL_SUFFIX_TOKENS.contains(sTok)) {
                        // El sufijo de nivel (ej. "A", "I", "II", "2") debe seguir inmediatamente al token base.
                        int nextIdx = prevMatchedQueryIdx + 1;
                        if (nextIdx < queryTokens.size()) {
                            String qNext = queryTokens.get(nextIdx);
                            if (sTok.equals(qNext)) {
                                matchedIdx = nextIdx;
                            } else if (ROMAN_TO_CANONICAL.containsKey(sTok)
                                    && Objects.equals(ROMAN_TO_CANONICAL.get(sTok), ARABIC_TO_ROMAN_LEVEL.get(qNext))) {
                                matchedIdx = nextIdx;
                                usedArabicToRoman = true;
                            }
                        }
                    } else {
                        matchedIdx = queryTokens.indexOf(sTok);
                    }
                    if (matchedIdx < 0) {
                        allMatched = false;
                        break;
                    }
                    prevMatchedQueryIdx = matchedIdx;
                    lastMatchedQueryIdx = matchedIdx;
                    continue;
                }

                int maxDist = sTok.length() >= 8 ? 2 : (sTok.length() >= 4 ? 1 : 0);
                int best = Integer.MAX_VALUE;
                int bestQIdx = -1;
                for (int qi = 0; qi < queryTokens.size(); qi++) {
                    String qTok = queryTokens.get(qi);
                    if (LEVEL_SUFFIX_TOKENS.contains(qTok) || CONNECTOR_TOKENS.contains(qTok)) continue;
                    if (Math.abs(qTok.length() - sTok.length()) > maxDist) continue;
                    int d = damerauLevenshtein(sTok, qTok, maxDist);
                    if (d <= maxDist && d < best) {
                        best = d;
                        bestQIdx = qi;
                    }
                }
                if (best == Integer.MAX_VALUE) {
                    allMatched = false;
                    break;
                }
                if (sTok.length() >= 5) {
                    longMatched++;
                }
                totalDistance += best;
                prevMatchedQueryIdx = bestQIdx;
                lastMatchedQueryIdx = bestQIdx;
            }

            if (!allMatched || longMatched == 0 || (totalDistance == 0 && !usedArabicToRoman)) {
                continue;
            }
            if (!hasConflictingTailAfterMatch(entry.normName(), queryTokens, lastMatchedQueryIdx)) {
                hits.add(new FuzzyHit(entry, totalDistance, subjTokens.size()));
            }
        }

        if (hits.isEmpty()) {
            return Map.of();
        }
        hits.sort((a, b) -> {
            int cmpDist = Integer.compare(a.totalDistance(), b.totalDistance());
            if (cmpDist != 0) return cmpDist;
            return Integer.compare(b.substantiveCount(), a.substantiveCount());
        });

        int bestDist = hits.get(0).totalDistance();
        List<FuzzyHit> bestHits = hits.stream()
                .filter(h -> h.totalDistance() == bestDist)
                .toList();

        Map<String, String> out = new LinkedHashMap<>();
        for (FuzzyHit hit : bestHits) {
            boolean shadowed = bestHits.stream().anyMatch(other ->
                    other != hit
                            && other.substantiveCount() > hit.substantiveCount()
                            && other.entry().normTokens().containsAll(hit.entry().normTokens()));
            if (!shadowed) {
                out.putIfAbsent(hit.entry().code(), hit.entry().name());
            }
        }
        return out;
    }

    /**
     * Detecta si la consulta menciona un token base del catálogo (exacto o con typo leve) seguido
     * inmediatamente por un nivel o modificador disciplinar inexistente en el catálogo
     * (p. ej. "Fisika II", "Criptografa III", "Algoritmos II", "Redez Neuronales", "Base de Datoz Espaciales").
     */
    static boolean hasUncataloguedModifiedSubject(String normalizedQuery, List<Entry> entries) {
        if (normalizedQuery == null || normalizedQuery.isBlank() || entries == null || entries.isEmpty()) {
            return false;
        }
        List<String> queryTokens = Arrays.stream(normalizedQuery.split("\\s+"))
                .filter(t -> !t.isBlank())
                .toList();
        if (queryTokens.size() < 2) {
            return false;
        }
        for (int i = 0; i < queryTokens.size() - 1; i++) {
            String tok = queryTokens.get(i);
            String next = queryTokens.get(i + 1);
            boolean nextIsLevel = LEVEL_SUFFIX_TOKENS.contains(next)
                    && !(next.matches("\\d+") && i + 2 < queryTokens.size() && queryTokens.get(i + 2).startsWith("cuatrimestre"));
            boolean nextIsModifier = UNCATALOGUED_MODIFIER_FIRST_TOKENS.contains(next)
                    || ("de".equals(next) && i + 2 < queryTokens.size() && "telecomunicaciones".equals(queryTokens.get(i + 2)))
                    || ("del".equals(next) && i + 3 < queryTokens.size() && "estado".equals(queryTokens.get(i + 2)) && "solido".equals(queryTokens.get(i + 3)));
            if (!nextIsLevel && !nextIsModifier) {
                continue;
            }
            if (tok.length() < 4 || CONNECTOR_TOKENS.contains(tok) || LEVEL_SUFFIX_TOKENS.contains(tok)) {
                continue;
            }
            for (Entry entry : entries) {
                if (entry == null || entry.normName().isBlank()) continue;
                String[] parts = entry.normName().split("\\s+");
                String last = parts[parts.length - 1];
                String anchor = LEVEL_SUFFIX_TOKENS.contains(last) && parts.length >= 2
                        ? parts[parts.length - 2]
                        : last;
                if (anchor.length() < 4) continue;
                int maxDist = anchor.length() >= 8 ? 2 : 1;
                if (damerauLevenshtein(anchor, tok, maxDist) <= maxDist) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean endsWithLevelSuffix(String normSubjectName) {
        if (normSubjectName == null || normSubjectName.isBlank()) return false;
        String[] parts = normSubjectName.split("\\s+");
        return parts.length > 0 && LEVEL_SUFFIX_TOKENS.contains(parts[parts.length - 1]);
    }

    private static boolean hasConflictingTailAfterMatch(String normSubjectName,
                                                        List<String> queryTokens,
                                                        int lastMatchedQueryIdx) {
        if (endsWithLevelSuffix(normSubjectName)) {
            return false;
        }
        if (lastMatchedQueryIdx >= 0 && lastMatchedQueryIdx + 1 < queryTokens.size()) {
            String tail = String.join(" ", queryTokens.subList(lastMatchedQueryIdx + 1, queryTokens.size()));
            if (UNCATALOGUED_TAIL_PATTERN.matcher(tail).matches()) {
                return true;
            }
        }
        String[] nameParts = normSubjectName.split("\\s+");
        String anchor = nameParts[nameParts.length - 1];
        if (anchor.length() < 4) return false;
        int maxDist = anchor.length() >= 8 ? 2 : 1;
        for (int i = 0; i < queryTokens.size() - 1; i++) {
            String qTok = queryTokens.get(i);
            if (damerauLevenshtein(anchor, qTok, maxDist) <= maxDist) {
                String tail = String.join(" ", queryTokens.subList(i + 1, queryTokens.size()));
                if (UNCATALOGUED_TAIL_PATTERN.matcher(tail).matches()) {
                    return true;
                }
            }
        }
        return false;
    }

    static String shortNameWithoutParentheses(String rawName) {
        if (rawName == null) return null;
        int parenIdx = rawName.indexOf('(');
        if (parenIdx <= 0) return null;
        String stripped = rawName.substring(0, parenIdx).trim();
        return stripped.isBlank() ? null : stripped;
    }

    /**
     * Alias cortos coloquiales muy usados por estudiantes de FIUBA (ej. "Análisis II", "Análisis 2", "AM2",
     * "Proba", "Orga", "Sistemas Operativos" -> "SO", "Algoritmos", etc.) derivados del nombre oficial.
     */
    static List<String> colloquialAliasesFor(String rawName) {
        if (rawName == null || rawName.isBlank()) return List.of();
        String norm = AcademicReranker.normalize(rawName);
        List<String> out = new ArrayList<>();
        if (norm.startsWith("analisis matematico ")) {
            String suffix = norm.substring("analisis matematico ".length()).trim();
            if (!suffix.isEmpty()) {
                out.add("analisis " + suffix);
                if ("ii".equals(suffix)) {
                    out.add("analisis 2");
                    out.add("am2");
                    out.add("am 2");
                    out.add("am ii");
                } else if ("iii".equals(suffix)) {
                    out.add("analisis 3");
                    out.add("am3");
                    out.add("am 3");
                    out.add("am iii");
                } else if ("a".equals(suffix)) {
                    out.add("am a");
                }
            }
        } else if (norm.equals("probabilidad y estadistica")) {
            out.add("proba");
            out.add("probabilidad");
        } else if (norm.equals("algebra lineal")) {
            out.add("algebra 2");
            out.add("algebra ii");
        } else if (norm.equals("algoritmos y estructuras de datos")) {
            out.add("algo 2");
            out.add("algo ii");
            out.add("aed");
        } else if (norm.equals("fundamentos de programacion")) {
            out.add("algo 1");
            out.add("algo i");
            out.add("fundamentos");
        } else if (norm.equals("teoria de algoritmos")) {
            out.add("tda");
            out.add("algo 3");
            out.add("algo iii");
        } else if (norm.equals("organizacion del computador")) {
            out.add("orga");
        } else if (norm.equals("base de datos")) {
            out.add("bdd");
        }
        return out;
    }

    static int damerauLevenshtein(String a, String b, int maxLimit) {
        if (a.equals(b)) return 0;
        int lenA = a.length();
        int lenB = b.length();
        if (Math.abs(lenA - lenB) > maxLimit) return maxLimit + 1;

        int[][] dp = new int[lenA + 1][lenB + 1];
        for (int i = 0; i <= lenA; i++) dp[i][0] = i;
        for (int j = 0; j <= lenB; j++) dp[0][j] = j;

        for (int i = 1; i <= lenA; i++) {
            int rowMin = Integer.MAX_VALUE;
            for (int j = 1; j <= lenB; j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int val = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    val = Math.min(val, dp[i - 2][j - 2] + cost);
                }
                dp[i][j] = val;
                if (val < rowMin) rowMin = val;
            }
            if (rowMin > maxLimit) return maxLimit + 1;
        }
        return dp[lenA][lenB];
    }

    static String normalizeLower(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
