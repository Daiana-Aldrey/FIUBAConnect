package ar.edu.uba.fiuba.connect.forum.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * Solo en desarrollo: carga publicaciones de demostración en los foros (ver {@value #RESOURCE})
 * si todavía no están, para poder mostrar los foros, la búsqueda y el contenido relacionado
 * después de recrear la base. Corre después de {@link ForumCatalogSeed}, que crea foros, temas y cátedras.
 */
@Component
@Profile("dev")
@Order(30)
public class ForumDemoSeed implements CommandLineRunner {

    static final String RESOURCE = "dev/forum_demo_data.sql";
    private static final Logger LOGGER = LoggerFactory.getLogger(ForumDemoSeed.class);

    private final JdbcTemplate db;
    private final TransactionTemplate transaction;

    public ForumDemoSeed(JdbcTemplate db, TransactionTemplate transaction) {
        this.db = db;
        this.transaction = transaction;
    }

    @Override
    public void run(String... args) {
        Integer existing = db.queryForObject("SELECT COUNT(*) FROM users WHERE google_id LIKE 'demo-foros-%'", Integer.class);
        if (existing != null && existing > 0) return;
        String sql;
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer " + RESOURCE, e);
        }
        transaction.executeWithoutResult(status -> db.execute(sql));
        LOGGER.info("Datos de demostración de foros cargados desde {}.", RESOURCE);
    }
}
