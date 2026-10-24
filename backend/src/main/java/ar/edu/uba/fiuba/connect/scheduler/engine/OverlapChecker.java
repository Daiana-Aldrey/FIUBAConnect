package ar.edu.uba.fiuba.connect.scheduler.engine;

import ar.edu.uba.fiuba.connect.scheduler.domain.Section;
import ar.edu.uba.fiuba.connect.scheduler.domain.TimeInterval;

import java.util.List;

public class OverlapChecker {

    
    // Determina si dos intervalos de tiempo se solapan
    public static boolean doIntervalsOverlap(TimeInterval a, TimeInterval b) {
        if (a.day() != b.day()) {
            return false;
        }
        return a.startTime() < b.endTime() && a.endTime() > b.startTime();
    }

    // Verifica si una comisión se pisa con algún intervalo bloqueado por el usuario
    public static boolean conflictsWithBlockedIntervals(Section section, List<TimeInterval> blockedIntervals) {
        if (blockedIntervals == null || blockedIntervals.isEmpty()) {
            return false;
        }

        for (TimeInterval sectionSchedule : section.schedules()) {
            for (TimeInterval blocked : blockedIntervals) {
                if (doIntervalsOverlap(sectionSchedule, blocked)) {
                    return true;
                }
            }
        }
        return false;
    }

    // Verifica si una nueva comisión se solapa con las comisiones que ya fueron agregadas
    public static boolean conflictsWithCurrentSchedule(Section newSection, List<Section> currentSchedule) {
        for (TimeInterval newSched : newSection.schedules()) {
            for (Section existingSection : currentSchedule) {
                for (TimeInterval existingSched : existingSection.schedules()) {
                    if (doIntervalsOverlap(newSched, existingSched)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}