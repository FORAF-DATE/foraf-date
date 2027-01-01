package org.foraf.medp.infrastructure.web;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalTime;
import org.foraf.medp.application.usecase.ClinicHoursHandler;
import org.foraf.medp.domain.ClinicHours;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Staff read the clinic's hours and the administrator changes them; roles are enforced in {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/v1/medical-professionals/clinic-hours")
public class ClinicHoursController {

    private final ClinicHoursHandler hours;

    public ClinicHoursController(ClinicHoursHandler hours) {
        this.hours = hours;
    }

    @GetMapping
    public Hours current() {
        return Hours.from(hours.current());
    }

    @PutMapping
    public Hours change(@Valid @RequestBody Hours request) {
        return Hours.from(hours.change(new ClinicHours(request.opening(), request.closing())));
    }

    public record Hours(@NotNull @JsonFormat(pattern = "HH:mm") LocalTime opening,
                        @NotNull @JsonFormat(pattern = "HH:mm") LocalTime closing) {

        static Hours from(ClinicHours hours) {
            return new Hours(hours.opening(), hours.closing());
        }
    }
}
