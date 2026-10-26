package ar.edu.uba.fiuba.connect.scheduler.infrastructure.controller;

import ar.edu.uba.fiuba.connect.scheduler.application.service.SchedulePlannerService;
import ar.edu.uba.fiuba.connect.scheduler.application.service.SectionOfferService;
import ar.edu.uba.fiuba.connect.scheduler.domain.SchedulePlan;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SectionOfferResponse;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SchedulerRequest;
import ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto.SchedulerResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.ResponseEntity;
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

    public SchedulerController(
            SchedulePlannerService schedulePlannerService,
            SectionOfferService sectionOfferService) {
        this.schedulePlannerService = schedulePlannerService;
        this.sectionOfferService = sectionOfferService;
    }

    @GetMapping("/sections")
    public List<SectionOfferResponse> sections() {
        return sectionOfferService.findAll();
    }

    @PostMapping("/generate-plans")
    public ResponseEntity<SchedulerResponse> generatePlans(@RequestBody SchedulerRequest request) {
        List<SchedulePlan> plans = schedulePlannerService.generatePlans(
                request.availableSections(),
                request.preferences()
        );

        return ResponseEntity.ok(SchedulerResponse.from(plans, MAX_RETURNED_PLANS));
    }
}