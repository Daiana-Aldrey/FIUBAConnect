package ar.edu.uba.fiuba.connect.reviews.community;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import static ar.edu.uba.fiuba.connect.reviews.community.GuideModel.*;

public final class GuideMatcher {
    public record Match(String status, Content general, Content chair) {}
    private GuideMatcher() {}
    static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
            .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
    static String chairName(String title) { return title.replaceAll("\\[[^]]*]", "").replaceAll("\\([^)]*\\)", "").trim(); }
    public static Match match(Document document, String code, String courseCode, List<String> professors, CommunityGuideProperties properties) {
        var subjects = subjects(document, code, properties);
        if (subjects.isEmpty()) return new Match("subject_not_found", null, null);
        if (subjects.size() != 1) return new Match("ambiguous_subject", null, null);
        Subject subject = subjects.getFirst();
        String alias = properties.getChairAliases().get(code + ":" + courseCode);
        var candidates = subject.chairs().stream().filter(chair -> alias != null
            ? normalize(chairName(chair.title())).equals(normalize(alias))
            : matchesTeachers(chair.title(), professors)).toList();
        if (candidates.size() > 1) return new Match("ambiguous_chair", subject.general(), null);
        if (candidates.isEmpty()) return new Match(subject.chairs().isEmpty() ? "general_only" : "chair_not_found", subject.general(), null);
        return new Match("matched", subject.general(), candidates.getFirst());
    }
    static List<Subject> subjects(Document document, String code, CommunityGuideProperties properties) {
        String sourceCode = properties.getSubjectAliases().getOrDefault(code, code).toUpperCase(Locale.ROOT);
        return document.subjects().stream().filter(subject -> subject.code().equals(sourceCode)).toList();
    }
    private static boolean matchesTeachers(String heading, List<String> professors) {
        var names = Arrays.stream(chairName(heading).split("[-â€“â€”/&]|(?i)\\s+y\\s+"))
            .map(GuideMatcher::normalize).filter(name -> name.length() >= 2).toList();
        return professors.stream().map(name -> normalize(name.replaceAll("\\([^)]*\\)", "")))
            .anyMatch(teacher -> names.stream().anyMatch(name -> (" " + teacher + " ").contains(" " + name + " ")));
    }
}
