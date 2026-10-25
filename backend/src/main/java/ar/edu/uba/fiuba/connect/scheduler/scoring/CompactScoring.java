package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;

import java.util.List;

public class CompactScoring implements ScoringStrategy {

    private static final int IDEAL_MAX_DAYS = 3;
    private static final double EXTRA_DAY_PENALTY = 50.0;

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

        // Penalizamos solo a partir del 4to día
        int extraDays = Math.max(0, activeDays - IDEAL_MAX_DAYS);
        double finalScore = affinityScore - (extraDays * EXTRA_DAY_PENALTY);

        return new SchedulePlan(sections, finalScore, PlanType.COMPACTO, totalWeeklyHours, activeDays);
    }
}