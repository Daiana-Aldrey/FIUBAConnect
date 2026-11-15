package ar.edu.uba.fiuba.connect.library.application;

import ar.edu.uba.fiuba.connect.user.api.ProfileDtos;

import java.util.List;

public class LibraryValidationException extends RuntimeException {
    private final List<ProfileDtos.ValidationError> errors;

    public LibraryValidationException(List<ProfileDtos.ValidationError> errors) {
        super("Datos inválidos");
        this.errors = List.copyOf(errors);
    }

    public LibraryValidationException(String field, String message) {
        this(List.of(new ProfileDtos.ValidationError(field, message)));
    }

    public List<ProfileDtos.ValidationError> getErrors() { return errors; }
}
