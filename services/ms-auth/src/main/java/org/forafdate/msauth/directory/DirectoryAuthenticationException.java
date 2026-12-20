package org.forafdate.msauth.directory;

public class DirectoryAuthenticationException extends RuntimeException {

    public enum Reason {
        INVALID_CREDENTIALS,
        ACCOUNT_DISABLED,
        PERMISSION_DENIED,
        UNAVAILABLE
    }

    private final Reason reason;

    public DirectoryAuthenticationException(Reason reason, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }

    public DirectoryAuthenticationException(Reason reason) {
        this(reason, null);
    }

    public Reason reason() {
        return reason;
    }
}
