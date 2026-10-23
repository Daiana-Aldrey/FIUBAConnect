package ar.edu.uba.fiuba.connect.calendar.application;

public class CalendarException extends RuntimeException {
    private final String field;
    public CalendarException(String field, String message) { super(message); this.field = field; }
    public String getField() { return field; }
}
