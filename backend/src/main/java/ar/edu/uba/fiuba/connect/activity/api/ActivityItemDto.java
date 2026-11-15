package ar.edu.uba.fiuba.connect.activity.api;

import java.time.OffsetDateTime;
import java.util.Map;

public record ActivityItemDto(
        Long id,
        String actionType,
        String targetType,
        Long targetId,
        String subjectCode,
        Map<String, Object> metadata,
        OffsetDateTime createdAt
) {}
