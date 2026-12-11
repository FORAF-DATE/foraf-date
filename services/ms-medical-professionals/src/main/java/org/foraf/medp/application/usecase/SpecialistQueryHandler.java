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

    public Specialist get(UUID specialistId) {
        return specialists.findById(specialistId).orElseThrow(() -> new SpecialistNotFoundException(specialistId));
    }

    public List<Specialist> list(ListSpecialistsQuery query) {
        return specialists.search(query.specialtyId(), query.status());
    }
}
