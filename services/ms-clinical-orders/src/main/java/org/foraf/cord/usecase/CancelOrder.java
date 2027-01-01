package org.foraf.cord.usecase;

import java.time.Clock;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.usecase.port.OrderEvents;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.Specialists;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class CancelOrder {

    private final OrderAccess access;
    private final OrderRepository orders;
    private final OrderEvents events;
    private final Specialists specialists;
    private final Clock clock;

    public CancelOrder(OrderAccess access, OrderRepository orders, OrderEvents events, Specialists specialists, Clock clock) {
        this.access = access;
        this.orders = orders;
        this.events = events;
        this.specialists = specialists;
        this.clock = clock;
    }

    @Transactional
    public ClinicalOrder cancel(UUID orderId, String reason, Caller doctor) {
        ClinicalOrder order = access.require(orderId, doctor);
        ClinicalOrder changed = orders.update(order.cancel(specialists.own(doctor.token()), reason, clock.instant()));
        events.add(OrderEvents.CANCELLED, changed);
        return changed;
    }
}
