package org.foraf.medp.application.usecase;

import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.domain.Caller;
import org.foraf.medp.domain.CallerRole;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialistStatus;
import org.springframework.stereotype.Service;

/**
 * Query side of the directory. An administrator sees every specialist, a patient only the active ones, and an
 * ophthalmologist only their own profile: they can neither list the directory nor read another specialist.
 */
@Service
public class SpecialistQueryHandler {

    private final SpecialistRepository specialists;

    public SpecialistQueryHandler(SpecialistRepository specialists) {
        this.specialists = specialists;
    }

    /** An inactive specialist is reported as not found to a patient; an ophthalmologist may only read their own. */
    public Specialist get(Caller caller, UUID specialistId) {
        Specialist specialist = specialists.findById(specialistId)
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
        switch (caller.role()) {
            case PATIENT -> {
                if (!specialist.isActive()) {
                    throw new SpecialistNotFoundException(specialistId);
                }
            }
            case OPHTHALMOLOGIST -> {
                if (!specialist.authUserId().equals(caller.userId())) {
                    throw ProfileAccessDeniedException.forReading(specialistId);
                }
            }
            case ADMIN -> { }
        }
        return specialist;
    }

    /** The profile bound to the caller's account; only an ophthalmologist has one. */
    public Specialist own(Caller caller) {
        if (caller.role() != CallerRole.OPHTHALMOLOGIST) {
            throw new ProfileAccessDeniedException("Only an ophthalmologist has an own specialist profile");
        }
        return specialists.findByAuthUserId(caller.userId())
                .orElseThrow(() -> SpecialistNotFoundException.forAccount(caller.userId()));
    }

    /** A patient always gets the active specialists only, whatever status is requested. */
    public List<Specialist> list(Caller caller, ListSpecialistsQuery query) {
        if (caller.role() == CallerRole.OPHTHALMOLOGIST) {
            throw new ProfileAccessDeniedException("Not allowed to list the specialist directory");
        }
        SpecialistStatus status = caller.role() == CallerRole.PATIENT ? SpecialistStatus.ACTIVE : query.status();
        return specialists.search(query.specialtyId(), status);
    }
}
