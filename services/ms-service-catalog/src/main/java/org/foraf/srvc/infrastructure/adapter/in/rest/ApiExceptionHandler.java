package org.foraf.srvc.infrastructure.adapter.in.rest;

import org.foraf.srvc.domain.exception.DuplicateServiceException;
import org.foraf.srvc.domain.exception.InvalidServiceException;
import org.foraf.srvc.domain.exception.ServiceNotFoundException;
import org.foraf.srvc.domain.exception.SpecialistAccessDeniedException;
import org.foraf.srvc.domain.exception.SpecialistDirectoryUnavailableException;
import org.foraf.srvc.domain.exception.SpecialistNotFoundException;
import org.foraf.srvc.domain.exception.SpecialtyNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Maps domain and request errors to RFC 7807 problem responses. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .sorted()
                .reduce((first, second) -> first + "; " + second)
                .orElse("Request body is not valid");
        return problem(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ProblemDetail unreadable(Exception ex) {
        return problem(HttpStatus.BAD_REQUEST, "Request is malformed or contains an invalid value");
    }

    @ExceptionHandler(InvalidServiceException.class)
    ProblemDetail invalidDomainInput(InvalidServiceException ex) {
        return problem(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler({ServiceNotFoundException.class, SpecialtyNotFoundException.class,
            SpecialistNotFoundException.class})
    ProblemDetail notFound(RuntimeException ex) {
        return problem(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(SpecialistDirectoryUnavailableException.class)
    ProblemDetail directoryUnavailable(SpecialistDirectoryUnavailableException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, "The specialist directory is unavailable; try again later");
    }

    @ExceptionHandler(SpecialistAccessDeniedException.class)
    ProblemDetail directoryDenied(SpecialistAccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "The specialist directory rejected the caller");
    }

    @ExceptionHandler(DuplicateServiceException.class)
    ProblemDetail conflict(DuplicateServiceException ex) {
        return problem(HttpStatus.CONFLICT, ex.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
