package org.foraf.pay.domain;

/** A refund cannot be authorized or delivered; the code tells the client which message to show. */
public class RefundRefusedException extends RuntimeException {

    public enum Code {
        NOT_ELIGIBLE("This payment has no refund of this kind"),
        WINDOW_CLOSED("The time to authorize the refund has ended"),
        ALREADY_AUTHORIZED("The refund was already authorized"),
        NOT_AUTHORIZED("The refund has not been authorized"),
        ALREADY_DELIVERED("The refund was already delivered");

        private final String message;

        Code(String message) {
            this.message = message;
        }
    }

    private final Code code;

    public RefundRefusedException(Code code) {
        super(code.message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
