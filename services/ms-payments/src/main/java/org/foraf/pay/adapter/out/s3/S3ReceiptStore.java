package org.foraf.pay.adapter.out.s3;

import java.util.Optional;
import org.foraf.pay.application.port.DependencyUnavailableException;
import org.foraf.pay.application.port.ReceiptStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** {@code receipts/{id}.json}, and next to it the PDF drawn from it. */
@Component
class S3ReceiptStore implements ReceiptStore {

    private final S3Client s3;
    private final String bucket;

    S3ReceiptStore(S3Client s3, @Value("${pay.s3.bucket}") String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public void saveDocument(String receiptId, String document) {
        try {
            s3.putObject(request -> request.bucket(bucket).key(key(receiptId, "json"))
                    .contentType("application/json"), RequestBody.fromString(document));
        } catch (SdkException failure) {
            throw unavailable(failure);
        }
    }

    @Override
    public Optional<byte[]> pdf(String receiptId) {
        try {
            return Optional.of(s3.getObjectAsBytes(request -> request.bucket(bucket).key(key(receiptId, "pdf")))
                    .asByteArray());
        } catch (NoSuchKeyException notDrawnYet) {
            return Optional.empty();
        } catch (SdkException failure) {
            throw unavailable(failure);
        }
    }

    private static String key(String receiptId, String extension) {
        return "receipts/" + receiptId + "." + extension;
    }

    private static DependencyUnavailableException unavailable(SdkException failure) {
        return new DependencyUnavailableException("Receipts are not available");
    }
}
