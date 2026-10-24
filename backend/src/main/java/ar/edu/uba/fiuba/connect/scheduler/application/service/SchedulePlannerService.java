package ar.edu.uba.fiuba.connect.scheduler.application;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.engine.IntervalSchedulerEngine;
import ar.edu.uba.fiuba.connect.scheduler.scoring.BalancedScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.CompactScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.FlexibleScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.ScoringStrategy;

import java.util.List;

public class SchedulePlannerService {

    private final IntervalSchedulerEngine engine;

    public SchedulePlannerService() {
        this.engine = new IntervalSchedulerEngine();
    }

    public SchedulePlannerService(IntervalSchedulerEngine engine) {
        this.engine = engine;
    }

    // Crea el la alternativa de cursada
    public List<SchedulePlan> generatePlans(List<Section> availableSections, SchedulerPreferences preferences) {
        if (availableSections == null || availableSections.isEmpty()) {
            return List.of();
        }

        if (preferences == null) {
            throw new IllegalArgumentException("Las preferencias del planificador no pueden ser nulas.");
        }

        ScoringStrategy strategy = switch (preferences.selectedPlanType()) {
            case COMPACTO -> new CompactScoring();
            case FLEXIBLE -> new FlexibleScoring();
            case EQUILIBRADO -> new BalancedScoring();
        };

        return engine.generatePlans(availableSections, preferences, strategy);
    }
}