package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.Day;
import ar.edu.uba.fiuba.connect.scheduler.domain.PlanType;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class BalancedScoring implements ScoringStrategy {

    private static final int MAX_DAILY_HOURS = 6;
    private static final double OVERLOAD_PENALTY_PER_HOUR = 15.0;
    private static final double EXCESS_DAYS_PENALTY = 85.0;

    @Override
    public SchedulePlan calculatePlan(List<Section> sections, SchedulerPreferences preferences) {
        double affinityScore = sections.stream()
                .mapToDouble(sec -> AffinityCalculator.calculateSectionAffinity(sec, preferences))
                .sum();

        int totalWeeklyHours = (int) Math.round(sections.stream()
                .flatMap(sec -> sec.schedules().stream())
                .mapToInt(TimeInterval::getDurationInMinutes)
                .sum() / 60.0);

        // Agrupar horas por día para detectar sobrecarga diaria
        Map<Day, Integer> minutesPerDay = sections.stream()
                .flatMap(sec -> sec.schedules().stream())
                .collect(Collectors.groupingBy(
                        TimeInterval::day,
                        Collectors.summingInt(TimeInterval::getDurationInMinutes)
                ));

        int activeDays = minutesPerDay.size();

        // Penalización por días recargados (> 6 horas en un solo día)
        double overloadPenalty = minutesPerDay.values().stream()
                .mapToDouble(minutes -> Math.max(0, (minutes / 60.0) - MAX_DAILY_HOURS) * OVERLOAD_PENALTY_PER_HOUR)
                .sum();

        // Penalización suave a partir del 4to día
        double daysPenalty = Math.max(0, activeDays - 3) * EXCESS_DAYS_PENALTY;

        double finalScore = affinityScore - overloadPenalty - daysPenalty;

        return new SchedulePlan(sections, finalScore, PlanType.EQUILIBRADO, totalWeeklyHours, activeDays);
    }
}