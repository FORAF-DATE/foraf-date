package org.forafdate.mspatients.error;

import org.springframework.http.HttpStatus;

public class ProfileRequestException extends RuntimeException {

    private final HttpStatus status;
    private final String field;

    public ProfileRequestException(HttpStatus status, String code) {
        this(status, code, null);
    }

    public ProfileRequestException(HttpStatus status, String code, String field) {
        super(code);
        this.status = status;
        this.field = field;
    }

    public HttpStatus status() {
        return status;
    }

    public String field() {
        return field;
    }
}
