package ar.edu.uba.fiuba.connect.chat.infrastructure;

import ar.edu.uba.fiuba.connect.chat.domain.Conversation;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    @Query("""
        SELECT c FROM Conversation c
        WHERE (c.userA = :user1 AND c.userB = :user2)
           OR (c.userA = :user2 AND c.userB = :user1)
        """)
    Optional<Conversation> findConversationBetween(@Param("user1") User user1, @Param("user2") User user2);

    /**
     * Inserta la conversación si el par no existe (constraint uq_conversations_pair).
     * Requiere userAId < userBId (chk_conversations_user_order). Devuelve 0 si ya existía.
     */
    @Modifying
    @Query(value = """
        INSERT INTO conversations (user_a_id, user_b_id, context_label, created_at, updated_at)
        VALUES (:userAId, :userBId, :contextLabel, now(), now())
        ON CONFLICT (user_a_id, user_b_id) DO NOTHING
        """, nativeQuery = true)
    int insertIfAbsent(
            @Param("userAId") long userAId,
            @Param("userBId") long userBId,
            @Param("contextLabel") String contextLabel
    );

    @Query("""
        SELECT c FROM Conversation c
        WHERE c.userA = :user OR c.userB = :user
        ORDER BY c.lastMessageAt DESC NULLS LAST, c.createdAt DESC
        """)
    List<Conversation> findByUser(@Param("user") User user);
}
