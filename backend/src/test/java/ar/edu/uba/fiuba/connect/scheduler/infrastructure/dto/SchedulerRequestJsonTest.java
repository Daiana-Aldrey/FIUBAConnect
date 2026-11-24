package ar.edu.uba.fiuba.connect.scheduler.infrastructure.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SchedulerRequestJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void deserializesRequiredSubjectCodes() throws Exception {
        String json = """
                {"availableSections": [], "preferences": {
                  "blockedIntervals": [], "preferredCampus": null, "preferredModality": null,
                  "preferredProfessors": {}, "selectedPlanType": "COMPACTO", "targetSubjectCount": 4,
                  "requiredSubjectCodes": ["CB100", "CB001"], "weights": null}}
                """;
        SchedulerRequest request = mapper.readValue(json, SchedulerRequest.class);
        assertEquals(List.of("CB100", "CB001"), request.preferences().requiredSubjectCodes());
        assertEquals(4, request.preferences().targetSubjectCount());
    }

    @Test
    void missingRequiredSubjectCodesDefaultsToEmpty() throws Exception {
        String json = """
                {"availableSections": [], "preferences": {
                  "blockedIntervals": [], "selectedPlanType": "EQUILIBRADO", "targetSubjectCount": 2}}
                """;
        SchedulerRequest request = mapper.readValue(json, SchedulerRequest.class);
        assertEquals(List.of(), request.preferences().requiredSubjectCodes());
    }
}
