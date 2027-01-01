package org.foraf.cord.adapter.storage;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;

/** Creates the bucket on the local emulator. In AWS it is provisioned with the infrastructure. */
@Component
@ConditionalOnProperty(name = "cord.s3.create-bucket", havingValue = "true")
class LocalBucketCreator implements SmartInitializingSingleton {

    private final S3Client s3;
    private final String bucket;

    LocalBucketCreator(S3Client s3, @Value("${cord.s3.bucket}") String bucket) {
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
        s3.putBucketCors(cors -> cors.bucket(bucket).corsConfiguration(configuration -> configuration
                .corsRules(rule -> rule.allowedOrigins("*").allowedMethods("GET", "PUT").allowedHeaders("*"))));
    }
}
