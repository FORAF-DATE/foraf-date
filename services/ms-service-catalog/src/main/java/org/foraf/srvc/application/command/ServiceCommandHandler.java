package org.foraf.srvc.application.command;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.foraf.srvc.domain.exception.DuplicateServiceException;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.exception.SpecialtyNotFoundException;
import org.foraf.srvc.domain.model.AuditAction;
import org.foraf.srvc.domain.model.OphthalmicService;
import org.foraf.srvc.domain.model.ServiceAuditEntry;
import org.foraf.srvc.domain.model.ServiceChangeEvent;
import org.foraf.srvc.domain.model.ServiceChangeType;
import org.foraf.srvc.domain.model.Specialty;
import org.foraf.srvc.domain.policy.ServiceAuditPolicy;
import org.foraf.srvc.domain.port.in.ChangeServiceStatusCommand;
import org.foraf.srvc.domain.port.in.CreateServiceCommand;
import org.foraf.srvc.domain.port.in.ServiceCommandUseCase;
import org.foraf.srvc.domain.port.in.UpdateServiceCommand;
import org.foraf.srvc.domain.port.out.ServiceAuditRepository;
import org.foraf.srvc.domain.port.out.ServiceRepository;
import org.foraf.srvc.domain.port.out.StandardPriceRepository;
import org.foraf.srvc.domain.port.out.SpecialtyRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Command side: creates, updates and changes the status of services. Each change and its audit entries are
 * written in one transaction, so a rejected change leaves neither the service nor the audit log altered.
 * The change event is published in-process and handled after commit by {@link ServiceChangeDispatcher}.
 */
@Service
public class ServiceCommandHandler implements ServiceCommandUseCase {

    private final ServiceRepository services;
    private final SpecialtyRepository specialties;
    private final ServiceAuditRepository audit;
    private final StandardPriceRepository prices;
    private final ApplicationEventPublisher events;

    public ServiceCommandHandler(ServiceRepository services, SpecialtyRepository specialties,
                                 ServiceAuditRepository audit, StandardPriceRepository prices,
                                 ApplicationEventPublisher events) {
        this.services = services;
        this.specialties = specialties;
        this.audit = audit;
        this.prices = prices;
        this.events = events;
    }

    @Override
    @Transactional
    public OphthalmicService create(CreateServiceCommand command) {
        Instant now = Instant.now();
        OphthalmicService service = OphthalmicService.create(command.specialtyId(), command.compatibleSpecialtyIds(),
                command.code(), command.name(), command.description(), command.durationMinutes(), prices.current().amount(),
                command.requiresPreparation(), command.actor(), now);
        requireActiveSpecialty(service.specialtyId());
        service.compatibleSpecialtyIds().forEach(this::requireActiveSpecialty);
        requireUnique(service);
        services.create(service);
        audit.record(ServiceAuditEntry.of(AuditAction.CREATED, null, service, command.actor(), now));
        events.publishEvent(ServiceChangeEvent.of(ServiceChangeType.CREATED, service, now));
        return service;
    }

    @Override
    @Transactional
    public OphthalmicService update(UpdateServiceCommand command) {
        Instant now = Instant.now();
        OphthalmicService current = find(command.serviceId());
        Set<UUID> compatible = command.compatibleSpecialtyIds() == null
                ? current.compatibleSpecialtyIds() : command.compatibleSpecialtyIds();
        OphthalmicService updated = current.withDetails(command.specialtyId(), compatible, command.code(), command.name(),
                command.description(), command.durationMinutes(), command.requiresPreparation(), now);
        var actions = ServiceAuditPolicy.actionsForUpdate(current, updated);
        if (actions.isEmpty()) {
            return current;
        }
        if (!current.specialtyId().equals(updated.specialtyId())) {
            requireActiveSpecialty(updated.specialtyId());
        }
        updated.compatibleSpecialtyIds().stream()
                .filter(id -> !current.compatibleSpecialtyIds().contains(id))
                .forEach(this::requireActiveSpecialty);
        requireUnique(updated);
        services.update(updated);
        actions.forEach(action ->
                audit.record(ServiceAuditEntry.of(action, current, updated, command.actor(), now)));
        events.publishEvent(ServiceChangeEvent.of(ServiceChangeType.UPDATED, updated, now));
        return updated;
    }

    /** Repeating the current status is a no-op: nothing is written and no audit entry is recorded. */
    @Override
    @Transactional
    public OphthalmicService changeStatus(ChangeServiceStatusCommand command) {
        OphthalmicService current = find(command.serviceId());
        if (current.active() == command.active()) {
            return current;
        }
        Instant now = Instant.now();
        OphthalmicService updated = current.withActive(command.active(), now);
        services.update(updated);
        audit.record(ServiceAuditEntry.of(ServiceAuditPolicy.actionForStatus(command.active()), current,
                updated, command.actor(), now));
        events.publishEvent(ServiceChangeEvent.of(ServiceChangeType.STATUS_CHANGED, updated, now));
        return updated;
    }

    private OphthalmicService find(UUID serviceId) {
        return services.findById(serviceId).orElseThrow(() -> new ServiceNotFoundException(serviceId));
    }

    private void requireActiveSpecialty(UUID specialtyId) {
        specialties.findById(specialtyId).filter(Specialty::active)
                .orElseThrow(() -> new SpecialtyNotFoundException(specialtyId));
    }

    private void requireUnique(OphthalmicService service) {
        if (services.existsByCode(service.code(), service.id())) {
            throw new DuplicateServiceException("code", service.code());
        }
        if (services.existsByName(service.name(), service.id())) {
            throw new DuplicateServiceException("name", service.name());
        }
    }
}
