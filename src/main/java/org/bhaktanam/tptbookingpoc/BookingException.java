package org.bhaktanam.tptbookingpoc;

public final class BookingException extends RuntimeException {
    private final Reason reason;

    public BookingException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }

    public enum Reason {
        BAD_REQUEST,
        NOT_FOUND,
        CONFLICT
    }
}
