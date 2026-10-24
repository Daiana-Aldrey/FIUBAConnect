package ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser;

import ar.edu.uba.fiuba.connect.scheduler.domain.Modality;
import ar.edu.uba.fiuba.connect.user.domain.Campus;

import java.util.List;

public record ParsedSectionDto(
        String subjectCode,
        String subjectName,
        String courseCode,
        String professors,
        Integer capacity,
        Campus campus,
        Modality modality,
        List<ParsedScheduleDto> schedules
) {}