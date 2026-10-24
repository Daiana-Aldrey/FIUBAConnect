package ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;

import java.util.List;

public record SchedulerResponse(
        List<SchedulePlan> plans,
        int totalOptionsFound
) {
    public static SchedulerResponse from(List<SchedulePlan> plans) {
        return new SchedulerResponse(plans, plans.size());
    }
}