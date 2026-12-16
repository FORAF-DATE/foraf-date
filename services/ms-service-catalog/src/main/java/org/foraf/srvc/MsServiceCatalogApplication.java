package org.foraf.srvc;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MsServiceCatalogApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsServiceCatalogApplication.class, args);
    }
}
