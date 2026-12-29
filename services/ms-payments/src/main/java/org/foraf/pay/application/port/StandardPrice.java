package org.foraf.pay.application.port;

public interface StandardPrice {

    record Price(long amountCents, String currency) {
    }

    /** @param userToken the token of whoever pays, which the catalog requires */
    Price current(String userToken);
}
