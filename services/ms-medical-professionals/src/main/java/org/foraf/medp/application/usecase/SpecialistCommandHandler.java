package org.foraf.medp.application.usecase;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.application.port.SpecialtyRepository;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.Specialty;
import org.foraf.medp.domain.SpecialtyNotFoundException;
import org.springframework.stereotype.Service;

/** Command side: registers specialists, updates their profile, and changes their status. */
@Service
public class SpecialistCommandHandler {

    private final SpecialistRepository specialists;
    private final SpecialtyRepository specialties;

    public SpecialistCommandHandler(SpecialistRepository specialists, SpecialtyRepository specialties) {
        this.specialists = specialists;
        this.specialties = specialties;
    }

    public Specialist register(RegisterSpecialistCommand command) {
        Specialist specialist = Specialist.register(command.authUserId(), command.fullName(),
                command.professionalLicenseNumber(), command.contactEmail(),
                resolveSpecialties(command.specialtyIds()), Instant.now());
        specialists.create(specialist);
        return specialist;
    }

    public Specialist update(UpdateSpecialistCommand command) {
        Specialist current = find(command.specialistId());
        Specialist updated = current.withProfile(command.fullName(), command.professionalLicenseNumber(),
                command.contactEmail(), resolveSpecialties(command.specialtyIds()), Instant.now());
        specialists.update(updated);
        return updated;
    }

    public Specialist changeStatus(ChangeSpecialistStatusCommand command) {
        Specialist updated = find(command.specialistId()).withStatus(command.status(), Instant.now());
        specialists.update(updated);
        return updated;
    }

    private Specialist find(UUID specialistId) {
        return specialists.findById(specialistId).orElseThrow(() -> new SpecialistNotFoundException(specialistId));
    }

    /** Every requested specialty must exist and be active. */
    private List<Specialty> resolveSpecialties(Set<UUID> specialtyIds) {
        if (specialtyIds == null || specialtyIds.isEmpty()) {
            return List.of();
        }
        List<Specialty> found = specialties.findByIds(specialtyIds).stream().filter(Specialty::active).toList();
        Collection<UUID> missing = specialtyIds.stream()
                .filter(id -> found.stream().noneMatch(specialty -> specialty.id().equals(id)))
                .toList();
        if (!missing.isEmpty()) {
            throw new SpecialtyNotFoundException(missing);
        }
        return found;
    }
}
