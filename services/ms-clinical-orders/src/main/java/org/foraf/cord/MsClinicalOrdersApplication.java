package org.foraf.cord;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class MsClinicalOrdersApplication {

    public static void main(String[] args) {
        SpringApplication.run(MsClinicalOrdersApplication.class, args);
    }
}
