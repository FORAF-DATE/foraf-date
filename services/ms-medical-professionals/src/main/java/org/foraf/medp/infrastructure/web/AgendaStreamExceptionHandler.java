package org.foraf.medp.infrastructure.web;

import java.io.IOException;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * A client that disconnects while an update is being written is expected on a long-lived stream: there is nobody left
 * to answer, so the failure is only logged at debug level instead of surfacing as a server error. A refused
 * subscription is answered as problem+json because the endpoint itself only produces an event stream.
 */
@RestControllerAdvice(assignableTypes = AgendaStreamController.class)
class AgendaStreamExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(AgendaStreamExceptionHandler.class);

    @ExceptionHandler(IOException.class)
    void clientDisconnected(IOException failure) {
        log.debug("Agenda stream client disconnected: {}", failure.getMessage());
    }

    @ExceptionHandler(ProfileAccessDeniedException.class)
    ResponseEntity<ProblemDetail> refused(ProfileAccessDeniedException failure) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, failure.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(problem);
    }
}
