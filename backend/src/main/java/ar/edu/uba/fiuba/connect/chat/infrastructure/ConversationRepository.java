package ar.edu.uba.fiuba.connect.chat.infrastructure;

import ar.edu.uba.fiuba.connect.chat.domain.Conversation;
import ar.edu.uba.fiuba.connect.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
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

    @Query("""
        SELECT c FROM Conversation c
        WHERE c.userA = :user OR c.userB = :user
        ORDER BY c.lastMessageAt DESC NULLS LAST, c.createdAt DESC
        """)
    List<Conversation> findByUser(@Param("user") User user);
}
