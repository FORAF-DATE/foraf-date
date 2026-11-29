package org.forafdate.mspatients.error;

import org.springframework.http.HttpStatus;

public class ProfileRequestException extends RuntimeException {

    private final HttpStatus status;

    public ProfileRequestException(HttpStatus status, String code) {
        super(code);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
