package ar.edu.uba.fiuba.connect.groups.application;

import ar.edu.uba.fiuba.connect.groups.domain.JoinRequest;
import ar.edu.uba.fiuba.connect.groups.domain.JoinRequestStatus;
import ar.edu.uba.fiuba.connect.groups.infrastructure.JoinRequestRepository;
import ar.edu.uba.fiuba.connect.notification.application.NotificationService;
import ar.edu.uba.fiuba.connect.notification.domain.NotificationType;
import ar.edu.uba.fiuba.connect.user.domain.User;
import ar.edu.uba.fiuba.connect.user.infrastructure.UserRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JoinRequestService {
    private final JoinRequestRepository requests;
    private final GroupStudentAccess access;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public JoinRequestService(JoinRequestRepository requests,
                              GroupStudentAccess access,
                              UserRepository userRepository,
                              NotificationService notificationService) {
        this.requests = requests;
        this.access = access;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    public record Submitted(long id, JoinRequestStatus status) {}
    public record Inbox(List<JoinRequest> sent, List<JoinRequest> received) {}

    @Transactional
    public Submitted submit(String googleId, long groupId) {
        long student = access.student(googleId);
        var group = requests.target(groupId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grupo inexistente"));
        if (group.ownerId() == student) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya sos responsable de este grupo");
        }
        if (!group.open()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Este grupo ya no recibe solicitudes");
        }
        long id = requests.insert(groupId, student).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.CONFLICT, "Ya enviaste una solicitud para este grupo"));

        userRepository.findById(group.ownerId()).ifPresent(ownerUser -> {
            userRepository.findById(student).ifPresent(applicantUser -> {
                String applicantName = getStudentDisplayName(applicantUser);
                String title = "Nueva solicitud para tu grupo de trabajo";
                String message = applicantName + " quiere unirse a tu grupo de " + group.subjectName() + " (Comisión " + group.courseCode() + ").";
                notificationService.notifyUser(
                    ownerUser,
                    NotificationType.CONNECTION_REQUEST,
                    title,
                    message,
                    "/conexiones/grupos-de-trabajo",
                    applicantUser,
                    "work_group_request_" + id,
                    null,
                    null
                );
            });
        });

        return new Submitted(id, JoinRequestStatus.PENDING);
    }

    @Transactional(readOnly = true)
    public Inbox inbox(String googleId) {
        long student = access.student(googleId);
        return new Inbox(requests.sent(student), requests.received(student));
    }

    @Transactional
    public void decide(String googleId, long requestId, JoinRequestStatus decision) {
        long owner = access.student(googleId);
        var current = requests.lockOwnedRequest(requestId, owner).orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "Solicitud no disponible para tu usuario"));
        if (current.status() != JoinRequestStatus.PENDING || decision == JoinRequestStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud solo se puede resolver una vez");
        }
        if (decision == JoinRequestStatus.ACCEPTED && !requests.takeVacancy(requestId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El grupo ya está completo");
        }
        requests.decide(requestId, decision);

        if (decision == JoinRequestStatus.ACCEPTED || decision == JoinRequestStatus.REJECTED) {
            boolean accepted = decision == JoinRequestStatus.ACCEPTED;
            userRepository.findById(current.applicantId()).ifPresent(applicantUser -> {
                userRepository.findById(owner).ifPresent(ownerUser -> {
                    String ownerName = getStudentDisplayName(ownerUser);
                    String title = accepted ? "¡Solicitud de grupo aceptada!" : "Solicitud de grupo rechazada";
                    String action = accepted ? "aceptó" : "rechazó";
                    String message = ownerName + " " + action + " tu solicitud para unirte al grupo de " + current.subjectName() + " (Comisión " + current.courseCode() + ").";
                    NotificationType notificationType = accepted ? NotificationType.CONNECTION_ACCEPTED : NotificationType.CONNECTION_REJECTED;
                    String refId = (accepted ? "work_group_request_accepted_" : "work_group_request_rejected_") + requestId;
                    notificationService.notifyUser(
                        applicantUser,
                        notificationType,
                        title,
                        message,
                        "/conexiones/grupos-de-trabajo",
                        ownerUser,
                        refId,
                        null,
                        null
                    );
                });
            });
        }
    }

    private String getStudentDisplayName(User user) {
        if (user != null && user.getPersonalData() != null) {
            String first = user.getPersonalData().getFirstName();
            String last = user.getPersonalData().getLastName();
            if (first != null && !first.isBlank()) {
                return (first + " " + (last != null ? last : "")).trim();
            }
        }
        return "Un estudiante";
    }
}
