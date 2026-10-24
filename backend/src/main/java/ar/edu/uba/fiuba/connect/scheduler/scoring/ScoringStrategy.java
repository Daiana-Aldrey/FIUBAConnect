package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;

import java.util.List;

public interface ScoringStrategy {
    SchedulePlan calculatePlan(List<Section> sections, SchedulerPreferences preferences);
}