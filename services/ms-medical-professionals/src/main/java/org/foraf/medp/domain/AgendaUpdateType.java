package org.foraf.medp.domain;

/** The kind of change that made a specialist's agenda stale for the clients that are showing it. */
public enum AgendaUpdateType {
    SCHEDULE_REPLACED,
    BLOCK_CREATED,
    BLOCK_RELEASED,
    SPECIALIST_REGISTERED,
    SPECIALIST_UPDATED,
    SPECIALIST_STATUS_CHANGED
}
