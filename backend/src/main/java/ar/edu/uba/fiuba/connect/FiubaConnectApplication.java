package ar.edu.uba.fiuba.connect;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FiubaConnectApplication {

    public static void main(String[] args) {
        SpringApplication.run(FiubaConnectApplication.class, args);
    }
}
