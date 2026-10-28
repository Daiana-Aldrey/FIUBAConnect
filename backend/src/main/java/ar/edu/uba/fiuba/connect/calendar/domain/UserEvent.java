package ar.edu.uba.fiuba.connect.calendar.domain;

import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "user_events")
public class UserEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "academic_event_id")
    private AcademicEvent academicEvent;
    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, columnDefinition = "TEXT") private String description;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    // Sin horas, el evento dura todo el día
    @Column(name = "start_time") private LocalTime startTime;
    @Column(name = "end_time") private LocalTime endTime;
    @Column(nullable = false, length = 50) private String category;
    @Column(nullable = false, length = 20) private String color;
    @Column(name = "created_at", nullable = false, updatable = false) private OffsetDateTime createdAt;

    protected UserEvent() {}

    public static UserEvent create(User user, AcademicEvent academicEvent, String title,
                                         String description, LocalDate startDate, LocalDate endDate,
                                         LocalTime startTime, LocalTime endTime,
                                         String category, String color) {
        UserEvent event = new UserEvent();
        event.user = user;
        event.academicEvent = academicEvent;
        event.title = title;
        event.description = description;
        event.startDate = startDate;
        event.endDate = endDate;
        event.startTime = startTime;
        event.endTime = endTime;
        event.category = category;
        event.color = color;
        event.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return event;
    }

    public void update(String title, String description, LocalDate startDate, LocalDate endDate,
                       LocalTime startTime, LocalTime endTime, String category, String color) {
        this.title = title;
        this.description = description;
        this.startDate = startDate;
        this.endDate = endDate;
        this.startTime = startTime;
        this.endTime = endTime;
        this.category = category;
        this.color = color;
    }

    public Long getId() { return id; }
    public AcademicEvent getAcademicEvent() { return academicEvent; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public String getCategory() { return category; }
    public String getColor() { return color; }
}
