package org.foraf.cord.usecase;

import java.util.Set;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ForbiddenException;
import org.foraf.cord.domain.NotFoundException;
import org.foraf.cord.usecase.port.Appointments;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.Specialists;
import org.springframework.stereotype.Component;

/** Who may reach an order: its patient, or an ophthalmologist who issued it or attends the patient. */
@Component
public class OrderAccess {

    private static final Set<String> NOT_ATTENDING = Set.of("CANCELLED", "NO_SHOW");

    private final OrderRepository orders;
    private final Appointments appointments;
    private final Specialists specialists;

    public OrderAccess(OrderRepository orders, Appointments appointments, Specialists specialists) {
        this.orders = orders;
        this.appointments = appointments;
        this.specialists = specialists;
    }

    /** Another patient's order does not exist for the caller. */
    public ClinicalOrder require(UUID orderId, Caller caller) {
        ClinicalOrder order = orders.find(orderId).orElseThrow(OrderAccess::missing);
        if (caller.patient()) {
            if (!order.patientId().equals(caller.accountId())) {
                throw missing();
            }
            return order;
        }
        UUID specialist = specialists.own(caller.token());
        if (!order.specialistId().equals(specialist) && !attends(specialist, order.patientId())) {
            throw new ForbiddenException("The patient is not attended by this ophthalmologist");
        }
        return order;
    }

    public boolean attends(UUID specialistId, UUID patientId) {
        return appointments.ofPatient(patientId).stream().anyMatch(found ->
                found.specialistId().equals(specialistId) && !NOT_ATTENDING.contains(found.status()));
    }

    private static NotFoundException missing() {
        return new NotFoundException("The order does not exist");
    }
}
