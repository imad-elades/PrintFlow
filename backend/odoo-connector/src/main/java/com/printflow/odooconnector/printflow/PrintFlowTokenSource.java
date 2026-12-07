package com.printflow.odooconnector.printflow;

/** Gives a valid bearer token for the PrintFlow APIs. Separate interface so tests can use a fixed token. */
@FunctionalInterface
public interface PrintFlowTokenSource {
    String token();
}
