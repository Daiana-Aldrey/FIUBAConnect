package ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;

import java.util.List;

public record SchedulerRequest(
        List<Section> availableSections,
        SchedulerPreferences preferences
) {}