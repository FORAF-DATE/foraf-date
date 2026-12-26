package org.foraf.appt.infrastructure.web;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.foraf.appt.application.port.NotFoundException;
import org.foraf.appt.application.port.SlotUnavailableException;
import org.foraf.appt.domain.InvalidTransitionException;
import org.foraf.appt.domain.RuleViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(SlotUnavailableException.class)
    ProblemDetail slotUnavailable(SlotUnavailableException exception) {
        ProblemDetail problem = conflict(exception);
        problem.setProperty("code", exception.code().name());
        return problem;
    }

    @ExceptionHandler(InvalidTransitionException.class)
    ProblemDetail conflict(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(RuleViolationException.class)
    ProblemDetail ruleViolation(RuleViolationException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, exception.getMessage());
        problem.setProperty("code", exception.code().name());
        return problem;
    }

    /** A service this one depends on failed, or its circuit is open. */
    @ExceptionHandler({RestClientException.class, CallNotPermittedException.class})
    ProblemDetail dependencyUnavailable(RuntimeException exception) {
        log.warn("A required service did not answer", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "A required service is temporarily unavailable");
    }
}
