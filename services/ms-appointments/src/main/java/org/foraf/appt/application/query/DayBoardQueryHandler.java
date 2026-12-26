package org.foraf.appt.application.query;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.PatientDirectory;
import org.foraf.appt.application.port.SpecialistDirectory;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** What the clinic sees of one day. */
@Service
public class DayBoardQueryHandler {

    private static final Logger log = LoggerFactory.getLogger(DayBoardQueryHandler.class);
    private static final int NAMES_PER_CALL = 100;

    private final AppointmentRepository appointments;
    private final AppointmentQueryHandler queries;
    private final PatientDirectory patients;
    private final SpecialistDirectory specialists;
    private final Clock clock;

    public DayBoardQueryHandler(AppointmentRepository appointments, AppointmentQueryHandler queries,
                                PatientDirectory patients, SpecialistDirectory specialists, Clock clock) {
        this.appointments = appointments;
        this.queries = queries;
        this.patients = patients;
        this.specialists = specialists;
        this.clock = clock;
    }

    public record Entry(AppointmentQueryHandler.Named named, String patientName) {
    }

    public UUID ownSpecialistId(String bearerToken) {
        return specialists.ownSpecialistId(bearerToken);
    }

    /** @param specialistId and {@code status} are null to include all of them */
    public List<Entry> dayBoard(LocalDate date, UUID specialistId, AppointmentStatus status) {
        return entries(on(date, specialistId).stream()
                .filter(found -> status == null || found.status() == status)
                .toList());
    }

    public List<Entry> waitingQueue(LocalDate date, UUID specialistId) {
        return entries(on(date, specialistId).stream()
                .filter(found -> found.status() == AppointmentStatus.CHECKED_IN)
                .sorted(Comparator.comparing(Appointment::checkedInAt))
                .toList());
    }

    /** Appointments the clinic has to move, for staff to contact the patient. */
    public List<Entry> flagged() {
        return entries(appointments.findFlagged());
    }

    private List<Appointment> on(LocalDate date, UUID specialistId) {
        Instant from = date.atStartOfDay(clock.getZone()).toInstant();
        Instant to = date.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        return appointments.findConfirmedStarting(from, to).stream()
                .filter(found -> specialistId == null || found.specialistId().equals(specialistId))
                .toList();
    }

    private List<Entry> entries(List<Appointment> found) {
        Map<UUID, String> names = patientNames(found);
        return queries.named(found).stream()
                .map(named -> new Entry(named, names.get(named.appointment().patientId())))
                .toList();
    }

    private Map<UUID, String> patientNames(List<Appointment> found) {
        List<UUID> ids = new ArrayList<>(found.stream().map(Appointment::patientId).distinct().toList());
        Map<UUID, String> names = new HashMap<>();
        try {
            for (int start = 0; start < ids.size(); start += NAMES_PER_CALL) {
                names.putAll(patients.names(
                        Set.copyOf(ids.subList(start, Math.min(start + NAMES_PER_CALL, ids.size())))));
            }
        } catch (RuntimeException unavailable) {
            log.warn("The names of the patients could not be read", unavailable);
        }
        return names;
    }
}
