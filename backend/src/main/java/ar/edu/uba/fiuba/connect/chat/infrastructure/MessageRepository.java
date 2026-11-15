package ar.edu.uba.fiuba.connect.chat.infrastructure;

import ar.edu.uba.fiuba.connect.chat.domain.Message;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;

@Repository
public interface MessageRepository extends JpaRepository<Message, Long> {

    @Query("""
        SELECT m FROM Message m
        WHERE m.conversation.id = :conversationId
          AND (:beforeId IS NULL OR m.id < :beforeId)
        ORDER BY m.id DESC
        """)
    List<Message> findMessagesBefore(
            @Param("conversationId") Long conversationId,
            @Param("beforeId") Long beforeId,
            Pageable pageable
    );

    @Query("""
        SELECT COUNT(m) FROM Message m
        WHERE m.conversation.id = :conversationId
          AND m.sender.id <> :userId
          AND m.readAt IS NULL
        """)
    int countUnreadInConversation(@Param("conversationId") Long conversationId, @Param("userId") Long userId);

    @Query("""
        SELECT COUNT(m) FROM Message m
        JOIN m.conversation c
        WHERE (c.userA.id = :userId OR c.userB.id = :userId)
          AND m.sender.id <> :userId
          AND m.readAt IS NULL
        """)
    int countTotalUnreadForUser(@Param("userId") Long userId);

    @Modifying
    @Query("""
        UPDATE Message m
        SET m.readAt = :now
        WHERE m.conversation.id = :conversationId
          AND m.sender.id <> :userId
          AND m.readAt IS NULL
        """)
    int markConversationMessagesAsRead(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId,
            @Param("now") OffsetDateTime now
    );
}
