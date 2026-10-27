package ar.edu.uba.fiuba.connect.config;

import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

// En desarrollo, realinea los checksums de migraciones ya aplicadas que se
// corrigieron después (ej. V20261024140000) antes de migrar, para no tener que resetear la base.
@Configuration
@Profile("dev")
public class FlywayDevConfig {

    @Bean
    public FlywayMigrationStrategy repairThenMigrate() {
        return flyway -> {
            flyway.repair();
            flyway.migrate();
        };
    }
}
