package ar.edu.uba.fiuba.connect.calendar.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "academic_events")
public class AcademicEvent {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 200) private String title;
    @Column(nullable = false, columnDefinition = "TEXT") private String description;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date", nullable = false) private LocalDate endDate;
    @Column(nullable = false, length = 50) private String category;
    @Column(name = "created_at", nullable = false, updatable = false) private OffsetDateTime createdAt;

    protected AcademicEvent() {}

    public static AcademicEvent create(String title, String description, LocalDate startDate,
                                       LocalDate endDate, String category) {
        AcademicEvent event = new AcademicEvent();
        event.title = title;
        event.description = description;
        event.startDate = startDate;
        event.endDate = endDate;
        event.category = category;
        event.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return event;
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public String getCategory() { return category; }
}
