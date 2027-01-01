package org.foraf.medp.domain;

import java.time.LocalTime;

/** When the clinic opens and closes, Monday to Friday. */
public record ClinicHours(LocalTime opening, LocalTime closing) {

    public static final ClinicHours DEFAULT = new ClinicHours(LocalTime.of(8, 0), LocalTime.of(15, 0));

    public ClinicHours {
        if (opening == null || closing == null || !opening.isBefore(closing)) {
            throw new InvalidScheduleException("The clinic must open before it closes");
        }
    }

    public boolean excludes(LocalTime time) {
        return time.isBefore(opening) || time.isAfter(closing);
    }

    @Override
    public String toString() {
        return "Monday to Friday, " + opening + " to " + closing;
    }
}
