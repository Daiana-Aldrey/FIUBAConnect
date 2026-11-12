package ar.edu.uba.fiuba.connect.connection.application;

import ar.edu.uba.fiuba.connect.connection.infrastructure.ConnectionRejectionCooldownRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.ConnectionRequestRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserBlockRepository;
import ar.edu.uba.fiuba.connect.connection.infrastructure.UserConnectionRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ConnectionServiceTest {

    @Mock UserRepository userRepository;
    @Mock ConnectionRequestRepository requestRepository;
    @Mock UserConnectionRepository connectionRepository;
    @Mock UserBlockRepository blockRepository;
    @Mock ConnectionRejectionCooldownRepository cooldownRepository;
    @Mock JdbcTemplate jdbcTemplate;
    @Mock NotificationService notificationService;

    private ConnectionService connectionService;
    private User activeUser;

    @BeforeEach
    void setUp() {
        connectionService = new ConnectionService(
                userRepository,
                requestRepository,
                connectionRepository,
                blockRepository,
                cooldownRepository,
                jdbcTemplate,
                notificationService,
                24
        );

        activeUser = mock(User.class);
        lenient().when(activeUser.getId()).thenReturn(1L);
        lenient().when(activeUser.getAccountStatus()).thenReturn("ACTIVE");
        lenient().when(userRepository.findByGoogleId("google-123")).thenReturn(Optional.of(activeUser));
    }

    @Test
    void suggestedMatches_returnsMatchesWithCommonSubjectsAndInterestsAndPreferences() {
        // Arrange
        ConnectionService.SuggestedMatchDTO matchWithAll = new ConnectionService.SuggestedMatchDTO(
                2L, "Lucía Martínez", "2 materias y 1 interés en común", 2, 1, List.of("DESARROLLO"),
                true, true, "PASEO_COLON", "NOCHE", 27
        );
        ConnectionService.SuggestedMatchDTO matchWithInterests = new ConnectionService.SuggestedMatchDTO(
                3L, "Santiago Pérez", "2 intereses en común", 0, 2, List.of("DESARROLLO", "IDIOMAS"),
                true, false, "PASEO_COLON", "TARDE", 8
        );

        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(matchWithAll, matchWithInterests));

        // Act
        List<ConnectionService.SuggestedMatchDTO> result = connectionService.getSuggestedMatches("google-123", 10);

        // Assert
        assertEquals(2, result.size());

        assertEquals(2L, result.get(0).userId());
        assertEquals("Lucía Martínez", result.get(0).name());
        assertEquals("2 materias y 1 interés en común", result.get(0).reason());
        assertEquals(2, result.get(0).commonSubjects());
        assertEquals(1, result.get(0).commonInterests());
        assertEquals(List.of("DESARROLLO"), result.get(0).sharedInterests());
        assertTrue(result.get(0).sameCampus());
        assertTrue(result.get(0).sameShift());
        assertEquals("PASEO_COLON", result.get(0).campus());
        assertEquals("NOCHE", result.get(0).shift());
        assertEquals(27, result.get(0).matchScore());

        assertEquals(3L, result.get(1).userId());
        assertEquals("Santiago Pérez", result.get(1).name());
        assertEquals("2 intereses en común", result.get(1).reason());
        assertEquals(0, result.get(1).commonSubjects());
        assertEquals(2, result.get(1).commonInterests());
        assertTrue(result.get(1).sameCampus());
        assertFalse(result.get(1).sameShift());
        assertEquals(8, result.get(1).matchScore());
    }

    @Test
    void suggestedMatches_fallbackWhenNoAffinityMatchesFound() {
        // First query (by subjects, interests, preferences) returns empty
        when(jdbcTemplate.query(argThat((String sql) -> sql.contains("WITH my_subjects")), any(RowMapper.class), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of());

        // Career code query
        when(jdbcTemplate.queryForObject(argThat((String sql) -> sql.contains("career_code")), eq(String.class), eq(1L)))
                .thenReturn("036");

        // Fallback query returns fallback suggestions
        ConnectionService.SuggestedMatchDTO fallbackMatch = new ConnectionService.SuggestedMatchDTO(
                4L, "Bruno Gómez", "Misma carrera y sede", 0, 0, List.of(), true, false, "PASEO_COLON", "TARDE", 7
        );
        when(jdbcTemplate.query(argThat((String sql) -> sql.contains("fallback_score")), any(RowMapper.class),
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(List.of(fallbackMatch));

        // Act
        List<ConnectionService.SuggestedMatchDTO> result = connectionService.getSuggestedMatches("google-123", 10);

        // Assert
        assertEquals(1, result.size());
        assertEquals(4L, result.get(0).userId());
        assertEquals("Bruno Gómez", result.get(0).name());
        assertEquals("Misma carrera y sede", result.get(0).reason());
        assertEquals(0, result.get(0).commonSubjects());
        assertEquals(0, result.get(0).commonInterests());
        assertTrue(result.get(0).sameCampus());
        assertFalse(result.get(0).sameShift());
        assertEquals(7, result.get(0).matchScore());
    }

    @Test
    void suggestedMatchDTO_backwardCompatibilityConstructors() {
        ConnectionService.SuggestedMatchDTO dto4 = new ConnectionService.SuggestedMatchDTO(
                10L, "Nombre 4", "3 materias en común", 3
        );
        assertEquals(10L, dto4.userId());
        assertEquals("Nombre 4", dto4.name());
        assertEquals("3 materias en común", dto4.reason());
        assertEquals(3, dto4.commonSubjects());
        assertEquals(0, dto4.commonInterests());
        assertTrue(dto4.sharedInterests().isEmpty());
        assertFalse(dto4.sameCampus());
        assertFalse(dto4.sameShift());
        assertNull(dto4.campus());
        assertNull(dto4.shift());
        assertEquals(0, dto4.matchScore());

        ConnectionService.SuggestedMatchDTO dto6 = new ConnectionService.SuggestedMatchDTO(
                11L, "Nombre 6", "1 materia en común", 1, 2, List.of("IDIOMAS")
        );
        assertEquals(11L, dto6.userId());
        assertEquals(1, dto6.commonSubjects());
        assertEquals(2, dto6.commonInterests());
        assertEquals(List.of("IDIOMAS"), dto6.sharedInterests());
        assertFalse(dto6.sameCampus());
        assertFalse(dto6.sameShift());
        assertEquals(0, dto6.matchScore());
    }
}
