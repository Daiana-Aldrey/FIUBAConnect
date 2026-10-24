package ar.edu.uba.fiuba.connect.scheduler.infrastructure.parser;

import java.time.DayOfWeek;

import java.time.LocalTime;

public record ParsedScheduleDto(
        DayOfWeek day,
        LocalTime startTime,
        LocalTime endTime,
        String classType
) {}