package com.printflow.odooconnector.monitoring;

/** Sends one alert message; returns whether it left. Never throws. */
@FunctionalInterface
public interface AlertSender {
    boolean send(String subject, String body);
}
