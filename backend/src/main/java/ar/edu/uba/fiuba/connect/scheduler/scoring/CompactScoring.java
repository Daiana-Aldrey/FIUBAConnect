package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;

import java.util.List;

public class CompactScoring implements ScoringStrategy {

    private static final double EXTRA_DAY_PENALTY = 140.0;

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

        // Penaliza activamente a partir del 2do día para forzar la concentración de materias
        int extraDays = Math.max(0, activeDays - 1);
        double finalScore = affinityScore - (extraDays * EXTRA_DAY_PENALTY);

        return new SchedulePlan(sections, finalScore, PlanType.COMPACTO, totalWeeklyHours, activeDays);
    }
}