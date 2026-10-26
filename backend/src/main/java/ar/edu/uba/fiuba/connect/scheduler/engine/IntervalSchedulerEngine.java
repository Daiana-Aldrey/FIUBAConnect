package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.scoring.ScoringStrategy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class IntervalSchedulerEngine {

    // Genera todos los planes de horario válidos ordenados por puntaje (de mayor a menor)
    public List<SchedulePlan> generatePlans(
            List<Section> availableSections,
            SchedulerPreferences preferences,
            ScoringStrategy scoringStrategy
    ) {
        // Agrupa las comisiones por código de materia
        Map<String, List<Section>> sectionsBySubject = availableSections.stream()
                .collect(Collectors.groupingBy(Section::subjectCode));

        List<String> subjectCodes = new ArrayList<>(sectionsBySubject.keySet());
        List<SchedulePlan> validPlans = new ArrayList<>();
        List<Section> currentSchedule = new ArrayList<>();

        // Target de materias configurado por el usuario
        int targetCount = Math.min(preferences.targetSubjectCount(), subjectCodes.size());
        if (targetCount <= 0) {
            return List.of();
        }

        backtrack(
                0,
                subjectCodes,
                sectionsBySubject,
                currentSchedule,
                validPlans,
                preferences,
                scoringStrategy,
                targetCount
        );

        // Ordena planes resultantes por mayor score
        validPlans.sort((p1, p2) -> Double.compare(p2.score(), p1.score()));

        return validPlans;
    }

    private void backtrack(
            int subjectIndex,
            List<String> subjectCodes,
            Map<String, List<Section>> sectionsBySubject,
            List<Section> currentSchedule,
            List<SchedulePlan> validPlans,
            SchedulerPreferences preferences,
            ScoringStrategy scoringStrategy,
            int targetCount
    ) {
        // Caso base: alcanzamos la cantidad de materias solicitada por el usuario
        if (currentSchedule.size() == targetCount) {
            SchedulePlan plan = scoringStrategy.calculatePlan(new ArrayList<>(currentSchedule), preferences);
            validPlans.add(plan);
            return;
        }

        // Si las materias restantes no alcanzan para completar el target, podar rama
        if (subjectIndex >= subjectCodes.size()) {
            return;
        }

        String currentSubject = subjectCodes.get(subjectIndex);
        List<Section> sectionsForSubject = sectionsBySubject.getOrDefault(currentSubject, List.of());

        // Opcion A: Intentar agregar una catedra de la materia actual
        for (Section section : sectionsForSubject) {
            // PODA 1: Verificar si queda en franjas prohibidas por el usuario
            if (OverlapChecker.conflictsWithBlockedIntervals(section, preferences.blockedIntervals())) {
                continue;
            }

            // PODA 2: Verificar si se solapa con comisiones ya agregadas al plan actual
            if (OverlapChecker.conflictsWithCurrentSchedule(section, currentSchedule)) {
                continue;
            }

            // Avanzar en la rama agregando la comisión
            currentSchedule.add(section);
            backtrack(
                    subjectIndex + 1,
                    subjectCodes,
                    sectionsBySubject,
                    currentSchedule,
                    validPlans,
                    preferences,
                    scoringStrategy,
                    targetCount
            );
            // Backtrack: desarmar selección para probar la siguiente comisión
            currentSchedule.remove(currentSchedule.size() - 1);
        }

        // Opción B: Saltear la materia actual (en caso de que el target permita no incluirla)
        int remainingSubjects = subjectCodes.size() - (subjectIndex + 1);
        if (currentSchedule.size() + remainingSubjects >= targetCount) {
            backtrack(
                    subjectIndex + 1,
                    subjectCodes,
                    sectionsBySubject,
                    currentSchedule,
                    validPlans,
                    preferences,
                    scoringStrategy,
                    targetCount
            );
        }
    }
}