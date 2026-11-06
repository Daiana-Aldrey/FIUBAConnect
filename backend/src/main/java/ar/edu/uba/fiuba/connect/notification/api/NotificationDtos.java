package ar.edu.uba.fiuba.connect.notification.api;

import java.time.OffsetDateTime;
import java.util.List;

public class NotificationDtos {

    public record ActorDto(Long id, String name, String avatarUrl) {}

    public record PostRef(Long id, String title) {}

    public record NotificationDto(
            Long id,
            String type,
            String title,
            String message,
            String link,
            ActorDto actor,
            PostRef post,
            String referenceId,
            boolean read,
            OffsetDateTime created_at
    ) {}

    public record PageResponse<T>(
            List<T> items,
            int page,
            int size,
            long total_elements,
            int total_pages
    ) {}

    public record UnreadCountDto(int count) {}

    public record NotificationPreferencesDto(
            boolean connectionRequestsEnabled,
            boolean connectionAcceptedEnabled,
            boolean messagesEnabled,
            boolean matchesEnabled,
            boolean matchUpdatesEnabled,
            boolean contentCommentsEnabled,
            boolean followedContentEnabled,
            boolean academicRemindersEnabled
    ) {}

    public record FollowStatusDto(boolean following) {}

    public record SuggestedSubjectDto(String code, String name, String category, int posts_count) {}

    public record FollowedSpaceDto(String type, String code, Long id, String name, String subjectName, String link) {}

    public record TriggerNotificationRequest(
            String type,
            String title,
            String message,
            String link,
            Long actorId
    ) {}
}
