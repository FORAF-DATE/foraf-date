package org.foraf.srvc.application.command;

import java.time.Instant;
import java.util.UUID;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.model.ServiceChangeType;
import org.foraf.srvc.domain.port.in.ChangeServiceStatusCommand;
import org.foraf.srvc.domain.port.in.ServiceCommandUseCase;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Command side: changes the status of services; a repeated status is a no-op.
 * The change event is published in-process and handled after commit by {@link ServiceChangeDispatcher}.
 */
@Service
public class ServiceCommandHandler implements ServiceCommandUseCase {

    private final ServiceRepository services;
    private final ApplicationEventPublisher events;

    public ServiceCommandHandler(ServiceRepository services, ApplicationEventPublisher events) {
        this.services = services;
        this.events = events;
    }

    /** Repeating the current status is a no-op: nothing is written and no event is published. */
    @Override
    @Transactional
    public OphthalmicService changeStatus(ChangeServiceStatusCommand command) {
        OphthalmicService current = find(command.serviceId());
        if (current.active() == command.active()) {
            return current;
        }
        Instant now = Instant.now();
        OphthalmicService updated = current.withActive(command.active(), now);
        services.updateStatus(updated.id(), updated.active(), updated.updatedAt());
        events.publishEvent(ServiceChangeEvent.of(ServiceChangeType.STATUS_CHANGED, updated, now));
        return updated;
    }

    private OphthalmicService find(UUID serviceId) {
        return services.findById(serviceId).orElseThrow(() -> new ServiceNotFoundException(serviceId));
    }
}
