package ar.edu.uba.fiuba.connect.calendar.api;

import jakarta.validation.constraints.*;
import java.time.LocalDate;

public final class CalendarDtos {
    private CalendarDtos() {}

    public record AcademicEventRequest(
            @NotBlank @Size(max = 200) String title,
            @NotBlank String description,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotBlank @Size(max = 50) String category) {}

    public record AgendaRequest(
            Long academicEventId,
            @Size(max = 200) String title,
            String description,
            LocalDate startDate,
            LocalDate endDate,
            @Size(max = 50) String category,
            @Size(max = 20) String color) {}

    public record EventResponse(Long id, String title, String description, LocalDate startDate,
                                LocalDate endDate, String category, String color,
                                Long academicEventId) {}
}
