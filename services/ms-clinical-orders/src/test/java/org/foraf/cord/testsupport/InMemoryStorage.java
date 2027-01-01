package org.foraf.cord.testsupport;

import java.net.URI;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.foraf.cord.usecase.port.FileStorage;

/** Stands in for S3: {@link #put} is what a client does with an upload link. */
public final class InMemoryStorage implements FileStorage {

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

    @Override
    public URI uploadLink(String key, String contentType, long sizeBytes) {
        return URI.create("memory:/" + key);
    }

    @Override
    public URI downloadLink(String key, String fileName) {
        return URI.create("memory:/" + key);
    }

    public void put(URI link, byte[] content) {
        objects.put(link.getPath().substring(1), content);
    }

    @Override
    public Optional<Stored> inspect(String key) {
        return Optional.ofNullable(objects.get(key))
                .map(found -> new Stored(found.length, Arrays.copyOf(found, Math.min(8, found.length))));
    }

    @Override
    public byte[] read(String key) {
        return objects.get(key);
    }

    @Override
    public void save(String key, byte[] content, String contentType) {
        objects.put(key, content);
    }

    @Override
    public void delete(String key) {
        objects.remove(key);
    }
}
