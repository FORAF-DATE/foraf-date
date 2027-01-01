package org.foraf.medp.unit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.AgendaUpdateNotifier;
import org.foraf.medp.application.port.AvailabilityCache;
import org.foraf.medp.application.port.ClinicHoursRepository;
import org.foraf.medp.application.port.ScheduleEventPublisher;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.WeeklyScheduleRepository;
import org.foraf.medp.application.usecase.ClinicHoursHandler;
import org.foraf.medp.domain.ClinicHours;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;
import org.foraf.medp.domain.WeeklySchedule;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class ClinicHoursHandlerUnitTest {

    @Test
    void everyScheduleMovesButOnlyActiveSpecialistsAreAnnounced() {
        ClinicHoursRepository hours = mock(ClinicHoursRepository.class);
        WeeklyScheduleRepository schedules = mock(WeeklyScheduleRepository.class);
        SpecialistRepository specialists = mock(SpecialistRepository.class);
        ScheduleEventPublisher events = mock(ScheduleEventPublisher.class);
        Specialist active = mock(Specialist.class);
        UUID activeId = UUID.randomUUID();
        when(active.id()).thenReturn(activeId);
        when(specialists.search(null, SpecialistStatus.ACTIVE)).thenReturn(List.of(active));
        when(hours.current()).thenReturn(ClinicHours.DEFAULT);
        when(schedules.findAll()).thenReturn(List.of(WeeklySchedule.fullWeek(activeId, ClinicHours.DEFAULT),
                WeeklySchedule.fullWeek(UUID.randomUUID(), ClinicHours.DEFAULT)));

        new ClinicHoursHandler(hours, schedules, specialists, events, mock(AvailabilityCache.class),
                mock(AgendaUpdateNotifier.class), TransactionOperations.withoutTransaction())
                .change(new ClinicHours(LocalTime.of(9, 0), LocalTime.of(17, 0)));

        verify(schedules, org.mockito.Mockito.times(2)).replace(any());
        verify(events).publishHoursChanged(org.mockito.ArgumentMatchers.argThat(s -> s.specialistId().equals(activeId)));
        verify(events, org.mockito.Mockito.times(1)).publishHoursChanged(any());
        verify(events, never()).publishAvailabilityChanged(any());
    }
}
