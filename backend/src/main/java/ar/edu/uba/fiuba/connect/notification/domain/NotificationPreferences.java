package ar.edu.uba.fiuba.connect.notification.domain;

import ar.edu.uba.fiuba.connect.user.domain.User;
import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "notification_preferences")
public class NotificationPreferences implements Persistable<Long> {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "connection_requests_enabled", nullable = false)
    private boolean connectionRequestsEnabled = true;

    @Column(name = "connection_accepted_enabled", nullable = false)
    private boolean connectionAcceptedEnabled = true;

    @Column(name = "messages_enabled", nullable = false)
    private boolean messagesEnabled = true;

    @Column(name = "matches_enabled", nullable = false)
    private boolean matchesEnabled = true;

    @Column(name = "match_updates_enabled", nullable = false)
    private boolean matchUpdatesEnabled = true;

    @Column(name = "content_comments_enabled", nullable = false)
    private boolean contentCommentsEnabled = true;

    @Column(name = "followed_content_enabled", nullable = false)
    private boolean followedContentEnabled = true;

    @Column(name = "academic_reminders_enabled", nullable = false)
    private boolean academicRemindersEnabled = true;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt = OffsetDateTime.now(ZoneOffset.UTC);

    @Transient
    private boolean isNew = true;

    protected NotificationPreferences() {}

    public static NotificationPreferences defaultPreferences(Long userId) {
        NotificationPreferences prefs = new NotificationPreferences();
        prefs.userId = userId;
        prefs.connectionRequestsEnabled = true;
        prefs.connectionAcceptedEnabled = true;
        prefs.messagesEnabled = true;
        prefs.matchesEnabled = true;
        prefs.matchUpdatesEnabled = true;
        prefs.contentCommentsEnabled = true;
        prefs.followedContentEnabled = true;
        prefs.academicRemindersEnabled = true;
        prefs.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
        prefs.isNew = true;
        return prefs;
    }

    public static NotificationPreferences defaultPreferences(User user) {
        return defaultPreferences(user != null ? user.getId() : null);
    }

    @Override
    public Long getId() {
        return userId;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    public boolean isEnabledFor(NotificationType type) {
        if (type == null) return true;
        return switch (type) {
            case CONNECTION_REQUEST -> connectionRequestsEnabled;
            case CONNECTION_ACCEPTED, CONNECTION_REJECTED -> connectionAcceptedEnabled;
            case NEW_MESSAGE -> messagesEnabled;
            case MATCH_FOUND -> matchesEnabled;
            case MATCH_UPDATED -> matchUpdatesEnabled;
            case CONTENT_COMMENTED, POST_COMMENTED -> contentCommentsEnabled;
            case FOLLOWED_CONTENT -> followedContentEnabled;
            case ACADEMIC_REMINDER -> academicRemindersEnabled;
        };
    }

    public void update(boolean connectionRequestsEnabled,
                       boolean connectionAcceptedEnabled,
                       boolean messagesEnabled,
                       boolean matchesEnabled,
                       boolean matchUpdatesEnabled,
                       boolean contentCommentsEnabled,
                       boolean followedContentEnabled,
                       boolean academicRemindersEnabled) {
        this.connectionRequestsEnabled = connectionRequestsEnabled;
        this.connectionAcceptedEnabled = connectionAcceptedEnabled;
        this.messagesEnabled = messagesEnabled;
        this.matchesEnabled = matchesEnabled;
        this.matchUpdatesEnabled = matchUpdatesEnabled;
        this.contentCommentsEnabled = contentCommentsEnabled;
        this.followedContentEnabled = followedContentEnabled;
        this.academicRemindersEnabled = academicRemindersEnabled;
        this.updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getUserId() { return userId; }
    public boolean isConnectionRequestsEnabled() { return connectionRequestsEnabled; }
    public boolean isConnectionAcceptedEnabled() { return connectionAcceptedEnabled; }
    public boolean isMessagesEnabled() { return messagesEnabled; }
    public boolean isMatchesEnabled() { return matchesEnabled; }
    public boolean isMatchUpdatesEnabled() { return matchUpdatesEnabled; }
    public boolean isContentCommentsEnabled() { return contentCommentsEnabled; }
    public boolean isFollowedContentEnabled() { return followedContentEnabled; }
    public boolean isAcademicRemindersEnabled() { return academicRemindersEnabled; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
