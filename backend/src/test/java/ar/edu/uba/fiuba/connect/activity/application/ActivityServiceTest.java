package ar.edu.uba.fiuba.connect.activity.application;

import ar.edu.uba.fiuba.connect.activity.api.ActivityItemDto;
import ar.edu.uba.fiuba.connect.activity.api.ActivityPageResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ActivityServiceTest {

    @Mock JdbcTemplate jdbc;

    private ActivityService service;

    @BeforeEach
    void setUp() {
        service = new ActivityService(jdbc);
    }

    @Test
    void logActivity_skipsDuplicateWithinFiveSeconds() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);

        service.logActivity(10L, "FILE_UPLOADED", "POST", 113L, "CB001", Map.of("target_title", "foto.jpg"));

        verify(jdbc, never()).update(contains("INSERT INTO activity_log"), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void getActivity_deduplicatesIdenticalRepeatsWithinFiveSeconds() {
        OffsetDateTime now = OffsetDateTime.of(2026, 11, 20, 12, 18, 0, 0, ZoneOffset.UTC);
        ActivityItemDto first = new ActivityItemDto(2L, "FILE_UPLOADED", "POST", 113L, "CB001",
                Map.of("target_title", "foto.jpg"), now);
        ActivityItemDto dup = new ActivityItemDto(1L, "FILE_UPLOADED", "POST", 113L, "CB001",
                Map.of("target_title", "foto.jpg"), now.minusSeconds(2));

        when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM activity_log"), eq(Long.class), any(Object[].class)))
                .thenReturn(2L);
        when(jdbc.query(contains("FROM activity_log"), any(RowMapper.class), any(Object[].class)))
                .thenReturn(List.of(first, dup));
        doNothing().when(jdbc).query(anyString(), any(RowCallbackHandler.class), any(Object[].class));

        ActivityPageResponse<ActivityItemDto> page = service.getActivity(10L, 0, 20, null);

        assertEquals(1, page.items().size());
        assertEquals(2L, page.items().get(0).id());
    }
}
