package ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser;

import java.util.List;

public record ParsedSectionDto(
        String subjectCode,
        String subjectName,
        String courseCode,
        String professors,
        Integer capacity,
        List<ParsedScheduleDto> schedules
) {}