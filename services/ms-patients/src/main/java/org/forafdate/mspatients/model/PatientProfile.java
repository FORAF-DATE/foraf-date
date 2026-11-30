package org.forafdate.mspatients.model;

import java.time.LocalDate;
import java.util.UUID;

public record PatientProfile(UUID id, String fullName, String identificationNumber,
        LocalDate birthDate, String whatsappNumber, String contactEmail, String address) {
}
