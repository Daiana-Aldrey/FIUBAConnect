package ar.edu.uba.fiuba.connect.academic.api;

import ar.edu.uba.fiuba.connect.academic.application.AcademicProgressService;
import ar.edu.uba.fiuba.connect.academic.application.AcademicProgressUpdate;
import ar.edu.uba.fiuba.connect.academic.application.AcademicStatusService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/academic")
public class AcademicStatusController {

    private final AcademicStatusService statusService;
    private final AcademicProgressService progressService;

    public AcademicStatusController(AcademicStatusService statusService,
                                    AcademicProgressService progressService) {
        this.statusService = statusService;
        this.progressService = progressService;
    }

    @GetMapping("/status")
    public AcademicStatusService.Summary getStatus(@AuthenticationPrincipal OidcUser user) {
        return statusService.getStatus(user.getSubject());
    }

    @GetMapping("/progress")
    public AcademicProgressService.Progress getProgress(@AuthenticationPrincipal OidcUser user) {
        return progressService.getProgress(user.getSubject());
    }


    public record SelectPlanRequest(String planCode) {}

    @PutMapping("/plan")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void selectPlan(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody SelectPlanRequest request) {
        progressService.selectPlan(
                user.getSubject(),
                request == null ? null : request.planCode()
        );
    }

    @PutMapping("/progress")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateProgress(@AuthenticationPrincipal OidcUser user,
                               @RequestBody AcademicProgressUpdate request) {
        progressService.updateProgress(user.getSubject(), request);
    }
}
