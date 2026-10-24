package ar.edu.uba.fiuba.connect.user.domain;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "interests")
public class UserInterest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Interest interest;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected UserInterest() {
    }

    public static UserInterest create(User user, Interest interest) {
        UserInterest userInterest = new UserInterest();
        userInterest.user = user;
        userInterest.interest = interest;
        userInterest.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return userInterest;
    }

    public Long getId() { return id; }
    public Interest getInterest() { return interest; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
