package ar.edu.uba.fiuba.connect.groups.api;

import ar.edu.uba.fiuba.connect.groups.application.JoinRequestService;
import ar.edu.uba.fiuba.connect.groups.domain.JoinRequestStatus;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/work-groups")
public class JoinRequestController {
    private final JoinRequestService service;

    public JoinRequestController(JoinRequestService service) {
        this.service = service;
    }

    @PostMapping("/{groupId}/requests")
    @ResponseStatus(HttpStatus.CREATED)
    public JoinRequestService.Submitted submit(@AuthenticationPrincipal OidcUser user, @PathVariable long groupId) {
        return service.submit(user.getSubject(), groupId);
    }

    @GetMapping("/requests")
    public JoinRequestService.Inbox inbox(@AuthenticationPrincipal OidcUser user) {
        return service.inbox(user.getSubject());
    }

    @PostMapping("/requests/{id}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@AuthenticationPrincipal OidcUser user, @PathVariable long id) {
        service.decide(user.getSubject(), id, JoinRequestStatus.ACCEPTED);
    }

    @PostMapping("/requests/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@AuthenticationPrincipal OidcUser user, @PathVariable long id) {
        service.decide(user.getSubject(), id, JoinRequestStatus.REJECTED);
    }
}
