package ar.edu.uba.fiuba.connect.scheduler.domain;

public record TimeInterval(
    Day day,
    int startTime, // Formato 24h ej: 800 (08:00), 1600 (16:00)
    int endTime    // Formato 24h ej: 1200 (12:00), 1800 (18:00)
) {
    public int getDurationInMinutes() {
        int startMinutes = (startTime / 100) * 60 + (startTime % 100);
        int endMinutes = (endTime / 100) * 60 + (endTime % 100);
        return endMinutes - startMinutes;
    }

    public int getDurationInHours() {
        return (int) Math.round(getDurationInMinutes() / 60.0);
    }
}