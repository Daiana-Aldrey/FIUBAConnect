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
            String careerName,
            String subtitle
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
            String connectionStatus, // "ACTIVE" | "INACTIVE"
            String contextBadge,     // "CONEXIÓN ACTIVA - MATCH 1X1", "CONEXIÓN INACTIVA", etc.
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

    public record CreateConversationRequest(
            Long targetUserId,
            String contextLabel
    ) {}

    public record SendMessageRequest(
            String content
    ) {}

    public record MarkAsReadResponse(
            int updatedCount
    ) {}
}
