package org.foraf.cord.usecase;

import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.domain.OrderStatus;
import org.foraf.cord.usecase.port.FileStorage;
import org.foraf.cord.usecase.port.OrderDocument;
import org.foraf.cord.usecase.port.OrderRepository;
import org.springframework.stereotype.Component;

/** The PDF is drawn on the first request and kept, so a storage failure only delays it. */
@Component
public class DownloadOrderDocument {

    private final OrderAccess access;
    private final OrderRepository orders;
    private final OrderDocument document;
    private final FileStorage storage;

    public DownloadOrderDocument(OrderAccess access, OrderRepository orders, OrderDocument document,
                                 FileStorage storage) {
        this.access = access;
        this.orders = orders;
        this.document = document;
        this.storage = storage;
    }

    public byte[] download(UUID orderId, Caller caller) {
        ClinicalOrder order = access.require(orderId, caller);
        if (order.status() == OrderStatus.CANCELLED) {
            throw new ConflictException("The order was cancelled");
        }
        if (order.pdfKey() != null) {
            return storage.read(order.pdfKey());
        }
        byte[] pdf = document.draw(order);
        String key = "orders/" + order.id() + ".pdf";
        storage.save(key, pdf, "application/pdf");
        orders.savePdfKey(order.id(), key);
        return pdf;
    }
}
