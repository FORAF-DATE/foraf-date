package org.foraf.appt.application.port;

public interface PaymentService {

    /** Whether MS-Payments answers as healthy. */
    boolean available();
}
