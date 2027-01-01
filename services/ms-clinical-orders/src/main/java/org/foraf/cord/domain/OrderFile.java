package org.foraf.cord.domain;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** A result file. It counts only once its upload has been checked. */
public record OrderFile(UUID id, UUID orderId, String storageKey, String fileName, String contentType, long sizeBytes,
                        Instant createdAt, Instant confirmedAt) {

    public static final int MAX_FILES = 5;
    public static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final Set<String> TYPES = Set.of("application/pdf", "image/jpeg", "image/png");

    public static OrderFile requested(UUID orderId, String fileName, String contentType, long sizeBytes, Instant now) {
        if (!TYPES.contains(contentType) || sizeBytes < 1 || sizeBytes > MAX_BYTES) {
            throw new InvalidOrderException("Only PDF, JPEG or PNG files up to 10 MB are accepted");
        }
        UUID id = UUID.randomUUID();
        return new OrderFile(id, orderId, "results/" + orderId + "/" + id, fileName, contentType, sizeBytes, now, null);
    }

    public boolean confirmed() {
        return confirmedAt != null;
    }

    /** Whether the first bytes are those of the declared type, so a renamed file is not taken. */
    public boolean matches(byte[] start) {
        int[] signature = switch (contentType) {
            case "application/pdf" -> new int[] {'%', 'P', 'D', 'F'};
            case "image/png" -> new int[] {0x89, 'P', 'N', 'G'};
            default -> new int[] {0xFF, 0xD8, 0xFF};
        };
        if (start.length < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((start[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }
}
