package org.foraf.medp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MsMedicalProfessionalsApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsMedicalProfessionalsApplication.class, args);
    }
}
