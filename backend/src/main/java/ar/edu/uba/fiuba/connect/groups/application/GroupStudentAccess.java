package ar.edu.uba.fiuba.connect.groups.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class GroupStudentAccess {
    private final UserRepository users;

    public GroupStudentAccess(UserRepository users) {
        this.users = users;
    }

    public long student(String googleId) {
        return users.findByGoogleId(googleId).filter(User::isOnboardingCompleted).map(User::getId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Completá tu perfil para acceder a los grupos"));
    }
}
