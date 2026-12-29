package org.foraf.pay.domain;

/** Why a payment is given back. */
public enum RefundCause {
    PATIENT, CLINIC, NOT_RESCHEDULED, SYSTEM_FAILURE, NO_SHOW
}
