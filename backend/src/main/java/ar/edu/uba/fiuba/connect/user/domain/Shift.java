package ar.edu.uba.fiuba.connect.user.domain;

public enum Shift {
    MANANA(700, 1300),
    TARDE(1300, 1800),
    NOCHE(1800, 2300);

    private final int startHour;
    private final int endHour;

    Shift(int startHour, int endHour) {
        this.startHour = startHour;
        this.endHour = endHour;
    }

    public int getStartHour() {
        return startHour;
    }

    public int getEndHour() {
        return endHour;
    }

    public boolean containsTime(int time) {
        return time >= startHour && time < endHour;
    }
}