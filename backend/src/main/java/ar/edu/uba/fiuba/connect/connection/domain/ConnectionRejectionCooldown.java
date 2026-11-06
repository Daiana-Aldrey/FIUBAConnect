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
@Table(name = "connection_rejection_cooldowns")
public class ConnectionRejectionCooldown {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "requester_id", nullable = false)
    private User requester;

    @ManyToOne
    @JoinColumn(name = "target_id", nullable = false)
    private User target;

    @Column(name = "rejected_at", nullable = false, updatable = false)
    private OffsetDateTime rejectedAt;

    protected ConnectionRejectionCooldown() {}

    public static ConnectionRejectionCooldown of(User requester, User target) {
        ConnectionRejectionCooldown cooldown = new ConnectionRejectionCooldown();
        cooldown.requester = requester;
        cooldown.target = target;
        cooldown.rejectedAt = OffsetDateTime.now();
        return cooldown;
    }

    public Long getId() { return id; }
    public User getRequester() { return requester; }
    public User getTarget() { return target; }
    public OffsetDateTime getRejectedAt() { return rejectedAt; }
}