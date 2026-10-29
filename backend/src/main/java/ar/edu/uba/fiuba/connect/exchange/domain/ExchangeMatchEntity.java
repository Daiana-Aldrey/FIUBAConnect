package ar.edu.uba.fiuba.connect.exchange.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "exchange_matches")
public class ExchangeMatchEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_a_id", nullable = false)
    private ExchangeRequestEntity requestA;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "request_b_id", nullable = false)
    private ExchangeRequestEntity requestB;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    protected ExchangeMatchEntity() {
    }

    public static ExchangeMatchEntity between(ExchangeRequestEntity first, ExchangeRequestEntity second) {
        ExchangeRequestEntity a = first.getId() < second.getId() ? first : second;
        ExchangeRequestEntity b = first.getId() < second.getId() ? second : first;

        ExchangeMatchEntity match = new ExchangeMatchEntity();
        match.requestA = a;
        match.requestB = b;
        match.createdAt = OffsetDateTime.now(ZoneOffset.UTC);
        return match;
    }

    public ExchangeRequestEntity peerOf(ExchangeRequestEntity request) {
        return requestA.getId().equals(request.getId()) ? requestB : requestA;
    }

    public Long getId() { return id; }
    public ExchangeRequestEntity getRequestA() { return requestA; }
    public ExchangeRequestEntity getRequestB() { return requestB; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
