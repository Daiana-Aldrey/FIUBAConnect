package ar.edu.uba.fiuba.connect.groups.application;

import ar.edu.uba.fiuba.connect.groups.domain.JoinRequest;
import ar.edu.uba.fiuba.connect.groups.domain.JoinRequestStatus;
import ar.edu.uba.fiuba.connect.groups.infrastructure.JoinRequestRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class JoinRequestService {
    private final JoinRequestRepository requests;
    private final GroupStudentAccess access;

    public JoinRequestService(JoinRequestRepository requests, GroupStudentAccess access) {
        this.requests = requests;
        this.access = access;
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
        if (current != JoinRequestStatus.PENDING || decision == JoinRequestStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La solicitud solo se puede resolver una vez");
        }
        if (decision == JoinRequestStatus.ACCEPTED && !requests.takeVacancy(requestId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El grupo ya está completo");
        }
        requests.decide(requestId, decision);
    }
}
