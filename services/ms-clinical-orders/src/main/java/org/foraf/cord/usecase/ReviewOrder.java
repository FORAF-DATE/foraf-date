package org.foraf.cord.usecase;

import java.time.Clock;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.usecase.port.OrderEvents;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.Specialists;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ReviewOrder {

    private final OrderAccess access;
    private final OrderRepository orders;
    private final OrderEvents events;
    private final Specialists specialists;
    private final Clock clock;

    public ReviewOrder(OrderAccess access, OrderRepository orders, OrderEvents events, Specialists specialists, Clock clock) {
        this.access = access;
        this.orders = orders;
        this.events = events;
        this.specialists = specialists;
        this.clock = clock;
    }

    @Transactional
    public ClinicalOrder review(UUID orderId, long version, Caller doctor) {
        ClinicalOrder order = access.require(orderId, doctor);
        ClinicalOrder changed = orders.update(expected(order, version).review(specialists.own(doctor.token()), clock.instant()));
        events.add(OrderEvents.REVIEWED, changed);
        return changed;
    }

    /** The result is judged on what was read: if the files changed since, it has to be read again. */
    private static ClinicalOrder expected(ClinicalOrder order, long version) {
        if (order.version() != version) {
            throw new ConflictException("The order changed; open it again");
        }
        return order;
    }
}
