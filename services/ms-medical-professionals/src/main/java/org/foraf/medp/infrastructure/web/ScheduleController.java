package org.foraf.medp.infrastructure.web;

import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.foraf.medp.application.usecase.CreateScheduleBlockCommand;
import org.foraf.medp.application.usecase.ReleaseScheduleBlockCommand;
import org.foraf.medp.application.usecase.ReplaceWeeklyScheduleCommand;
import org.foraf.medp.application.usecase.ScheduleCommandHandler;
import org.foraf.medp.domain.WeeklySchedule;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Weekly schedule and schedule block API. Role access (ADMIN and OPHTHALMOLOGIST) is enforced per URL in
 * {@code SecurityConfig}; agenda ownership is enforced by the use cases.
 */
@RestController
@RequestMapping("/api/v1/medical-professionals/specialists/{specialistId}")
public class ScheduleController {

    private final ScheduleCommandHandler commands;

    public ScheduleController(ScheduleCommandHandler commands) {
        this.commands = commands;
    }

    @PutMapping("/schedules")
    public WeeklyScheduleResponse replaceSchedule(@PathVariable UUID specialistId,
                                                  @Valid @RequestBody ReplaceScheduleRequest request,
                                                  Authentication authentication) {
        return WeeklyScheduleResponse.from(commands.replaceWeeklySchedule(new ReplaceWeeklyScheduleCommand(
                CallerResolver.from(authentication), specialistId,
                request.schedules().stream()
                        .map(slot -> new WeeklySchedule.SlotDefinition(slot.dayOfWeek(), slot.startTime(),
                                slot.endTime()))
                        .toList())));
    }

    @PostMapping("/blocks")
    public ResponseEntity<ScheduleBlockResponse> createBlock(@PathVariable UUID specialistId,
                                                             @Valid @RequestBody CreateBlockRequest request,
                                                             Authentication authentication) {
        ScheduleBlockResponse created = ScheduleBlockResponse.from(commands.createBlock(
                new CreateScheduleBlockCommand(CallerResolver.from(authentication), specialistId,
                        request.blockType(), request.startAt(), request.endAt(), request.reason())));
        return ResponseEntity.created(URI.create(
                "/api/v1/medical-professionals/specialists/" + specialistId + "/blocks/" + created.id()))
                .body(created);
    }

    @DeleteMapping("/blocks/{blockId}")
    public ScheduleBlockResponse releaseBlock(@PathVariable UUID specialistId, @PathVariable UUID blockId,
                                              Authentication authentication) {
        return ScheduleBlockResponse.from(commands.releaseBlock(
                new ReleaseScheduleBlockCommand(CallerResolver.from(authentication), specialistId, blockId)));
    }
}
