package ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto;

import ar.edu.uba.fiuba.connect.scheduler.domain.Day;
import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionScheduleEntity;
import ar.edu.uba.fiuba.connect.user.domain.Campus;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.util.List;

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
                String.join(", ", section.getProfessors()),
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
                    dayOfWeek.name(),
                    schedule.getStartTime().format(TIME_FORMAT),
                    schedule.getEndTime().format(TIME_FORMAT),
                    schedule.getClassType()
            );
        }
    }
}