package org.foraf.cord.usecase;

import java.time.Clock;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.usecase.port.OrderEvents;
import org.foraf.cord.usecase.port.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ReturnResult {

    private final OrderAccess access;
    private final OrderRepository orders;
    private final OrderEvents events;
    private final Clock clock;

    public ReturnResult(OrderAccess access, OrderRepository orders, OrderEvents events, Clock clock) {
        this.access = access;
        this.orders = orders;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public ClinicalOrder returnResult(UUID orderId, String reason, long version, Caller doctor) {
        ClinicalOrder order = access.require(orderId, doctor);
        ClinicalOrder changed = orders.update(expected(order, version).returnResult(reason, clock.instant()));
        events.add(OrderEvents.RESULT_RETURNED, changed);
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
