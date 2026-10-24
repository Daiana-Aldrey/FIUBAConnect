package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;

public class AffinityCalculator {

    public static double calculateSectionAffinity(Section section, SchedulerPreferences prefs) {
        if (prefs == null) {
            return 0.0;
        }

        double score = 0.0;
        SchedulerPreferences.PreferenceWeights weights = prefs.weights();

        // Puntuación por Cátedra
        if (prefs.preferredProfessors() != null && section.professor() != null) {
            String preferredProf = prefs.preferredProfessors().get(section.subjectCode());
            if (preferredProf != null && preferredProf.equalsIgnoreCase(section.professor())) {
                score += weights.professorWeight();
            }
        }

        // Puntuación por Sede
        if (prefs.preferredCampus() != null && section.campus() == prefs.preferredCampus()) {
            score += weights.campusWeight();
        }

        // Puntuación por Modalidad
        if (prefs.preferredModality() != null && section.modality() == prefs.preferredModality()) {
            score += weights.modalityWeight();
        }

        return score;
    }
}