package ar.edu.uba.fiuba.connect.scheduler.infrastructure.controller;

import ar.edu.uba.fiuba.connect.scheduler.application.service.SchedulePlannerService;
import ar.edu.uba.fiuba.connect.scheduler.application.service.SectionOfferService;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulerPreferences;
import ar.edu.uba.fiuba.connect.scheduler.engine.IntervalSchedulerEngine;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SectionOfferResponse;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SchedulerRequest;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SchedulerResponse;
import ar.edu.uba.fiuba.connect.user.application.UserService;
import ar.edu.uba.fiuba.connect.user.domain.Campus;
import ar.edu.uba.fiuba.connect.user.domain.Shift;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/scheduler")
public class SchedulerController {

    private static final int MAX_RETURNED_PLANS = 3;

    private final SchedulePlannerService schedulePlannerService;
    private final SectionOfferService sectionOfferService;
    private final UserService userService;

    public SchedulerController(
            SchedulePlannerService schedulePlannerService,
            SectionOfferService sectionOfferService,
            UserService userService) {
        this.schedulePlannerService = schedulePlannerService;
        this.sectionOfferService = sectionOfferService;
        this.userService = userService;
    }

    @GetMapping("/sections")
    public List<SectionOfferResponse> sections() {
        return sectionOfferService.findAll();
    }

    @PostMapping("/generate-plans")
    public ResponseEntity<SchedulerResponse> generatePlans(
            @AuthenticationPrincipal OidcUser user,
            @RequestBody SchedulerRequest request) {

        SchedulerPreferences preferences = request.preferences();

        if (user != null && preferences != null) {
            try {
                UserService.OnboardingPreferences userPrefs = userService.getPreferences(user.getSubject());
                if (userPrefs != null) {
                    Campus effectiveCampus = preferences.preferredCampus() != null
                            ? preferences.preferredCampus()
                            : userPrefs.campus();

                    Shift effectiveShift = preferences.preferredShift() != null
                            ? preferences.preferredShift()
                            : userPrefs.shift();

                    preferences = new SchedulerPreferences(
                            preferences.blockedIntervals(),
                            effectiveCampus,
                            effectiveShift,
                            preferences.preferredModality(),
                            preferences.preferredProfessors(),
                            preferences.selectedPlanType(),
                            preferences.targetSubjectCount(),
                            preferences.weights(),
                            preferences.requiredSubjectCodes()
                    );
                }
            } catch (Exception ignored) {
            }
        }

        IntervalSchedulerEngine.TopPlansResult result = schedulePlannerService.generateTopPlans(
                request.availableSections(),
                preferences,
                MAX_RETURNED_PLANS
        );

        return ResponseEntity.ok(new SchedulerResponse(result.plans(), result.totalOptionsFound()));
    }
}