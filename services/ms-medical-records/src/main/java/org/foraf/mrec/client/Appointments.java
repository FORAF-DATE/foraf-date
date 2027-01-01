package org.foraf.mrec.client;

import java.util.List;
import java.util.UUID;
import org.foraf.mrec.model.AppointmentSummary;

public interface Appointments {

    AppointmentSummary find(UUID appointmentId);

    /** The appointments the patient confirmed at some point, newest first. */
    List<AppointmentSummary> ofPatient(UUID patientId);
}
