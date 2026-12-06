package com.printflow.communication.web.error;

public class TooManyRequestsException extends RuntimeException {
    public TooManyRequestsException(String m) { super(m); }
}
