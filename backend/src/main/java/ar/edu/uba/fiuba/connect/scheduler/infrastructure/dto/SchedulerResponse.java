package ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;
import ar.edu.uba.fiuba.connect.scheduler.scoring.AffinityCalculator;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public record SchedulerResponse(
        List<SchedulePlan> plans,
        int totalOptionsFound
) {
    public static SchedulerResponse from(List<SchedulePlan> allPlans, int limit) {
        if (allPlans == null || allPlans.isEmpty() || limit <= 0) {
            return new SchedulerResponse(List.of(), allPlans == null ? 0 : allPlans.size());
        }

        List<SchedulePlan> selected = new ArrayList<>();
        List<SchedulePlan> duplicates = new ArrayList<>();
        Set<String> seenSignatures = new HashSet<>();

        for (SchedulePlan plan : allPlans) {
            String signature = buildScheduleSignature(plan);
            if (seenSignatures.add(signature)) {
                selected.add(plan);
                if (selected.size() == limit) {
                    break;
                }
            } else {
                duplicates.add(plan);
            }
        }

        for (SchedulePlan duplicate : duplicates) {
            if (selected.size() >= limit) {
                break;
            }
            selected.add(duplicate);
        }

        return new SchedulerResponse(selected, allPlans.size());
    }

    private static String buildScheduleSignature(SchedulePlan plan) {
        if (plan == null || plan.sections() == null) {
            return "";
        }
        return plan.sections().stream()
                .sorted(Comparator.comparing(Section::subjectCode, Comparator.nullsLast(String::compareTo)))
                .map(section -> {
                    String intervals = AffinityCalculator.mergeDailyIntervals(section.schedules()).stream()
                            .map(TimeInterval::toString)
                            .collect(Collectors.joining(","));
                    return section.subjectCode() + ":" + intervals;
                })
                .collect(Collectors.joining("|"));
    }
}