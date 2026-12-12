package org.foraf.srvc.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.exception.InvalidServiceException;

/**
 * A clinical service offered by the clinic. A service always has a valid code, name, duration, price and
 * specialty reference, so an instance can never hold data the database would reject. Besides its primary
 * specialty it may list other compatible specialties; the primary one is never repeated in that set.
 */
public record OphthalmicService(
        UUID id,
        UUID specialtyId,
        Set<UUID> compatibleSpecialtyIds,
        String code,
        String name,
        String description,
        int durationMinutes,
        BigDecimal price,
        boolean requiresPreparation,
        boolean active,
        String createdBy,
        Instant createdAt,
        Instant updatedAt) {

    public static final int CODE_MAX_LENGTH = 40;
    public static final int NAME_MAX_LENGTH = 150;
    public static final int ACTOR_MAX_LENGTH = 100;
    public static final BigDecimal PRICE_MAX = StandardPrice.MAX;

    public OphthalmicService {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        if (specialtyId == null) {
            throw new InvalidServiceException("Specialty is required");
        }
        compatibleSpecialtyIds = normalizeCompatible(compatibleSpecialtyIds, specialtyId);
        code = requireText(code, "Code is required", CODE_MAX_LENGTH, "Code").toUpperCase(Locale.ROOT);
        name = requireText(name, "Name is required", NAME_MAX_LENGTH, "Name");
        description = description == null || description.isBlank() ? null : description.trim();
        if (durationMinutes <= 0) {
            throw new InvalidServiceException("Duration must be greater than zero minutes");
        }
        if (price == null) {
            throw new InvalidServiceException("Price is required");
        }
        price = price.setScale(2, RoundingMode.HALF_UP);
        if (price.signum() < 0) {
            throw new InvalidServiceException("Price must not be negative");
        }
        if (price.compareTo(PRICE_MAX) > 0) {
            throw new InvalidServiceException("Price must not exceed " + PRICE_MAX.toPlainString());
        }
        createdBy = requireText(createdBy, "Creator is required", ACTOR_MAX_LENGTH, "Creator");
    }

    /** Creates a new service, active by default; {@code price} is the current standard price, which is never stored per service. */
    public static OphthalmicService create(UUID specialtyId, Set<UUID> compatibleSpecialtyIds, String code,
                                           String name, String description, int durationMinutes, BigDecimal price, boolean requiresPreparation,
                                           String createdBy, Instant now) {
        return new OphthalmicService(UUID.randomUUID(), specialtyId, compatibleSpecialtyIds, code, name,
                description, durationMinutes, price, requiresPreparation, true, createdBy, now, now);
    }

    public OphthalmicService withDetails(UUID newSpecialtyId, Set<UUID> newCompatibleSpecialtyIds, String newCode,
                                         String newName, String newDescription, int newDurationMinutes,
                                         boolean newRequiresPreparation, Instant now) {
        return new OphthalmicService(id, newSpecialtyId, newCompatibleSpecialtyIds, newCode, newName,
                newDescription, newDurationMinutes, price, newRequiresPreparation, active, createdBy, createdAt, now);
    }

    public OphthalmicService withActive(boolean newActive, Instant now) {
        return new OphthalmicService(id, specialtyId, compatibleSpecialtyIds, code, name, description,
                durationMinutes, price, requiresPreparation, newActive, createdBy, createdAt, now);
    }

    /** Null means none; the primary specialty and duplicates are dropped, and null ids are rejected. */
    private static Set<UUID> normalizeCompatible(Set<UUID> compatible, UUID primary) {
        if (compatible == null || compatible.isEmpty()) {
            return Set.of();
        }
        Set<UUID> others = new LinkedHashSet<>(compatible);
        if (others.contains(null)) {
            throw new InvalidServiceException("Compatible specialty ids must not be null");
        }
        others.remove(primary);
        return Set.copyOf(others);
    }

    private static String requireText(String value, String requiredMessage, int maxLength, String label) {
        if (value == null || value.isBlank()) {
            throw new InvalidServiceException(requiredMessage);
        }
        String text = value.trim();
        if (text.length() > maxLength) {
            throw new InvalidServiceException(label + " must not exceed " + maxLength + " characters");
        }
        return text;
    }
}
