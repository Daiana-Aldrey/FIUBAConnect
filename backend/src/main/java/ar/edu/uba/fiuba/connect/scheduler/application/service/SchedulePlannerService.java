package ar.edu.uba.fiuba.connect.scheduler.application.service;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.engine.IntervalSchedulerEngine;
import ar.edu.uba.fiuba.connect.scheduler.scoring.BalancedScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.CompactScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.FlexibleScoring;
import ar.edu.uba.fiuba.connect.scheduler.scoring.ScoringStrategy;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class SchedulePlannerService {

    private final IntervalSchedulerEngine engine = new IntervalSchedulerEngine();

    // Crea las alternativas de cursada
    public List<SchedulePlan> generatePlans(List<Section> availableSections, SchedulerPreferences preferences) {
        if (availableSections == null || availableSections.isEmpty()) {
            return List.of();
        }

        if (preferences == null) {
            throw new IllegalArgumentException("Las preferencias del planificador no pueden ser nulas.");
        }

        return engine.generatePlans(availableSections, preferences, strategyFor(preferences));
    }

    /** Genera hasta {@code limit} alternativas óptimas con horarios distintos. */
    public IntervalSchedulerEngine.TopPlansResult generateTopPlans(
            List<Section> availableSections,
            SchedulerPreferences preferences,
            int limit) {
        if (availableSections == null || availableSections.isEmpty() || limit <= 0) {
            return new IntervalSchedulerEngine.TopPlansResult(List.of(), 0);
        }

        if (preferences == null) {
            throw new IllegalArgumentException("Las preferencias del planificador no pueden ser nulas.");
        }

        return engine.generateTopPlans(availableSections, preferences, strategyFor(preferences), limit);
    }

    private static ScoringStrategy strategyFor(SchedulerPreferences preferences) {
        return switch (preferences.selectedPlanType()) {
            case COMPACTO -> new CompactScoring();
            case FLEXIBLE -> new FlexibleScoring();
            case EQUILIBRADO -> new BalancedScoring();
        };
    }
}