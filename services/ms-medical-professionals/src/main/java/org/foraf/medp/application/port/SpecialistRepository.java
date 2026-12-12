package org.foraf.medp.application.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistStatus;

public interface SpecialistRepository {

    /**
     * Persists a new specialist with its specialties atomically.
     *
     * @throws org.foraf.medp.domain.DuplicateLicenseNumberException if the license number is taken
     * @throws org.foraf.medp.domain.SpecialistAlreadyRegisteredException if the auth user already has a profile
     */
    void create(Specialist specialist);

    /**
     * Replaces the profile, status, and specialties of an existing specialist atomically.
     *
     * @throws org.foraf.medp.domain.SpecialistNotFoundException if the specialist does not exist
     * @throws org.foraf.medp.domain.DuplicateLicenseNumberException if the license number belongs to another specialist
     */
    void update(Specialist specialist);

    Optional<Specialist> findById(UUID id);

    /** The profile bound to an account; an account has at most one. */
    Optional<Specialist> findByAuthUserId(UUID authUserId);

    /** Lists specialists ordered by name; a {@code null} filter is not applied. */
    List<Specialist> search(UUID specialtyId, SpecialistStatus status);
}
