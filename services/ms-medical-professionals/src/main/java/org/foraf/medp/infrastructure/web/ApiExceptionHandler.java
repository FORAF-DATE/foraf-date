package org.foraf.medp.infrastructure.web;

import org.foraf.medp.domain.AgendaAccessDeniedException;
import org.foraf.medp.domain.ProfileAccessDeniedException;
import org.foraf.medp.domain.DuplicateLicenseNumberException;
import org.foraf.medp.domain.InvalidBlockException;
import org.foraf.medp.domain.InvalidScheduleException;
import org.foraf.medp.domain.InvalidSlotQueryException;
import org.foraf.medp.domain.InvalidSpecialistException;
import org.foraf.medp.domain.OverlappingBlockException;
import org.foraf.medp.domain.OverlappingScheduleException;
import org.foraf.medp.domain.ScheduleBlockNotFoundException;
import org.foraf.medp.domain.ServiceCatalogUnavailableException;
import org.foraf.medp.domain.SpecialistAlreadyRegisteredException;
import org.foraf.medp.domain.SpecialistNotFoundException;
import org.foraf.medp.domain.SpecialtyNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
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

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    ProblemDetail unreadable(Exception ex) {
        return problem(HttpStatus.BAD_REQUEST, "Request is malformed or contains an invalid value");
    }

    @ExceptionHandler({InvalidSpecialistException.class, InvalidScheduleException.class, InvalidBlockException.class,
            InvalidSlotQueryException.class})
    ProblemDetail invalidDomainInput(RuntimeException ex) {
        return problem(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler({SpecialistNotFoundException.class, SpecialtyNotFoundException.class,
            ScheduleBlockNotFoundException.class})
    ProblemDetail notFound(RuntimeException ex) {
        return problem(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler({DuplicateLicenseNumberException.class, SpecialistAlreadyRegisteredException.class,
            OverlappingScheduleException.class, OverlappingBlockException.class})
    ProblemDetail conflict(RuntimeException ex) {
        return problem(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ServiceCatalogUnavailableException.class)
    ProblemDetail catalogUnavailable(ServiceCatalogUnavailableException ex) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler({AgendaAccessDeniedException.class, ProfileAccessDeniedException.class})
    ProblemDetail forbidden(RuntimeException ex) {
        return problem(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
