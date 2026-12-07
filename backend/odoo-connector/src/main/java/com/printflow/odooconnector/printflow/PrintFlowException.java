package com.printflow.odooconnector.printflow;

/** Any failure while reading PrintFlow: no token, access refused, service down, unexpected answer. */
public class PrintFlowException extends RuntimeException {
    public PrintFlowException(String message) { super(message); }
    public PrintFlowException(String message, Throwable cause) { super(message, cause); }
}
