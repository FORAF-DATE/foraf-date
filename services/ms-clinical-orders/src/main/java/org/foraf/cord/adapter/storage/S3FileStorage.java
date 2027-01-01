package org.foraf.cord.adapter.storage;

import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.foraf.cord.domain.DependencyUnavailableException;
import org.foraf.cord.usecase.port.FileStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Component
class S3FileStorage implements FileStorage {

    private static final Duration LINK_LIFE = Duration.ofMinutes(5);

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;

    S3FileStorage(S3Client s3, S3Presigner presigner, @Value("${cord.s3.bucket}") String bucket) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
    }

    @Override
    public URI uploadLink(String key, String contentType, long sizeBytes) {
        return attempt(() -> URI.create(presigner.presignPutObject(link -> link.signatureDuration(LINK_LIFE)
                .putObjectRequest(put -> put.bucket(bucket).key(key).contentType(contentType)
                        .contentLength(sizeBytes))).url().toString()));
    }

    @Override
    public URI downloadLink(String key, String fileName) {
        String safeName = fileName.replaceAll("[^A-Za-z0-9._-]", "_");
        return attempt(() -> URI.create(presigner.presignGetObject(link -> link.signatureDuration(LINK_LIFE)
                .getObjectRequest(get -> get.bucket(bucket).key(key)
                        .responseContentDisposition("inline; filename=\"" + safeName + "\""))).url().toString()));
    }

    @Override
    public Optional<Stored> inspect(String key) {
        return attempt(() -> {
            try {
                var object = s3.getObjectAsBytes(get -> get.bucket(bucket).key(key).range("bytes=0-7"));
                long size = s3.headObject(head -> head.bucket(bucket).key(key)).contentLength();
                return Optional.of(new Stored(size, object.asByteArray()));
            } catch (NoSuchKeyException notUploaded) {
                return Optional.empty();
            }
        });
    }

    @Override
    public byte[] read(String key) {
        return attempt(() -> s3.getObjectAsBytes(get -> get.bucket(bucket).key(key)).asByteArray());
    }

    @Override
    public void save(String key, byte[] content, String contentType) {
        attempt(() -> s3.putObject(put -> put.bucket(bucket).key(key).contentType(contentType),
                RequestBody.fromBytes(content)));
    }

    @Override
    public void delete(String key) {
        attempt(() -> s3.deleteObject(delete -> delete.bucket(bucket).key(key)));
    }

    private static <T> T attempt(Supplier<T> action) {
        try {
            return action.get();
        } catch (SdkException failure) {
            throw new DependencyUnavailableException("The files are not available right now");
        }
    }
}
