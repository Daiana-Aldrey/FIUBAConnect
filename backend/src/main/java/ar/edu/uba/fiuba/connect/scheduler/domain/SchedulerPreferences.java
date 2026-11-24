package ar.edu.uba.fiuba.connect.scheduler.domain;

import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Shift;
import java.util.List;
import java.util.Map;

public record SchedulerPreferences(
    List<TimeInterval> blockedIntervals,
    Campus preferredCampus,
    Shift preferredShift,
    Modality preferredModality,
    Map<String, String> preferredProfessors,
    PlanType selectedPlanType,
    int targetSubjectCount,
    PreferenceWeights weights,
    List<String> requiredSubjectCodes
) {
    public record PreferenceWeights(
        double professorWeight,
        double campusWeight,
        double shiftWeight,
        double modalityWeight
    ) {
        public static PreferenceWeights defaultConfig() {
            return new PreferenceWeights(500.0, 30.0, 60.0, 20.0);
        }
    }

    public SchedulerPreferences(
        List<TimeInterval> blockedIntervals,
        Campus preferredCampus,
        Shift preferredShift,
        Modality preferredModality,
        Map<String, String> preferredProfessors,
        PlanType selectedPlanType,
        int targetSubjectCount,
        PreferenceWeights weights
    ) {
        this(
            blockedIntervals,
            preferredCampus,
            preferredShift,
            preferredModality,
            preferredProfessors,
            selectedPlanType,
            targetSubjectCount,
            weights,
            List.of()
        );
    }

    public SchedulerPreferences(
        List<TimeInterval> blockedIntervals,
        Campus preferredCampus,
        Modality preferredModality,
        Map<String, String> preferredProfessors,
        PlanType selectedPlanType,
        int targetSubjectCount,
        PreferenceWeights weights
    ) {
        this(
            blockedIntervals,
            preferredCampus,
            null,
            preferredModality,
            preferredProfessors,
            selectedPlanType,
            targetSubjectCount,
            weights
        );
    }

    public SchedulerPreferences {
        if (weights == null) {
            weights = PreferenceWeights.defaultConfig();
        }
        if (targetSubjectCount < 0) {
            targetSubjectCount = 0;
        }
        requiredSubjectCodes = requiredSubjectCodes == null
            ? List.of()
            : requiredSubjectCodes.stream().filter(code -> code != null && !code.isBlank()).distinct().toList();
    }
}