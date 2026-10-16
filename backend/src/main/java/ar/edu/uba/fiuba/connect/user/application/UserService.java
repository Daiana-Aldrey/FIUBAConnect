package ar.edu.uba.fiuba.connect.user.application;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Se llama en cada login con Google.
     * - Primer ingreso: crea el usuario (esto es el "registro").
     * - Ingresos siguientes: lo encuentra 
     */
    @Transactional
    public User registerIfAbsent(String googleId, String email, String givenName, String familyName) {
        return userRepository.findByGoogleId(googleId)
                .orElseGet(() -> {
                    User created = userRepository.save(User.register(googleId, email, givenName, familyName));
                    log.info("Usuario registrado por primera vez: {}", email);
                    return created;
                });
    }
}