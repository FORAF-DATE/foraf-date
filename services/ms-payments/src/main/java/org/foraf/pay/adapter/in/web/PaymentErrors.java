package org.foraf.pay.adapter.in.web;

import org.foraf.pay.application.port.DependencyUnavailableException;
import org.foraf.pay.application.port.GatewayRejectedException;
import org.foraf.pay.application.port.GatewayUnavailableException;
import org.foraf.pay.application.port.InvalidSignatureException;
import org.foraf.pay.application.port.PaymentConflictException;
import org.foraf.pay.application.port.PaymentNotFoundException;
import org.foraf.pay.domain.RefundRefusedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class PaymentErrors {

    @ExceptionHandler(InvalidSignatureException.class)
    ProblemDetail invalidSignature(InvalidSignatureException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(PaymentNotFoundException.class)
    ProblemDetail paymentNotFound(PaymentNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(PaymentConflictException.class)
    ProblemDetail paymentConflict(PaymentConflictException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(RefundRefusedException.class)
    ProblemDetail refundRefused(RefundRefusedException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
        problem.setProperty("code", exception.code().name());
        return problem;
    }

    @ExceptionHandler(GatewayRejectedException.class)
    ProblemDetail gatewayRejected(GatewayRejectedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "The gateway rejected the payment");
    }

    @ExceptionHandler(GatewayUnavailableException.class)
    ProblemDetail gatewayUnavailable(GatewayUnavailableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "The gateway is not available");
    }

    @ExceptionHandler(DependencyUnavailableException.class)
    ProblemDetail dependencyUnavailable(DependencyUnavailableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }
}
