package ar.edu.uba.fiuba.connect.calendar.api;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class CalendarDtos {
    private CalendarDtos() {}

    public record AcademicEventRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 300, message = "La descripción no puede superar los 300 caracteres.") String description,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            LocalTime startTime,
            LocalTime endTime,
            @NotBlank @Size(max = 50) String category,
            @NotBlank @Size(max = 200) String location) {}

    public record AgendaRequest(
            Long academicEventId,
            @Size(max = 200) String title,
            String description,
            LocalDate startDate,
            LocalDate endDate,
            LocalTime startTime,
            LocalTime endTime,
            @Size(max = 50) String category,
            @Size(max = 20) String color) {}

    public record EventResponse(Long id, String title, String description, LocalDate startDate,
                                LocalDate endDate, LocalTime startTime, LocalTime endTime,
                                String category, String color,
                                Long academicEventId, String location) {}

    /** Reemplazo completo de los bloques de cursada que genera el Planificador. */
    public record SchedulePlanRequest(
            @NotNull @Size(max = 600, message = "El plan no puede tener más de 600 bloques") List<AgendaRequest> events) {}
}
