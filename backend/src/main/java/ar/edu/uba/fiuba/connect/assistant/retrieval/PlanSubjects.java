package ar.edu.uba.fiuba.connect.assistant.retrieval;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Reconoce qué materias del plan se mencionan en una consulta (por nombre, código oficial, alias legacy o typo). */
final class PlanSubjects {

    private PlanSubjects() {}

    record Subject(Long id, String code, String name) {}

    static List<Subject> all(JdbcTemplate jdbc, String career, String plan) {
        return jdbc.query(
                "SELECT id, code, name FROM academic_subjects WHERE career_code = ? AND plan_code = ?",
                (rs, i) -> new Subject(rs.getLong("id"), rs.getString("code"), rs.getString("name")),
                career, plan);
    }

    static Optional<Subject> match(JdbcTemplate jdbc, String career, String plan, String norm) {
        if (norm == null || norm.isBlank()) {
            return Optional.empty();
        }
        List<Subject> subjects = all(jdbc, career, plan);
        if (subjects.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Subject> byCode = new LinkedHashMap<>();
        List<SubjectFuzzyMatcher.Entry> entries = new ArrayList<>();
        for (Subject s : subjects) {
            byCode.put(s.code(), s);
            addEntry(entries, s.code(), s.name(), s.code());
            String shortName = SubjectFuzzyMatcher.shortNameWithoutParentheses(s.name());
            if (shortName != null) {
                addEntry(entries, s.code(), s.name(), shortName, s.code());
            }
            for (String alias : SubjectFuzzyMatcher.colloquialAliasesFor(s.name())) {
                addEntry(entries, s.code(), s.name(), alias, s.code());
            }
        }

        try {
            jdbc.query(
                    "SELECT fsc.code AS alias_code, fsc.forum_subject_code AS canonical_code "
                            + "FROM forum_subject_codes fsc",
                    (rs, i) -> {
                        String aliasCode = rs.getString("alias_code");
                        String canonical = rs.getString("canonical_code");
                        Subject subj = canonical != null ? byCode.get(canonical) : null;
                        if (subj != null && aliasCode != null && !aliasCode.equalsIgnoreCase(canonical)) {
                            addEntry(entries, subj.code(), subj.name(), subj.name(), aliasCode);
                        }
                        return null;
                    });
        } catch (Exception ignored) {
        }

        Map<String, String> resolved = SubjectFuzzyMatcher.resolveSubjects(norm, entries);
        if (resolved.isEmpty() && SubjectFuzzyMatcher.hasUncataloguedModifiedSubject(norm, entries)) {
            return Optional.empty();
        }
        if (resolved.size() == 1) {
            String code = resolved.keySet().iterator().next();
            return Optional.ofNullable(byCode.get(code));
        }
        return Optional.empty();
    }

    private static void addEntry(List<SubjectFuzzyMatcher.Entry> entries, String code, String displayName, String rawCode) {
        addEntry(entries, code, displayName, displayName, rawCode);
    }

    private static void addEntry(List<SubjectFuzzyMatcher.Entry> entries, String code, String displayName, String matchName, String rawCode) {
        String key = AcademicReranker.normalize(matchName);
        if (key.isBlank()) return;
        Set<String> tokens = Set.copyOf(Arrays.asList(key.split("\\s+")));
        entries.add(new SubjectFuzzyMatcher.Entry(code, displayName, key, AcademicReranker.normalize(rawCode), tokens));
    }
}
