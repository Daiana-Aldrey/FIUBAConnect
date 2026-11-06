package ar.edu.uba.fiuba.connect.notification.infrastructure;

import ar.edu.uba.fiuba.connect.notification.domain.NotificationPreferences;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationPreferencesRepository extends JpaRepository<NotificationPreferences, Long> {
}
