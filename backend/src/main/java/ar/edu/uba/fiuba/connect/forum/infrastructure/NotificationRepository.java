package ar.edu.uba.fiuba.connect.forum.infrastructure;

import ar.edu.uba.fiuba.connect.forum.domain.Notification;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, Long> {}
