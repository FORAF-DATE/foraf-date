package org.foraf.appt.infrastructure.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** The clock carries the clinic's zone, which decides where a day starts. */
@Configuration
@EnableScheduling
public class TimeConfig {

    @Bean
    Clock clock(@Value("${appt.clinic-zone}") ZoneId zone) {
        return Clock.system(zone);
    }
}
