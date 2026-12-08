package com.printflow.odooconnector.odoo;

/** Any failure on the Odoo side: bad credentials, Odoo error (access, validation), Odoo unreachable. */
public class OdooException extends RuntimeException {
    public OdooException(String message) { super(message); }
    public OdooException(String message, Throwable cause) { super(message, cause); }
}
