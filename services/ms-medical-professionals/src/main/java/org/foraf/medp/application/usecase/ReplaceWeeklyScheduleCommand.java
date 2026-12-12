package org.foraf.medp.application.usecase;

import java.util.List;
import java.util.UUID;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.WeeklySchedule;

public record ReplaceWeeklyScheduleCommand(Caller caller, UUID specialistId,
                                           List<WeeklySchedule.SlotDefinition> slots) {
}
