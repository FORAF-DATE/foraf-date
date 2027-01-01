package org.foraf.cord.usecase;

import java.util.List;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ForbiddenException;
import org.foraf.cord.domain.NotFoundException;
import org.foraf.cord.domain.OrderFile;
import org.foraf.cord.usecase.port.OrderRepository;
import org.foraf.cord.usecase.port.Specialists;
import org.springframework.stereotype.Component;

@Component
public class QueryOrders {

    private final OrderAccess access;
    private final OrderRepository orders;
    private final Specialists specialists;

    public QueryOrders(OrderAccess access, OrderRepository orders, Specialists specialists) {
        this.access = access;
        this.orders = orders;
        this.specialists = specialists;
    }

    /** An order with the files that were checked. */
    public record Detail(ClinicalOrder order, List<OrderFile> files) {
    }

    public List<Detail> own(Caller patient) {
        return detailed(orders.ofPatient(patient.accountId()));
    }

    public List<Detail> ofPatient(UUID patientId, Caller doctor) {
        UUID specialist = specialists.own(doctor.token());
        List<ClinicalOrder> found = orders.ofPatient(patientId);
        if (!access.attends(specialist, patientId)) {
            found = found.stream().filter(order -> order.specialistId().equals(specialist)).toList();
            if (found.isEmpty()) {
                throw new ForbiddenException("The patient is not attended by this ophthalmologist");
            }
        }
        return detailed(found);
    }

    public List<Detail> pendingReview(Caller doctor) {
        return detailed(orders.pendingReview(specialists.own(doctor.token())));
    }

    public Detail one(UUID orderId, Caller caller) {
        return detail(access.require(orderId, caller));
    }

    /** What anyone with the code may learn. */
    public record Verification(String type, java.time.Instant issuedAt, String ophthalmologist,
                               String patientInitials, boolean cancelled) {
    }

    public Verification verify(String code) {
        ClinicalOrder order = orders.findByVerificationCode(code)
                .orElseThrow(() -> new NotFoundException("No order has this code"));
        return new Verification(order.type().name(), order.createdAt(), order.specialistName(),
                order.patientInitials(), order.status() == org.foraf.cord.domain.OrderStatus.CANCELLED);
    }

    private List<Detail> detailed(List<ClinicalOrder> found) {
        return found.stream().map(this::detail).toList();
    }

    private Detail detail(ClinicalOrder order) {
        return new Detail(order, orders.files(order.id()).stream().filter(OrderFile::confirmed).toList());
    }
}
