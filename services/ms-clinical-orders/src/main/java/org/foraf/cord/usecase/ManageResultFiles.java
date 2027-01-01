package org.foraf.cord.usecase;

import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.foraf.cord.domain.ClinicalOrder;
import org.foraf.cord.domain.ConflictException;
import org.foraf.cord.domain.NotFoundException;
import org.foraf.cord.domain.OrderFile;
import org.foraf.cord.usecase.port.FileStorage;
import org.foraf.cord.usecase.port.OrderEvents;
import org.foraf.cord.usecase.port.OrderRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** The result files of an order: the patient sends them straight to storage, then they are checked. */
@Component
public class ManageResultFiles {

    private final OrderAccess access;
    private final OrderRepository orders;
    private final FileStorage storage;
    private final OrderEvents events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public ManageResultFiles(OrderAccess access, OrderRepository orders, FileStorage storage, OrderEvents events,
                             TransactionTemplate transaction, Clock clock) {
        this.access = access;
        this.orders = orders;
        this.storage = storage;
        this.events = events;
        this.transaction = transaction;
        this.clock = clock;
    }

    public record Upload(UUID fileId, URI uploadUrl) {
    }

    public Upload request(UUID orderId, String fileName, String contentType, long sizeBytes, Caller patient) {
        ClinicalOrder order = access.require(orderId, patient);
        order.requireAcceptsFiles();
        requireRoom(orderId);
        OrderFile file = OrderFile.requested(orderId, fileName, contentType, sizeBytes, clock.instant());
        orders.addFile(file);
        return new Upload(file.id(), storage.uploadLink(file.storageKey(), contentType, sizeBytes));
    }

    public ClinicalOrder confirm(UUID orderId, UUID fileId, Caller patient) {
        ClinicalOrder order = access.require(orderId, patient);
        OrderFile file = file(orderId, fileId);
        if (file.confirmed()) {
            return order;
        }
        order.requireAcceptsFiles();
        requireRoom(orderId);
        FileStorage.Stored stored = storage.inspect(file.storageKey())
                .orElseThrow(() -> new ConflictException("The file has not been uploaded"));
        if (stored.sizeBytes() != file.sizeBytes() || !file.matches(stored.firstBytes())) {
            storage.delete(file.storageKey());
            orders.deleteFile(fileId);
            throw new ConflictException("The file does not match what was announced");
        }
        return transaction.execute(status -> {
            orders.confirmFile(fileId, clock.instant());
            ClinicalOrder changed = orders.update(order.resultUploaded(clock.instant()));
            events.add(OrderEvents.RESULT_UPLOADED, changed);
            return changed;
        });
    }

    public void remove(UUID orderId, UUID fileId, Caller patient) {
        ClinicalOrder order = access.require(orderId, patient);
        order.requireAcceptsFiles();
        OrderFile file = file(orderId, fileId);
        transaction.executeWithoutResult(status -> {
            orders.deleteFile(fileId);
            int remaining = (int) orders.files(orderId).stream().filter(OrderFile::confirmed).count();
            ClinicalOrder changed = orders.update(order.fileRemoved(remaining, clock.instant()));
            events.add(OrderEvents.FILES_CHANGED, changed);
        });
        storage.delete(file.storageKey());
    }

    public URI open(UUID orderId, UUID fileId, Caller caller) {
        access.require(orderId, caller);
        OrderFile file = file(orderId, fileId);
        if (!file.confirmed()) {
            throw new NotFoundException("The file does not exist");
        }
        return storage.downloadLink(file.storageKey(), file.fileName());
    }

    /** Uploads that were announced and never confirmed. */
    public void discardAbandoned(java.time.Duration age) {
        List<OrderFile> abandoned = orders.unconfirmedBefore(clock.instant().minus(age));
        for (OrderFile file : abandoned) {
            storage.delete(file.storageKey());
            orders.deleteFile(file.id());
        }
    }

    private OrderFile file(UUID orderId, UUID fileId) {
        return orders.files(orderId).stream().filter(found -> found.id().equals(fileId)).findFirst()
                .orElseThrow(() -> new NotFoundException("The file does not exist"));
    }

    private void requireRoom(UUID orderId) {
        if (orders.files(orderId).stream().filter(OrderFile::confirmed).count() >= OrderFile.MAX_FILES) {
            throw new ConflictException("An order takes up to " + OrderFile.MAX_FILES + " files");
        }
    }
}
