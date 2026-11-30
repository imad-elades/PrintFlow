package com.printflow.production.platform.outbox;

import java.util.UUID;

/** Delivers one kind of outbox event. Must be idempotent: it can run more than once for the same event. */
public interface OutboxHandler {
    String type();
    void handle(UUID aggregateId, String payload);
}
