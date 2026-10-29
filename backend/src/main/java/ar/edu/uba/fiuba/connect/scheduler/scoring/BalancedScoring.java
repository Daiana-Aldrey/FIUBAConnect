package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;

import java.util.List;

public class BalancedScoring implements ScoringStrategy {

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

        // Penalización suave solo si supera los 4 días a la semana
        double daysPenalty = Math.max(0, activeDays - 4) * 20.0;
        double finalScore = affinityScore - daysPenalty;

        return new SchedulePlan(sections, finalScore, PlanType.EQUILIBRADO, totalWeeklyHours, activeDays);
    }
}