package ar.edu.uba.fiuba.connect.user.api;

import ar.edu.uba.fiuba.connect.user.application.ProfileValidationException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.ArrayList;
import java.util.List;



// Manejador de excepciones para el perfil de usuario
@RestControllerAdvice
public class ProfileExceptionHandler {
    // Maneja las excepciones de validación de argumentos de método
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProfileDtos.ValidationErrors> handleInvalidRequest(MethodArgumentNotValidException exception) {
        List<ProfileDtos.ValidationError> errors = new ArrayList<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> errors.add(new ProfileDtos.ValidationError(
                        error.getField(), error.getDefaultMessage())));
        return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(errors));
    }
    // Maneja las excepciones de validación de perfil
    @ExceptionHandler(ProfileValidationException.class)
    public ResponseEntity<ProfileDtos.ValidationErrors> handleInvalidProfile(ProfileValidationException exception) {
        return ResponseEntity.badRequest().body(new ProfileDtos.ValidationErrors(List.of(
                new ProfileDtos.ValidationError(exception.getField(), exception.getMessage()))));
    }
}
