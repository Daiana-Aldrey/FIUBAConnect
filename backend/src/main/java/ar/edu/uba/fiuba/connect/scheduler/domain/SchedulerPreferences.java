package ar.edu.uba.fiuba.connect.scheduler.domain;

import ar.edu.uba.fiuba.connect.user.domain.Campus;
import java.util.List;
import java.util.Map;

public record SchedulerPreferences(
    List<TimeInterval> blockedIntervals,
    Campus preferredCampus,
    Modality preferredModality,
    // codigoMateria -> nombreDocente
    Map<String, String> preferredProfessors, 
    PlanType selectedPlanType,
    int targetSubjectCount,
    PreferenceWeights weights
) {
    public record PreferenceWeights(
        double professorWeight,
        double campusWeight,
        double modalityWeight
    ) {
        public static PreferenceWeights defaultConfig() {
            return new PreferenceWeights(100.0, 30.0, 20.0);
        }
    }

    public SchedulerPreferences {
        if (weights == null) {
            weights = PreferenceWeights.defaultConfig();
        }
        if (targetSubjectCount <= 0) {
            // Si no elije cantidad de materias se arma el plan para 3
            targetSubjectCount = 3; 
        }
    }
}