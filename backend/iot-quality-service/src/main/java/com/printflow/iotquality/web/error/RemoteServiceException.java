package com.printflow.iotquality.web.error;

public class RemoteServiceException extends RuntimeException {
    public RemoteServiceException(String m, Throwable c) { super(m, c); }
}
