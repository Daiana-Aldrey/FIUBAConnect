package ar.edu.uba.fiuba.connect.calendar.infrastructure;

import ar.edu.uba.fiuba.connect.calendar.domain.AcademicEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.time.LocalDate;

@Component
public class AcademicEventSeed implements CommandLineRunner {
    private final AcademicEventRepository repository;
    private final ObjectMapper mapper = new ObjectMapper();

    public AcademicEventSeed(AcademicEventRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(String... args) throws Exception {
        JsonNode events = mapper.readTree(new ClassPathResource("academic_events_2026.json").getInputStream());
        for (JsonNode item : events) {
            String title = item.path("title").asText();
            LocalDate start = LocalDate.parse(item.path("start_date").asText());
            LocalDate end = LocalDate.parse(item.path("end_date").asText());
            if (repository.findFirstByTitleAndStartDateAndEndDate(title, start, end).isEmpty()) {
                repository.save(AcademicEvent.create(title, item.path("description").asText(), start, end,
                        item.path("category").asText().toUpperCase()));
            }
        }
    }
}
