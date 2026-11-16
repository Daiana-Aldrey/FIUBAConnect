package ar.edu.uba.fiuba.connect.chat.api;

import java.time.OffsetDateTime;
import java.util.List;

public final class ChatDtos {

    private ChatDtos() {}

    public record OtherUserDto(
            Long id,
            String name,
            String avatarUrl,
            String careerCode,
            String careerName
    ) {}

    public record LastMessageDto(
            String content,
            OffsetDateTime createdAt,
            boolean isMine
    ) {}

    public record ConversationSummaryDto(
            Long id,
            OtherUserDto otherUser,
            LastMessageDto lastMessage,
            int unreadCount,
            String connectionStatus, // "ACTIVE" | "INACTIVE": define si se puede responder (no es una etiqueta visible)
            boolean canReply
    ) {}

    public record MessageDto(
            Long id,
            Long conversationId,
            Long senderId,
            String senderName,
            String content,
            OffsetDateTime createdAt,
            OffsetDateTime readAt,
            boolean isMine,
            String deliveryStatus   // "SENT" | "DELIVERED" | "READ"
    ) {}

    public record MessagesPageDto(
            List<MessageDto> messages,
            boolean hasMore,
            Long oldestMessageId,
            String connectionStatus,
            boolean canReply
    ) {}

    /** El origen del chat lo deriva el backend; el cliente sólo indica con quién quiere conversar. */
    public record CreateConversationRequest(
            Long targetUserId
    ) {}

    public record SendMessageRequest(
            String content
    ) {}

    public record MarkAsReadResponse(
            int updatedCount
    ) {}
}
