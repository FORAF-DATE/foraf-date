package org.foraf.medp.infrastructure.config;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** The clinic's time zone, in which weekly schedules and the dates of slot queries are interpreted. */
@ConfigurationProperties(prefix = "medp")
public record ClinicProperties(ZoneId clinicZone) {
}
