package ar.edu.uba.fiuba.connect.user.application;

public class ProfileValidationException extends RuntimeException {

    private final String field;

    public ProfileValidationException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String getField() {
        return field;
    }
}
