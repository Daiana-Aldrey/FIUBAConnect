package ar.edu.uba.fiuba.connect.academic.domain;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class AcademicProgress {
    private AcademicProgress() {}

    public record Subject(String code, String name, List<String> requiredCodes) {}
    public record Prerequisite(String code, String name, boolean approved) {}
    public record Status(String code, String name, boolean approved,
                         boolean eligible, List<Prerequisite> prerequisites) {}

    public static List<Status> calculate(List<Subject> subjects, Set<String> approvedCodes) {
        Map<String, String> names = subjects.stream()
                .collect(Collectors.toMap(Subject::code, Subject::name));

        return subjects.stream().map(subject -> {
            boolean approved = approvedCodes.contains(subject.code());

            List<Prerequisite> requirements = subject.requiredCodes().stream()
                    .map(code -> new Prerequisite(
                            code, names.getOrDefault(code, code),
                            approvedCodes.contains(code)))
                    .toList();

            boolean eligible = !approved &&
                    requirements.stream().allMatch(Prerequisite::approved);

            return new Status(subject.code(), subject.name(),
                    approved, eligible, requirements);
        }).toList();
    }
}
