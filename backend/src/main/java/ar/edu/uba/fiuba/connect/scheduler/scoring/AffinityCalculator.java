package ar.edu.uba.fiuba.connect.scheduler.scoring;

import ar.edu.uba.fiuba.connect.scheduler.domain.Day;
import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Shift;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class AffinityCalculator {

    public static double calculateSectionAffinity(Section section, SchedulerPreferences prefs) {
        if (prefs == null || section == null) {
            return 0.0;
        }

        double score = 0.0;
        SchedulerPreferences.PreferenceWeights weights = prefs.weights();

        // Puntuación por Cátedra / Docente
        if (prefs.preferredProfessors() != null && section.professor() != null) {
            String preferredProf = prefs.preferredProfessors().get(section.subjectCode());
            if (preferredProf != null && preferredProf.equalsIgnoreCase(section.professor())) {
                score += weights.professorWeight();
            }
        }

        // Puntuación por Sede
        Campus effectiveCampus = section.effectiveCampus();
        if (prefs.preferredCampus() != null && effectiveCampus == prefs.preferredCampus()) {
            score += weights.campusWeight();
        }

        // Puntuación por Turno (sobre bloques diarios unificados para medir el inicio y fin real de cada cursada)
        if (prefs.preferredShift() != null && section.schedules() != null && !section.schedules().isEmpty()) {
            List<TimeInterval> mergedDailySchedules = mergeDailyIntervals(section.schedules());
            double averageShiftMatch = mergedDailySchedules.stream()
                    .mapToDouble(interval -> calculateShiftMatch(interval, prefs.preferredShift()))
                    .average()
                    .orElse(0.0);

            score += weights.shiftWeight() * averageShiftMatch;
        }

        // Puntuación por Modalidad
        if (prefs.preferredModality() != null && section.modality() == prefs.preferredModality()) {
            score += weights.modalityWeight();
        }

        return score;
    }

    public static List<TimeInterval> mergeDailyIntervals(List<TimeInterval> intervals) {
        if (intervals == null || intervals.isEmpty()) {
            return List.of();
        }

        Map<Day, List<TimeInterval>> byDay = new TreeMap<>();
        for (TimeInterval interval : intervals) {
            if (interval != null && interval.day() != null) {
                byDay.computeIfAbsent(interval.day(), ignored -> new ArrayList<>()).add(interval);
            }
        }

        List<TimeInterval> merged = new ArrayList<>();
        for (Map.Entry<Day, List<TimeInterval>> entry : byDay.entrySet()) {
            List<TimeInterval> dayIntervals = entry.getValue();
            dayIntervals.sort(Comparator.comparingInt(TimeInterval::startTime).thenComparingInt(TimeInterval::endTime));

            int currentStart = dayIntervals.get(0).startTime();
            int currentEnd = dayIntervals.get(0).endTime();

            for (int i = 1; i < dayIntervals.size(); i++) {
                TimeInterval next = dayIntervals.get(i);
                if (currentEnd >= next.startTime()) {
                    currentEnd = Math.max(currentEnd, next.endTime());
                } else {
                    merged.add(new TimeInterval(entry.getKey(), currentStart, currentEnd));
                    currentStart = next.startTime();
                    currentEnd = next.endTime();
                }
            }
            merged.add(new TimeInterval(entry.getKey(), currentStart, currentEnd));
        }

        return merged;
    }

    private static double calculateShiftMatch(TimeInterval interval, Shift preferredShift) {
        if (interval == null || preferredShift == null) {
            return 0.0;
        }

        int startTime = interval.startTime();
        int endTime = interval.endTime();
        int startMinutes = toMinutes(startTime);
        int endMinutes = toMinutes(endTime);
        int shiftStartMinutes = toMinutes(preferredShift.getStartHour());
        int shiftEndMinutes = toMinutes(preferredShift.getEndHour());

        // Coincidencia directa dentro del turno (100% del peso base, priorizando horarios que inician más cerca del comienzo del turno y contenidos en la franja)
        if (preferredShift.containsTime(startTime)) {
            double startOffsetPenalty = ((startMinutes - shiftStartMinutes) / 360.0) * 0.04;
            double overflowPenalty = (Math.max(0, endMinutes - shiftEndMinutes) / 60.0) * 0.08;
            return Math.max(0.5, 1.0 - startOffsetPenalty - overflowPenalty);
        }

        // Si está fuera del turno, se calcula la cercanía en minutos al borde de la franja
        int distanceMinutes;
        if (startMinutes < shiftStartMinutes) {
            distanceMinutes = shiftStartMinutes - startMinutes;
        } else {
            distanceMinutes = startMinutes - shiftEndMinutes;
        }

        // Asignación de puntaje según cercanía temporal con gradiente fino para desempatar a favor del horario más pegado
        if (distanceMinutes <= 60) {
            return 0.7 - (distanceMinutes / 60.0) * 0.05; // Cercanía alta (~70% del peso)
        } else if (distanceMinutes <= 120) {
            return 0.4 - ((distanceMinutes - 60) / 60.0) * 0.05; // Cercanía media (~40% del peso)
        }

        // Fuera de rango (~0% del peso, con micro-desempate por cercanía para descartar alternativas más alejadas como 19:00 vs 16:00)
        return Math.max(0.0, (720.0 - distanceMinutes) / 720.0 * 0.05);
    }

    private static int toMinutes(int hhmm) {
        int hours = hhmm / 100;
        int minutes = hhmm % 100;
        return (hours * 60) + minutes;
    }
}