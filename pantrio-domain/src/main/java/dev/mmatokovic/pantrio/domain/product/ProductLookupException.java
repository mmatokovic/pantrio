package dev.mmatokovic.pantrio.domain.product;

public final class ProductLookupException extends RuntimeException {

    private final ReasonEnum reason;

    public ProductLookupException(ReasonEnum reason, String message) {
        super(message);
        this.reason = reason;
    }

    public ProductLookupException(ReasonEnum reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public ReasonEnum reason() {
        return reason;
    }

    public enum ReasonEnum {
        PROVIDER_FAILURE,
        UNREACHABLE,
        CAPACITY,
        UNEXPECTED
    }
}
