package ar.edu.uba.fiuba.connect.user.infrastructure;

import ar.edu.uba.fiuba.connect.user.domain.Preferences;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PreferencesRepository extends JpaRepository<Preferences, Long> {
}
