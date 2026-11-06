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
@Table(name = "user_blocks")
public class UserBlock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "blocker_id", nullable = false)
    private User blocker;

    @ManyToOne
    @JoinColumn(name = "blocked_id", nullable = false)
    private User blocked;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected UserBlock() {}

    public static UserBlock block(User blocker, User blocked) {
        UserBlock userBlock = new UserBlock();
        userBlock.blocker = blocker;
        userBlock.blocked = blocked;
        userBlock.createdAt = OffsetDateTime.now();
        return userBlock;
    }

    public Long getId() { return id; }
    public User getBlocker() { return blocker; }
    public User getBlocked() { return blocked; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}