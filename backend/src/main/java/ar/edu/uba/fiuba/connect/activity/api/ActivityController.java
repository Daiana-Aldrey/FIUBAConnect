package ar.edu.uba.fiuba.connect.activity.api;

import ar.edu.uba.fiuba.connect.activity.application.ActivityService;
import ar.edu.uba.fiuba.connect.activity.api.ActivityItemDto;
import ar.edu.uba.fiuba.connect.activity.api.ActivityPageResponse;
import ar.edu.uba.fiuba.connect.forum.application.ForumAccessService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/activity")
public class ActivityController {

    private final ActivityService activityService;
    private final ForumAccessService access;

    public ActivityController(ActivityService activityService, ForumAccessService access) {
        this.activityService = activityService;
        this.access = access;
    }

    @GetMapping
    public ActivityPageResponse<ActivityItemDto> getActivity(
            @AuthenticationPrincipal OidcUser user,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String type
    ) {
        var appUser = access.requireCompleted(user.getSubject());
        return activityService.getActivity(appUser.getId(), page, size, type);
    }
}
