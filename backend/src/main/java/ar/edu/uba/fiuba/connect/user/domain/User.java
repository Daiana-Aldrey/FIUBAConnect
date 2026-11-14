package ar.edu.uba.fiuba.connect.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToOne;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "google_id", nullable = false, unique = true, updatable = false)
    private String googleId;

    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true, optional = false)
    private PersonalData personalData;

    @Column(name = "onboarding_completed", nullable = false)
    private boolean onboardingCompleted;

    @Column(name = "account_status", nullable = false)
    private String accountStatus = "ACTIVE";

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected User() {
    }

    public static User register(String googleId, String email, String givenName, String familyName) {
        User user = new User();
        user.googleId = googleId;
        user.personalData = PersonalData.create(user, email, givenName, familyName);
        user.createdAt = now();
        user.updatedAt = user.createdAt;
        return user;
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }

    public void completeOnboarding() {
        this.onboardingCompleted = true;
        this.updatedAt = now();
    }

    public Long getId() { return id; }
    public String getGoogleId() { return googleId; }
    public PersonalData getPersonalData() { return personalData; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public boolean isOnboardingCompleted() { return onboardingCompleted; }

    public String getAccountStatus() { return accountStatus; }

    public void setAccountStatus(String accountStatus) {
        this.accountStatus = accountStatus;
        this.updatedAt = now();
    }
}