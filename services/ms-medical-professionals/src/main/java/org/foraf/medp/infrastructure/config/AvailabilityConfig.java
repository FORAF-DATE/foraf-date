package org.foraf.medp.infrastructure.config;

import java.time.Clock;
import java.time.ZoneId;
import org.foraf.medp.domain.SlotCalculatorDomainService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the slot calculator, the clock it is fed from, and the clinic time zone. */
@Configuration
public class AvailabilityConfig {

    @Bean
    SlotCalculatorDomainService slotCalculator() {
        return new SlotCalculatorDomainService();
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ZoneId clinicZone(ClinicProperties properties) {
        return properties.clinicZone();
    }
}
