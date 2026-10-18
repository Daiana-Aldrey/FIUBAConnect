package ar.edu.uba.fiuba.connect.user.application;

import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Interest;
import ar.edu.uba.fiuba.connect.user.domain.Preferences;
import ar.edu.uba.fiuba.connect.user.domain.Shift;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.domain.UserInterest;
import ar.edu.uba.fiuba.connect.user.infrastructure.PreferencesRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserInterestRepository;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final PreferencesRepository preferencesRepository;
    private final UserInterestRepository userInterestRepository;

    public UserService(UserRepository userRepository,
                       PreferencesRepository preferencesRepository,
                       UserInterestRepository userInterestRepository) {
        this.userRepository = userRepository;
        this.preferencesRepository = preferencesRepository;
        this.userInterestRepository = userInterestRepository;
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

    @Transactional(readOnly = true)
    public boolean isOnboardingCompleted(String googleId) {
        return userRepository.findByGoogleId(googleId)
                .map(User::isOnboardingCompleted)
                .orElse(false);
    }

    /**
     * Guarda los intereses y preferencias que el usuario eligió al registrarse
     * y marca el onboarding como completado. Solo se puede hacer una vez.
     */
    @Transactional
    public void completeOnboarding(String googleId, List<Interest> interests, Campus campus, Shift shift) {
        User user = userRepository.findByGoogleId(googleId)
                .orElseThrow(() -> new IllegalStateException("No existe el usuario autenticado"));
        if (user.isOnboardingCompleted()) {
            throw new OnboardingAlreadyCompletedException();
        }

        preferencesRepository.save(Preferences.create(user, campus, shift));
        userInterestRepository.saveAll(new LinkedHashSet<>(interests).stream()
                .map(interest -> UserInterest.create(user, interest))
                .toList());
        user.completeOnboarding();
    }
}