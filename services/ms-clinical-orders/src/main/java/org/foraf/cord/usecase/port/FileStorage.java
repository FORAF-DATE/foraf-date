package org.foraf.cord.usecase.port;

import java.net.URI;
import java.util.Optional;

public interface FileStorage {

    /** A link that accepts exactly this type and size for a few minutes. */
    URI uploadLink(String key, String contentType, long sizeBytes);

    URI downloadLink(String key, String fileName);

    /** Empty when nothing was uploaded. */
    Optional<Stored> inspect(String key);

    byte[] read(String key);

    void save(String key, byte[] content, String contentType);

    void delete(String key);

    record Stored(long sizeBytes, byte[] firstBytes) {
    }
}
