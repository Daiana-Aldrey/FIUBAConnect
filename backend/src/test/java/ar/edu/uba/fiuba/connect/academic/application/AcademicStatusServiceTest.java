package ar.edu.uba.fiuba.connect.academic.application;

import ar.edu.uba.fiuba.connect.user.domain.PersonalData;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AcademicStatusServiceTest {

    @Mock UserRepository users;
    @Mock JdbcTemplate db;
    @InjectMocks AcademicStatusService service;

    @Test
    void rechazaDesconocido() {
        when(users.findByGoogleId("desconocido")).thenReturn(Optional.empty());

        assertThrows(ResponseStatusException.class,
                () -> service.getStatus("desconocido"));

        verifyNoInteractions(db);
    }

    @Test
    void informaSinCarrera() {
        prepararUsuario(null);

        var resultado = service.getStatus("google-id");

        assertNull(resultado.careerCode());
        assertFalse(resultado.catalogAvailable());
        assertTrue(resultado.subjects().isEmpty());
        verifyNoInteractions(db);
    }

    @Test
    void sinPlanConfigurado() {
        prepararUsuario("036");

        var resultado = service.getStatus("google-id");

        assertEquals("036", resultado.careerCode());
        assertNull(resultado.planCode());
        assertFalse(resultado.catalogAvailable());
        assertTrue(resultado.subjects().isEmpty());
        assertEquals(0, resultado.approvedCount());
        assertEquals(0, resultado.availableCount());
    }

    private void prepararUsuario(String careerCode) {
        User user = mock(User.class);
        PersonalData data = mock(PersonalData.class);

        when(users.findByGoogleId("google-id")).thenReturn(Optional.of(user));
        when(user.getPersonalData()).thenReturn(data);
        when(data.getCareerCode()).thenReturn(careerCode);
    }
}
