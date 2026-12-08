package com.printflow.odooconnector;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Connect and read timeouts for every outgoing call (Odoo, PrintFlow, Keycloak). Without them the JDK client waits
 * forever: a server that accepts the connection but never answers would freeze the single scheduler thread and stop
 * the synchronisation silently. With them the call fails, the run is recorded in /status and the next run retries.
 */
@Component
public class HttpTimeouts implements RestClientCustomizer {

    private final Duration connect;
    private final Duration read;

    @Autowired
    public HttpTimeouts(@Value("${http.connect-timeout:5s}") Duration connect, @Value("${http.read-timeout:30s}") Duration read) {
        this.connect = connect;
        this.read = read;
    }

    @Override
    public void customize(RestClient.Builder builder) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connect);
        factory.setReadTimeout(read);
        builder.requestFactory(factory);
    }
}
