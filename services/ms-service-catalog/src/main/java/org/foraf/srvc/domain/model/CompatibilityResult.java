package org.foraf.srvc.domain.model;

/** The outcome of pairing a service with a specialist; {@code service} is null only for SERVICE_NOT_FOUND. */
public record CompatibilityResult(boolean compatible, RejectionReason reason, OphthalmicService service) {

    public static CompatibilityResult ok(OphthalmicService service) {
        return new CompatibilityResult(true, null, service);
    }

    public static CompatibilityResult rejected(RejectionReason reason, OphthalmicService service) {
        return new CompatibilityResult(false, reason, service);
    }
}
