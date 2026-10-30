package ar.edu.uba.fiuba.connect.forum;

import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class ForumTestFixtures {

    @Autowired
    private UserRepository users;

    @Transactional
    public User createUserWithOnboarding(String googleId) {
        User u = users.saveAndFlush(User.register(googleId, googleId + "@fi.uba.ar", "Test", "User"));
        // Mark onboarding completed via repository update if needed
        return u;
    }

    @Transactional
    public void seedForumBasics() {
        // Insert forum subject, codes, professorship, topic via JDBC or repositories.
        // Simplified placeholder for integration tests.
    }
}
