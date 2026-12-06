package com.printflow.document.web.error;

public class BadRequestException extends RuntimeException {
    public BadRequestException(String m) { super(m); }
}
