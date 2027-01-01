package org.foraf.mrec;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class MsMedicalRecordsApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsMedicalRecordsApplication.class, args);
    }
}
