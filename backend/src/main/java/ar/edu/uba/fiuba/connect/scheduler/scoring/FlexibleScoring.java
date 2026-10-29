package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;

import java.util.List;

public class FlexibleScoring implements ScoringStrategy {

    @Override
    public SchedulePlan calculatePlan(List<Section> sections, SchedulerPreferences preferences) {
        double affinityScore = sections.stream()
                .mapToDouble(sec -> AffinityCalculator.calculateSectionAffinity(sec, preferences))
                .sum();

        int totalWeeklyHours = (int) Math.round(sections.stream()
                .flatMap(sec -> sec.schedules().stream())
                .mapToInt(TimeInterval::getDurationInMinutes)
                .sum() / 60.0);

        int activeDays = (int) sections.stream()
                .flatMap(sec -> sec.schedules().stream())
                .map(TimeInterval::day)
                .distinct()
                .count();

        // No hay penalizaciones
        return new SchedulePlan(sections, affinityScore, PlanType.FLEXIBLE, totalWeeklyHours, activeDays);
    }
}