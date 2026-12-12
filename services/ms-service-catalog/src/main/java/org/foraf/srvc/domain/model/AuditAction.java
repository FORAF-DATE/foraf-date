package org.foraf.srvc.domain.model;

/** Kinds of change recorded in the service audit log. */
public enum AuditAction {
    CREATED,
    UPDATED,
    ACTIVATED,
    DEACTIVATED,
    PRICE_CHANGED
}
