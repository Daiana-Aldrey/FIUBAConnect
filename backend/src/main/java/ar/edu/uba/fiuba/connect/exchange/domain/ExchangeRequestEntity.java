package ar.edu.uba.fiuba.connect.exchange.domain;

import ar.edu.uba.fiuba.connect.scheduler.domain.AcademicPeriod;
import ar.edu.uba.fiuba.connect.scheduler.domain.SectionEntity;
import ar.edu.uba.fiuba.connect.scheduler.domain.Subject;
import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "exchange_requests")
public class ExchangeRequestEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subject_id", nullable = false)
    private Subject subject;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "academic_period_id", nullable = false)
    private AcademicPeriod academicPeriod;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "from_section_id", nullable = false)
    private SectionEntity fromSection;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "to_section_id", nullable = false)
    private SectionEntity toSection;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExchangeStatus status;

    @Column(name = "accepted_at")
    private OffsetDateTime acceptedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ExchangeRequestEntity() {
    }

    public static ExchangeRequestEntity pending(User user, Subject subject, AcademicPeriod period,
                                                SectionEntity fromSection, SectionEntity toSection) {
        ExchangeRequestEntity request = new ExchangeRequestEntity();
        request.user = user;
        request.subject = subject;
        request.academicPeriod = period;
        request.fromSection = fromSection;
        request.toSection = toSection;
        request.status = ExchangeStatus.PENDING;
        request.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return request;
    }

    public void markMatched() {
        this.status = ExchangeStatus.MATCHED;
    }

    public void accept() {
        this.acceptedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public void markAccepted() {
        this.status = ExchangeStatus.ACCEPTED;
    }

    public void markRejected() {
        this.status = ExchangeStatus.REJECTED;
        this.acceptedAt = null;
    }

    public void markCancelled() {
        this.status = ExchangeStatus.CANCELLED;
        this.acceptedAt = null;
    }

    public void backToPending() {
        this.status = ExchangeStatus.PENDING;
        this.acceptedAt = null;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public Subject getSubject() { return subject; }
    public AcademicPeriod getAcademicPeriod() { return academicPeriod; }
    public SectionEntity getFromSection() { return fromSection; }
    public SectionEntity getToSection() { return toSection; }
    public ExchangeStatus getStatus() { return status; }
    public OffsetDateTime getAcceptedAt() { return acceptedAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
