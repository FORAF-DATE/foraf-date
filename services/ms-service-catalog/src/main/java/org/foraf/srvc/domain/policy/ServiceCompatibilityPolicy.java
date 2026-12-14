package org.foraf.srvc.domain.policy;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.foraf.srvc.domain.model.CompatibilityResult;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.RejectionReason;
import org.foraf.srvc.domain.model.SpecialistSummary;

/**
 * Decides whether a specialist can perform a service: the service must exist and be active, the specialist must
 * exist and be active, and the specialist must hold the service's primary specialty or one of its compatible ones.
 * Checks run in that order, so the service is rejected before any specialist data is needed.
 */
public final class ServiceCompatibilityPolicy {

    private ServiceCompatibilityPolicy() {
    }

    /** The rejection caused by the service alone, if any. */
    public static Optional<RejectionReason> checkService(OphthalmicService service) {
        if (service == null) {
            return Optional.of(RejectionReason.SERVICE_NOT_FOUND);
        }
        return service.active() ? Optional.empty() : Optional.of(RejectionReason.SERVICE_INACTIVE);
    }

    /** Evaluates an existing, active service against a specialist, which is null when it does not exist. */
    public static CompatibilityResult evaluate(OphthalmicService service, SpecialistSummary specialist) {
        Optional<RejectionReason> serviceRejection = checkService(service);
        if (serviceRejection.isPresent()) {
            return CompatibilityResult.rejected(serviceRejection.get(), service);
        }
        if (specialist == null) {
            return CompatibilityResult.rejected(RejectionReason.SPECIALIST_NOT_FOUND, service);
        }
        if (!specialist.active()) {
            return CompatibilityResult.rejected(RejectionReason.SPECIALIST_INACTIVE, service);
        }
        if (!matches(service, specialist.specialtyIds())) {
            return CompatibilityResult.rejected(RejectionReason.SPECIALTY_MISMATCH, service);
        }
        return isSelected(service, specialist)
                ? CompatibilityResult.ok(service)
                : CompatibilityResult.rejected(RejectionReason.SERVICE_NOT_SELECTED, service);
    }

    /** A specialist who selected no service attends every service of their specialties. */
    public static boolean isSelected(OphthalmicService service, SpecialistSummary specialist) {
        return specialist.serviceIds().isEmpty() || specialist.serviceIds().contains(service.id());
    }

    /** True when any of the specialties is the service's primary or one of its compatible specialties. */
    public static boolean matches(OphthalmicService service, Collection<UUID> specialtyIds) {
        return specialtyIds.stream().anyMatch(id ->
                id.equals(service.specialtyId()) || service.compatibleSpecialtyIds().contains(id));
    }
}
