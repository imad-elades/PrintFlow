package com.printflow.communication;

import com.printflow.communication.security.BearerRelayClient;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Sends a notification to the notification-service as the service account. Never throws: chat must not fail because notifications are down. */
@Component
public class Notify {
    private static final Logger log = LoggerFactory.getLogger(Notify.class);
    private final BearerRelayClient http; private final String url;
    public Notify(BearerRelayClient http, @Value("${printflow.services.notification}") String url) { this.http = http; this.url = url; }

    public void toUser(String user, String type, String severity, String title, String body, String link, String dedupKey) {
        Map<String, Object> p = new HashMap<>();
        p.put("recipientUser", user); p.put("type", type); p.put("severity", severity); p.put("title", title); p.put("body", body); p.put("link", link); p.put("dedupKey", dedupKey); p.put("source", "communication-service");
        try { BearerRelayClient.asSystem(() -> http.post(url, "/api/notifications", p, Map.class)); }
        catch (RuntimeException e) { log.warn("notification not delivered ({}): {}", type, e.getMessage()); }
    }
}
