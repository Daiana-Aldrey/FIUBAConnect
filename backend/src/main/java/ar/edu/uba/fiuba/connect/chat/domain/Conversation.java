package ar.edu.uba.fiuba.connect.chat.domain;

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
import java.time.ZoneOffset;

@Entity
@Table(name = "conversations")
public class Conversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_a_id", nullable = false)
    private User userA;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_b_id", nullable = false)
    private User userB;

    @Column(name = "last_message_at")
    private OffsetDateTime lastMessageAt;

    @Column(name = "last_message_text", length = 255)
    private String lastMessageText;

    @Column(name = "context_label", length = 100)
    private String contextLabel;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Conversation() {}

    public static Conversation between(User user1, User user2, String contextLabel) {
        if (user1 == null || user2 == null) {
            throw new IllegalArgumentException("Los usuarios no pueden ser nulos");
        }
        if (user1.getId().equals(user2.getId())) {
            throw new IllegalArgumentException("No se puede crear una conversación consigo mismo");
        }

        Conversation conversation = new Conversation();
        if (user1.getId() < user2.getId()) {
            conversation.userA = user1;
            conversation.userB = user2;
        } else {
            conversation.userA = user2;
            conversation.userB = user1;
        }

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        conversation.createdAt = now;
        conversation.updatedAt = now;
        conversation.contextLabel = (contextLabel != null && !contextLabel.isBlank())
                ? contextLabel
                : "CONEXIÓN DIRECTA";
        return conversation;
    }

    public boolean involves(User user) {
        if (user == null || user.getId() == null) return false;
        return userA.getId().equals(user.getId()) || userB.getId().equals(user.getId());
    }

    public User getOtherUser(User user) {
        if (!involves(user)) {
            throw new IllegalArgumentException("El usuario no forma parte de esta conversación");
        }
        return userA.getId().equals(user.getId()) ? userB : userA;
    }

    public void updateLastMessage(String text, OffsetDateTime timestamp) {
        if (text != null && text.length() > 255) {
            this.lastMessageText = text.substring(0, 252) + "...";
        } else {
            this.lastMessageText = text;
        }
        this.lastMessageAt = timestamp != null ? timestamp : OffsetDateTime.now(ZoneOffset.UTC);
        this.updatedAt = this.lastMessageAt;
    }

    public Long getId() { return id; }
    public User getUserA() { return userA; }
    public User getUserB() { return userB; }
    public OffsetDateTime getLastMessageAt() { return lastMessageAt; }
    public String getLastMessageText() { return lastMessageText; }
    public String getContextLabel() { return contextLabel; }
    public void setContextLabel(String contextLabel) { this.contextLabel = contextLabel; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
