package com.printflow.payment.web.error;

/** Domain exceptions mapped to clean French HTTP answers by GlobalExceptionHandler. */
public final class Errors {
    private Errors() {}

    public static class NotFoundException extends RuntimeException {
        public NotFoundException(String msg) { super(msg); }
    }
    public static class ConflictException extends RuntimeException {
        public ConflictException(String msg) { super(msg); }
    }
    public static class BadRequestException extends RuntimeException {
        public BadRequestException(String msg) { super(msg); }
    }
    /** A downstream provider (YouCan Pay, PayPal, CMI, order/customer service) failed: clean 502 for the caller. */
    public static class RemoteServiceException extends RuntimeException {
        public RemoteServiceException(String msg, Throwable cause) { super(msg, cause); }
    }
}
