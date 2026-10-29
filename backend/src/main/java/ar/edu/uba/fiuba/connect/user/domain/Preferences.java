package ar.edu.uba.fiuba.connect.user.domain;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "preferences")
public class Preferences {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Campus campus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Shift shift;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected Preferences() {
    }

    public static Preferences create(User user, Campus campus, Shift shift) {
        Preferences preferences = new Preferences();
        preferences.user = user;
        preferences.campus = campus;
        preferences.shift = shift;
        preferences.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return preferences;
    }

    public void update(Campus campus, Shift shift) {
        this.campus = campus;
        this.shift = shift;
    }

    public Long getId() { return id; }
    public Campus getCampus() { return campus; }
    public Shift getShift() { return shift; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
