package ar.edu.uba.fiuba.connect.reviews.community;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.slf4j.LoggerFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import static ar.edu.uba.fiuba.connect.reviews.community.GuideModel.*;

@Service
public class CommunityGuideSource {
    private final Supplier<String> fetch;
    private final Clock clock;
    private final GuideParser parser = new GuideParser();
    private Document cached;
    private Instant fetchedAt;
    private Instant nextAttempt = Instant.MIN;
    private boolean failed;
    @Autowired public CommunityGuideSource(GuideHttpClient client) { this(client::fetch, Clock.systemUTC()); }
    CommunityGuideSource(Supplier<String> fetch, Clock clock) { this.fetch = fetch; this.clock = clock; }
    public synchronized Snapshot read() {
        Instant now = clock.instant();
        if (!now.isBefore(nextAttempt)) {
            try {
                Document fresh = parser.parse(fetch.get());
                cached = fresh; fetchedAt = clock.instant(); failed = false;
                nextAttempt = fetchedAt.plus(Duration.ofMinutes(5));
            } catch (RuntimeException exception) {
                failed = true; nextAttempt = clock.instant().plusSeconds(60);
                LoggerFactory.getLogger(CommunityGuideSource.class).warn("No se pudo actualizar la guía comunitaria ({})", exception.getClass().getSimpleName());
            }
        }
        if (cached == null || clock.instant().isAfter(fetchedAt.plus(Duration.ofHours(24))))
            return new Snapshot("unavailable", fetchedAt, null);
        return new Snapshot(failed ? "stale" : "available", fetchedAt, cached);
    }
}
