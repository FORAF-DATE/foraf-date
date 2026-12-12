package org.foraf.srvc.application.query;

import java.util.List;
import java.util.UUID;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.Specialty;
import org.foraf.srvc.domain.port.in.ServiceQueryUseCase;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.SpecialtyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Query side: reads services and specialties, hiding inactive ones unless the caller may see them. */
@Service
@Transactional(readOnly = true)
public class ServiceQueryHandler implements ServiceQueryUseCase {

    private final ServiceRepository services;
    private final SpecialtyRepository specialties;

    public ServiceQueryHandler(ServiceRepository services, SpecialtyRepository specialties) {
        this.services = services;
        this.specialties = specialties;
    }

    @Override
    public OphthalmicService getService(UUID serviceId, boolean includeInactive) {
        return services.findById(serviceId)
                .filter(service -> includeInactive || service.active())
                .orElseThrow(() -> new ServiceNotFoundException(serviceId));
    }

    @Override
    public List<OphthalmicService> listServices(boolean includeInactive) {
        return services.findAll(includeInactive);
    }

    @Override
    public List<Specialty> listSpecialties(boolean includeInactive) {
        return specialties.findAll(includeInactive);
    }
}
