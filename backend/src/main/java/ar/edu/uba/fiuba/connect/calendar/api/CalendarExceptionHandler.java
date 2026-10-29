package ar.edu.uba.fiuba.connect.calendar.api;

import ar.edu.uba.fiuba.connect.calendar.application.CalendarException;
import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestControllerAdvice
public class CalendarExceptionHandler {
    @ExceptionHandler(CalendarException.class)
    public ResponseEntity<ProfileDtos.ValidationErrors> handle(CalendarException exception) {
        return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(
                List.of(new ProfileDtos.ValidationError(exception.getField(), exception.getMessage()))));
    }
}
