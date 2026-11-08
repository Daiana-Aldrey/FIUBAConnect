package ar.edu.uba.fiuba.connect.connection.domain;

import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "user_connections")
public class UserConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_a_id", nullable = false)
    private User userA;

    @ManyToOne
    @JoinColumn(name = "user_b_id", nullable = false)
    private User userB;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected UserConnection() {}

    public static UserConnection between(User user1, User user2) {
        UserConnection connection = new UserConnection();
        // Ordenar por ID para consistencia
        if (user1.getId() < user2.getId()) {
            connection.userA = user1;
            connection.userB = user2;
        } else {
            connection.userA = user2;
            connection.userB = user1;
        }
        connection.createdAt = OffsetDateTime.now();
        return connection;
    }

    public boolean involves(User user) {
        return userA.getId().equals(user.getId()) || userB.getId().equals(user.getId());
    }

    public User getOtherUser(User user) {
        return userA.getId().equals(user.getId()) ? userB : userA;
    }

    public Long getId() { return id; }
    public User getUserA() { return userA; }
    public User getUserB() { return userB; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}