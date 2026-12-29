package org.foraf.pay.application.port;

import java.util.Optional;

/** The files of the receipts. The PDF is drawn from the document by someone else, so it takes a moment. */
public interface ReceiptStore {

    void saveDocument(String receiptId, String document);

    Optional<byte[]> pdf(String receiptId);
}
