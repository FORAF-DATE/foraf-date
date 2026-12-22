package org.foraf.medp.domain;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A medical specialist in the directory. A specialist always has a valid profile and at least one specialty. Specialties belong to
 * MS-Service-Catalog, so only their ids are kept here.
 */
public record Specialist(
        UUID id,
        UUID authUserId,
        String fullName,
        String professionalLicenseNumber,
        String contactEmail,
        SpecialistStatus status,
        List<UUID> specialtyIds,
        Set<UUID> serviceIds,
        Instant createdAt,
        Instant updatedAt) {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+$");

    public Specialist {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(authUserId, "authUserId");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        fullName = requireText(fullName, "Full name is required");
        professionalLicenseNumber = normalizeLicenseNumber(professionalLicenseNumber);
        contactEmail = normalizeEmail(contactEmail);
        specialtyIds = specialtyIds == null ? List.of() : specialtyIds.stream().distinct().toList();
        if (specialtyIds.isEmpty()) {
            throw new InvalidSpecialistException("At least one specialty is required");
        }
        serviceIds = serviceIds == null ? Set.of() : Set.copyOf(serviceIds);
    }

    /** Registers a new specialist, active by default. */
    public static Specialist register(UUID authUserId, String fullName, String professionalLicenseNumber,
                                      String contactEmail, List<UUID> specialtyIds, Instant now) {
        return new Specialist(UUID.randomUUID(), authUserId, fullName, professionalLicenseNumber, contactEmail,
                SpecialistStatus.ACTIVE, specialtyIds, Set.of(), now, now);
    }

    public Specialist withProfile(String newFullName, String newLicenseNumber, String newContactEmail,
                                  List<UUID> newSpecialtyIds, Instant now) {
        return new Specialist(id, authUserId, newFullName, newLicenseNumber, newContactEmail, status,
                newSpecialtyIds, serviceIds, createdAt, now);
    }

    public Specialist withStatus(SpecialistStatus newStatus, Instant now) {
        return new Specialist(id, authUserId, fullName, professionalLicenseNumber, contactEmail, newStatus,
                specialtyIds, serviceIds, createdAt, now);
    }

    public Specialist withServices(Set<UUID> newServiceIds) {
        return new Specialist(id, authUserId, fullName, professionalLicenseNumber, contactEmail, status,
                specialtyIds, newServiceIds, createdAt, updatedAt);
    }

    /** A specialist who selected no service attends every service of their specialties. */
    public boolean attends(UUID serviceId) {
        return serviceIds.isEmpty() || serviceIds.contains(serviceId);
    }

    public boolean isActive() {
        return status == SpecialistStatus.ACTIVE;
    }

    /** License numbers are compared trimmed and uppercased. */
    public static String normalizeLicenseNumber(String value) {
        return requireText(value, "Professional license number is required").toUpperCase(Locale.ROOT);
    }

    private static String normalizeEmail(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String email = value.trim();
        if (!EMAIL.matcher(email).matches()) {
            throw new InvalidSpecialistException("Contact email is not valid");
        }
        return email;
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new InvalidSpecialistException(message);
        }
        return value.trim();
    }
}
