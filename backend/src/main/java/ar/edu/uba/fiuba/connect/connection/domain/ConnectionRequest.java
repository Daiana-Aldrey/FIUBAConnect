package ar.edu.uba.fiuba.connect.connection.domain;

import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "connection_requests")
public class ConnectionRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "from_user_id", nullable = false)
    private User fromUser;

    @ManyToOne
    @JoinColumn(name = "to_user_id", nullable = false)
    private User toUser;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConnectionRequestStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    protected ConnectionRequest() {}

    public static ConnectionRequest pending(User fromUser, User toUser) {
        ConnectionRequest request = new ConnectionRequest();
        request.fromUser = fromUser;
        request.toUser = toUser;
        request.status = ConnectionRequestStatus.PENDING;
        request.createdAt = OffsetDateTime.now();
        return request;
    }

    public void accept() {
        this.status = ConnectionRequestStatus.ACCEPTED;
        this.resolvedAt = OffsetDateTime.now();
    }

    public void reject() {
        this.status = ConnectionRequestStatus.REJECTED;
        this.resolvedAt = OffsetDateTime.now();
    }

    public void cancel() {
        this.status = ConnectionRequestStatus.CANCELLED;
        this.resolvedAt = OffsetDateTime.now();
    }

    public boolean isPending() {
        return status == ConnectionRequestStatus.PENDING;
    }

    public boolean isResolved() {
        return status == ConnectionRequestStatus.ACCEPTED
            || status == ConnectionRequestStatus.REJECTED
            || status == ConnectionRequestStatus.CANCELLED;
    }

    public Long getId() { return id; }
    public User getFromUser() { return fromUser; }
    public User getToUser() { return toUser; }
    public ConnectionRequestStatus getStatus() { return status; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getResolvedAt() { return resolvedAt; }
}