package ar.edu.uba.fiuba.connect.forum.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Resuelve al usuario y aplica la misma condición de acceso en todos los endpoints del foro. */
@Service
public class ForumAccessService {
    private final UserRepository users;

    public ForumAccessService(UserRepository users) { this.users = users; }

    public User requireCompleted(String googleId) {
        User user = users.findByGoogleId(googleId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado"));
        if (!user.isOnboardingCompleted()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Onboarding incompleto");
        }
        return user;
    }
}
