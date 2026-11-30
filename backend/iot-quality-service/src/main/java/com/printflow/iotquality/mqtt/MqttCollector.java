package com.printflow.iotquality.mqtt;

import com.printflow.iotquality.service.TelemetryIngestService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.eclipse.paho.client.mqttv3.*;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Subscribes to the Mosquitto broker and hands every message to the ingest service. Auto-reconnects. */
@Component
@ConditionalOnProperty(name = "printflow.mqtt.enabled", havingValue = "true")
public class MqttCollector {
    private static final Logger log = LoggerFactory.getLogger(MqttCollector.class);
    private final TelemetryIngestService ingest;
    private final String broker, clientId, topic, user, password;
    private MqttClient client;

    public MqttCollector(TelemetryIngestService ingest, @Value("${printflow.mqtt.broker-url}") String broker, @Value("${printflow.mqtt.client-id}") String clientId,
                         @Value("${printflow.mqtt.topic}") String topic, @Value("${printflow.mqtt.username:}") String user, @Value("${printflow.mqtt.password:}") String password) {
        this.ingest = ingest; this.broker = broker; this.clientId = clientId; this.topic = topic; this.user = user; this.password = password;
    }

    @PostConstruct
    void start() {
        try {
            client = new MqttClient(broker, clientId, new MemoryPersistence());
            MqttConnectOptions o = new MqttConnectOptions();
            o.setAutomaticReconnect(true); o.setCleanSession(true); o.setConnectionTimeout(5);
            if (!user.isBlank()) { o.setUserName(user); o.setPassword(password.toCharArray()); }
            client.setCallback(new MqttCallbackExtended() {
                public void connectComplete(boolean reconnect, String uri) {
                    try { client.subscribe(topic, 1); log.info("MQTT subscribed to {} on {}", topic, uri); } catch (MqttException e) { log.error("MQTT subscribe failed", e); }
                }
                public void connectionLost(Throwable c) { log.warn("MQTT connection lost: {}", c.getMessage()); }
                public void messageArrived(String t, MqttMessage m) { ingest.ingest(t, new String(m.getPayload(), java.nio.charset.StandardCharsets.UTF_8)); }
                public void deliveryComplete(IMqttDeliveryToken token) {}
            });
            client.connect(o);
        } catch (MqttException e) {
            // broker may not be up yet: the service stays usable (REST), a background retry keeps trying
            log.warn("MQTT broker unreachable at {} ({}), retrying in background", broker, e.getMessage());
            Thread t = new Thread(() -> retry(), "mqtt-retry"); t.setDaemon(true); t.start();
        }
    }

    private void retry() {
        while (client != null && !client.isConnected()) {
            try {
                Thread.sleep(5000);
                MqttConnectOptions o = new MqttConnectOptions(); o.setAutomaticReconnect(true); o.setCleanSession(true);
                if (!user.isBlank()) { o.setUserName(user); o.setPassword(password.toCharArray()); }
                client.connect(o);
            } catch (InterruptedException ie) { return; } catch (MqttException ignored) { }
        }
    }

    @PreDestroy
    void stop() { try { if (client != null) { client.disconnectForcibly(1000); client.close(); } } catch (MqttException ignored) { } }
}
