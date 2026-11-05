package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ForumAccessServiceTest {
    private final UserRepository users = mock(UserRepository.class);
    private final ForumAccessService access = new ForumAccessService(users);

    @Test void missingUserKeeps404() {
        when(users.findByGoogleId("missing")).thenReturn(Optional.empty());
        var error = assertThrows(ResponseStatusException.class, () -> access.requireCompleted("missing"));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertEquals("Usuario no encontrado", error.getReason());
    }

    @Test void incompleteOnboardingKeeps403() {
        var user = mock(User.class);
        when(users.findByGoogleId("pending")).thenReturn(Optional.of(user));
        var error = assertThrows(ResponseStatusException.class, () -> access.requireCompleted("pending"));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertEquals("Onboarding incompleto", error.getReason());
    }

    @Test void completedUserIsResolvedOnce() {
        var user = mock(User.class);
        when(user.isOnboardingCompleted()).thenReturn(true);
        when(users.findByGoogleId("ready")).thenReturn(Optional.of(user));
        assertSame(user, access.requireCompleted("ready"));
        verify(users, times(1)).findByGoogleId("ready");
    }
}
