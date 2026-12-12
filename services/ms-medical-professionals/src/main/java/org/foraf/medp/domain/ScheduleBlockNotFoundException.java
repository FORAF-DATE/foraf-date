package org.foraf.medp.domain;

import java.util.UUID;

public class ScheduleBlockNotFoundException extends DomainException {

    public ScheduleBlockNotFoundException(UUID blockId) {
        super("Schedule block " + blockId + " not found");
    }
}
