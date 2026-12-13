package org.foraf.srvc.infrastructure.adapter.in.rest;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * A client that disconnects while an update is being written is expected on a long-lived stream: there is nobody left
 * to answer, so the failure is only logged at debug level instead of surfacing as a server error.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = PriceStreamController.class)
class PriceStreamExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PriceStreamExceptionHandler.class);

    @ExceptionHandler(IOException.class)
    void clientDisconnected(IOException failure) {
        log.debug("Price stream client disconnected: {}", failure.getMessage());
    }
}
