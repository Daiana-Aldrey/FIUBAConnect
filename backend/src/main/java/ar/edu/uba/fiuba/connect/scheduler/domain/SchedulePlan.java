package ar.edu.uba.fiuba.connect.scheduler.domain;

import java.util.List;

public record SchedulePlan(
    List<Section> sections,
    double score,
    PlanType planType,
    int totalWeeklyHours,
    int totalDays
) {}