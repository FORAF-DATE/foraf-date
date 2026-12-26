package org.foraf.appt.application.query;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.foraf.appt.application.port.AppointmentRepository;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.PatientDirectory;
import org.foraf.appt.application.port.PatientMatch;
import org.foraf.appt.application.port.ServiceCatalog;
import org.foraf.appt.application.port.SpecialistDirectory;
import org.foraf.appt.domain.ActorType;
import org.foraf.appt.domain.Appointment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class AppointmentQueryHandler {

    private static final Logger log = LoggerFactory.getLogger(AppointmentQueryHandler.class);

    private final AppointmentRepository appointments;
    private final SpecialistDirectory specialists;
    private final ServiceCatalog catalog;
    private final PatientDirectory patients;

    public AppointmentQueryHandler(AppointmentRepository appointments, SpecialistDirectory specialists,
                                   ServiceCatalog catalog, PatientDirectory patients) {
        this.appointments = appointments;
        this.specialists = specialists;
        this.catalog = catalog;
        this.patients = patients;
    }

    /** @param specialistName and {@code serviceName} are null when their service does not answer */
    public record Named(Appointment appointment, String specialistName, String serviceName) {
    }

    /** A patient only reaches their own appointments; another one is reported as missing. */
    public Appointment require(UUID appointmentId, UUID callerId, ActorType actor) {
        return appointments.findById(appointmentId)
                .filter(found -> actor != ActorType.PATIENT || found.patientId().equals(callerId))
                .orElseThrow(() -> new NotFoundException("The appointment does not exist"));
    }

    public Named detail(UUID appointmentId, UUID callerId, ActorType actor) {
        return view(require(appointmentId, callerId, actor));
    }

    /** The appointment with the names to show, for a caller already allowed to see it. */
    public Named view(Appointment appointment) {
        return named(List.of(appointment)).get(0);
    }

    public List<Named> mine(UUID patientId) {
        return named(appointments.findConfirmedByPatient(patientId));
    }

    public List<PatientMatch> searchPatients(String term) {
        return patients.search(term);
    }

    private List<Named> named(List<Appointment> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> specialistNames = orElse(() -> specialists.names(
                found.stream().map(Appointment::specialistId).collect(Collectors.toSet())), Map.of());
        Map<UUID, String> serviceNames = new HashMap<>();
        found.stream().map(Appointment::serviceId).distinct()
                .forEach(id -> serviceNames.put(id, orElse(() -> catalog.serviceName(id), null)));
        return found.stream()
                .map(appointment -> new Named(appointment, specialistNames.get(appointment.specialistId()),
                        serviceNames.get(appointment.serviceId())))
                .toList();
    }

    /** A missing name must not hide the appointment. */
    private static <T> T orElse(Supplier<T> read, T fallback) {
        try {
            return read.get();
        } catch (RuntimeException unavailable) {
            log.warn("A name could not be read", unavailable);
            return fallback;
        }
    }
}
