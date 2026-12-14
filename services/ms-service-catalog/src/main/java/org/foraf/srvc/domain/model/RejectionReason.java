package org.foraf.srvc.domain.model;

/** Why a service and a specialist cannot be paired. */
public enum RejectionReason {
    SERVICE_NOT_FOUND,
    SERVICE_INACTIVE,
    SPECIALIST_NOT_FOUND,
    SPECIALIST_INACTIVE,
    SPECIALTY_MISMATCH,
    SERVICE_NOT_SELECTED
}
