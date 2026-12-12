package org.foraf.medp.infrastructure.web;

import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * A client that disconnects while an update is being written is expected on a long-lived stream: there is nobody left
 * to answer, so the failure is only logged at debug level instead of surfacing as a server error.
 */
@RestControllerAdvice(assignableTypes = AgendaStreamController.class)
class AgendaStreamExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AgendaStreamExceptionHandler.class);

    @ExceptionHandler(IOException.class)
    void clientDisconnected(IOException failure) {
        log.debug("Agenda stream client disconnected: {}", failure.getMessage());
    }
}
