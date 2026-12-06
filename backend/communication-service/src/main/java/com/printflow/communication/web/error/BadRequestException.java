package com.printflow.communication.web.error;

public class BadRequestException extends RuntimeException {
    public BadRequestException(String m) { super(m); }
}
