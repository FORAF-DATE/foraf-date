package org.foraf.cord.usecase.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface Appointments {

    Appointment find(UUID appointmentId);

    List<Appointment> ofPatient(UUID patientId);

    record Appointment(UUID appointmentId, UUID patientId, UUID specialistId, String specialistName, Instant startAt,
                       String status) {
    }
}
