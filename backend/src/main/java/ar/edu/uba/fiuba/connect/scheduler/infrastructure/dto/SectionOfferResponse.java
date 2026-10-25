package ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto;

import ar.edu.uba.fiuba.connect.scheduler.domain.Day;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.user.domain.Campus;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public record SectionOfferResponse(
        String id,
        String subjectCode,
        String subjectName,
        String sectionCode,
        String professor,
        Campus campus,
        Modality modality,
        String scheduleSummary,
        List<ScheduleResponse> schedules,
        String colorCode
) {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    public static SectionOfferResponse from(
            SectionEntity section,
            List<SectionScheduleEntity> schedules) {
        List<ScheduleResponse> scheduleResponses = schedules.stream()
                .map(ScheduleResponse::from)
                .toList();
        String summary = scheduleResponses.stream()
                .map(schedule -> schedule.dayOfWeek() + " " + schedule.startTime() + "–" + schedule.endTime())
                .reduce((left, right) -> left + " · " + right)
                .orElse("Horario a confirmar");

        return new SectionOfferResponse(
                section.getId().toString(),
                section.getSubject().getCode(),
                section.getSubject().getName(),
                section.getCourseCode(),
                visibleProfessors(section.getProfessors(), section.getCourseCode()),
                section.getCampus(),
                Modality.valueOf(section.getModality()),
                summary,
                scheduleResponses,
                colorFor(section.getSubject().getCode())
        );
    }

    private static String colorFor(String subjectCode) {
        String[] colors = { "violet", "blue", "green", "orange" };
        return colors[Math.floorMod(subjectCode.hashCode(), colors.length)];
    }

        private static String visibleProfessors(List<String> professors, String courseCode) {
                String visible = professors.stream()
                                .filter(SectionOfferResponse::hasVisibleRank)
                                .collect(Collectors.joining(", "));
                return visible.isEmpty() ? "Curso " + courseCode : visible;
        }

        private static boolean hasVisibleRank(String professor) {
                String normalized = Normalizer.normalize(professor, Normalizer.Form.NFD)
                                .replaceAll("\\p{M}", "")
                                .toLowerCase(Locale.ROOT);
                return normalized.contains("profesor/a adjunto/a")
                                || normalized.contains("jefe/a trabajos practicos");
        }

        private static String dayNameInSpanish(DayOfWeek day) {
                return switch (day) {
                        case MONDAY -> "Lunes";
                        case TUESDAY -> "Martes";
                        case WEDNESDAY -> "Miércoles";
                        case THURSDAY -> "Jueves";
                        case FRIDAY -> "Viernes";
                        case SATURDAY -> "Sábado";
                        case SUNDAY -> "Domingo";
                };
        }

    public record ScheduleResponse(
            Day day,
            String dayOfWeek,
            String startTime,
            String endTime,
            String classType
    ) {
        private static ScheduleResponse from(SectionScheduleEntity schedule) {
            DayOfWeek dayOfWeek = schedule.getDayOfWeek();
            Day day = switch (dayOfWeek) {
                case MONDAY -> Day.LUN;
                case TUESDAY -> Day.MAR;
                case WEDNESDAY -> Day.MIE;
                case THURSDAY -> Day.JUE;
                case FRIDAY -> Day.VIE;
                case SATURDAY -> Day.SAB;
                case SUNDAY -> throw new IllegalArgumentException("Domingo no está soportado por el planificador.");
            };
            return new ScheduleResponse(
                    day,
                    dayNameInSpanish(dayOfWeek),
                    schedule.getStartTime().format(TIME_FORMAT),
                    schedule.getEndTime().format(TIME_FORMAT),
                    schedule.getClassType()
            );
        }
    }
}