package org.foraf.medp.application.usecase;

import java.util.List;
import java.util.UUID;
import org.foraf.medp.application.port.SpecialistRepository;
import org.foraf.medp.domain.Specialist;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.springframework.stereotype.Service;

/** Query side: fetches a specialist by ID and lists the directory with optional filters. */
@Service
public class SpecialistQueryHandler {

    private final SpecialistRepository specialists;

    public SpecialistQueryHandler(SpecialistRepository specialists) {
        this.specialists = specialists;
    }

    /** When {@code activeOnly} is set, an inactive specialist is reported as not found. */
    public Specialist get(UUID specialistId, boolean activeOnly) {
        return specialists.findById(specialistId)
                .filter(specialist -> !activeOnly || specialist.isActive())
                .orElseThrow(() -> new SpecialistNotFoundException(specialistId));
    }

    public List<Specialist> list(ListSpecialistsQuery query) {
        return specialists.search(query.specialtyId(), query.status());
    }
}
