package org.foraf.appt.application.query;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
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
import org.foraf.appt.domain.ClinicCancellation;
import org.foraf.appt.domain.Appointment;
import org.foraf.appt.domain.AppointmentStatus;
import org.foraf.appt.domain.PaymentStatus;
import org.foraf.appt.domain.AppointmentRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AppointmentQueryHandler {

    private static final Logger log = LoggerFactory.getLogger(AppointmentQueryHandler.class);

    private final AppointmentRepository appointments;
    private final SpecialistDirectory specialists;
    private final ServiceCatalog catalog;
    private final PatientDirectory patients;
    private final Clock clock;
    private final boolean paymentRequired;

    public AppointmentQueryHandler(AppointmentRepository appointments, SpecialistDirectory specialists,
                                   ServiceCatalog catalog, PatientDirectory patients, Clock clock,
                                   @Value("${appt.payment.required}") boolean paymentRequired) {
        this.paymentRequired = paymentRequired;
        this.appointments = appointments;
        this.specialists = specialists;
        this.catalog = catalog;
        this.patients = patients;
        this.clock = clock;
    }

    /** @param specialistName and {@code serviceName} are null when their service does not answer */
    /** Whether a slot being booked can already not be changed, to say it before it is booked. */
    public ChangeDeadline changeDeadline(Appointment hold) {
        AppointmentRules rules = appointments.rules();
        return new ChangeDeadline((int) rules.changeDeadline().toHours(),
                rules.deadlinePassed(hold.slot().start(), clock.instant()));
    }

    public record ChangeDeadline(int hours, boolean passed) {
    }

    public record Named(Appointment appointment, String specialistName, String serviceName, int changeDeadlineHours,
                        boolean deadlinePassed, boolean reschedulesExhausted, PaymentStatus paymentStatus,
                        Long holdSecondsLeft, ClinicCancellation clinicCancellation) {
    }

    /** A patient only reaches their own appointments; another one is reported as missing. */
    public Appointment require(UUID appointmentId, UUID callerId, ActorType actor) {
        return appointments.findById(appointmentId)
                .filter(found -> actor != ActorType.PATIENT || found.patientId().equals(callerId))
                .orElseThrow(() -> new NotFoundException("The appointment does not exist"));
    }

    /** @param service and {@code specialist} are null when their service does not answer */
    public record ReceiptDetails(String service, String specialist, Instant startAt) {
    }

    /** For the receipt MS-Payments issues. */
    public ReceiptDetails receiptDetails(UUID appointmentId) {
        Named found = view(appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("The appointment does not exist")));
        return new ReceiptDetails(found.serviceName(), found.specialistName(), found.appointment().slot().start());
    }

    /** What MS-Medical-Records needs of an appointment; the names are null when their service does not answer. */
    public record ClinicalContext(UUID appointmentId, UUID patientId, UUID specialistId, String serviceName,
                                  String specialistName, Instant startAt, AppointmentStatus status) {
    }

    public ClinicalContext clinicalContext(UUID appointmentId) {
        return clinical(view(appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("The appointment does not exist"))));
    }

    public List<ClinicalContext> clinicalHistory(UUID patientId) {
        return named(appointments.findConfirmedByPatient(patientId)).stream()
                .map(AppointmentQueryHandler::clinical).toList();
    }

    private static ClinicalContext clinical(Named found) {
        Appointment appointment = found.appointment();
        return new ClinicalContext(appointment.id(), appointment.patientId(), appointment.specialistId(),
                found.serviceName(), found.specialistName(), appointment.slot().start(), appointment.status());
    }

    public Named detail(UUID appointmentId, UUID callerId, ActorType actor) {
        return view(require(appointmentId, callerId, actor));
    }

    /** The appointment with the names to show, for a caller already allowed to see it. */
    public Named view(Appointment appointment) {
        return named(List.of(appointment)).get(0);
    }

    public List<Named> mine(UUID patientId) {
        List<Appointment> found = new ArrayList<>(appointments.findConfirmedByPatient(patientId));
        // A slot still held is waiting for its payment, so it can be paid from here.
        if (paymentRequired) {
            found.addAll(0, appointments.findLiveHoldsByPatient(patientId, clock.instant()));
        }
        return named(found);
    }

    public List<PatientMatch> searchPatients(String term) {
        return patients.search(term);
    }

    List<Named> named(List<Appointment> found) {
        if (found.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> specialistNames = orElse(() -> specialists.names(
                found.stream().map(Appointment::specialistId).collect(Collectors.toSet())), Map.of());
        Map<UUID, String> serviceNames = new HashMap<>();
        found.stream().map(Appointment::serviceId).distinct()
                .forEach(id -> serviceNames.put(id, orElse(() -> catalog.serviceName(id), null)));
        AppointmentRules rules = appointments.rules();
        Map<UUID, PaymentStatus> payments =
                appointments.findPaymentStatuses(found.stream().map(Appointment::id).toList());
        Map<UUID, ClinicCancellation> cancelledByClinic =
                appointments.findClinicCancellations(found.stream().map(Appointment::id).toList());
        Instant now = clock.instant();
        return found.stream()
                .map(appointment -> new Named(appointment, specialistNames.get(appointment.specialistId()),
                        serviceNames.get(appointment.serviceId()), (int) rules.changeDeadline().toHours(),
                        !appointment.movedForTheClinic() && rules.deadlinePassed(appointment.slot().start(), now),
                        appointment.reschedulesExhausted(rules), payments.get(appointment.id()),
                        appointment.status() == AppointmentStatus.HELD
                                ? Math.max(0, Duration.between(now, appointment.holdExpiresAt()).toSeconds()) : null,
                        cancelledByClinic.get(appointment.id())))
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
