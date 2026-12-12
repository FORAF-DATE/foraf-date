package org.foraf.medp.domain;

import java.time.LocalTime;

public class OverlappingScheduleException extends DomainException {

    public OverlappingScheduleException(int dayOfWeek, LocalTime startTime, LocalTime endTime) {
        super("Schedule slots overlap on day " + dayOfWeek + " around " + startTime + "-" + endTime);
    }
}
