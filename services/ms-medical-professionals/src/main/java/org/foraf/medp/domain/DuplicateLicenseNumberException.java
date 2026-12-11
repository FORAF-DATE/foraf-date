package org.foraf.medp.domain;

public class DuplicateLicenseNumberException extends DomainException {

    public DuplicateLicenseNumberException(String licenseNumber) {
        super("Professional license number " + licenseNumber + " already belongs to another specialist");
    }
}
