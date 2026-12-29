package org.foraf.pay.adapter.out.s3;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;

/** Creates the bucket on the local emulator. In AWS it is provisioned with the infrastructure. */
@Component
@ConditionalOnProperty(name = "pay.s3.create-bucket", havingValue = "true")
class LocalBucketCreator implements SmartInitializingSingleton {

    private final S3Client s3;
    private final String bucket;

    LocalBucketCreator(S3Client s3, @Value("${pay.s3.bucket}") String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public void afterSingletonsInstantiated() {
        try {
            s3.createBucket(request -> request.bucket(bucket));
        } catch (BucketAlreadyOwnedByYouException alreadyThere) {
            // Kept from a previous start.
        }
    }
}
