package ar.edu.uba.fiuba.connect.calendar.infrastructure;

import ar.edu.uba.fiuba.connect.calendar.domain.AcademicEvent;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.time.LocalTime;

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
                // start_time y end_time son opcionales en el JSON ("HH:mm"); sin ellos dura todo el día
                LocalTime startTime = item.hasNonNull("start_time") ? LocalTime.parse(item.get("start_time").asText()) : null;
                LocalTime endTime = item.hasNonNull("end_time") ? LocalTime.parse(item.get("end_time").asText()) : null;
                repository.save(AcademicEvent.create(title, item.path("description").asText(), start, end,
                        startTime, endTime, item.path("category").asText().toUpperCase(),
                        location(item, title)));
            }
        }
    }

    private static String location(JsonNode item, String title) {
        String location = item.path("location").asText("").trim();
        if (location.isEmpty()) throw new IllegalStateException("El evento \"" + title + "\" no tiene location");
        return location;
    }
}
