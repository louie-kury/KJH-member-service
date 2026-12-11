package com.kjh.member.outbox.application.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// Payload values may be null: profile snapshots send absent fields as null.
public record OutboxEvent(UUID eventId, String eventType, UUID aggregateUuid, Map<String, Object> payload,
        Instant occurredAt) {

    public OutboxEvent {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(aggregateUuid, "aggregateUuid");
        Objects.requireNonNull(occurredAt, "occurredAt");
        payload = Collections.unmodifiableMap(new LinkedHashMap<>(payload));
    }

    // MongoDB keeps milliseconds, so the stored and published timestamps stay identical.
    public static OutboxEvent create(String eventType, UUID aggregateUuid, Map<String, Object> payload,
            Instant occurredAt) {
        return new OutboxEvent(UUID.randomUUID(), eventType, aggregateUuid, payload,
                occurredAt.truncatedTo(ChronoUnit.MILLIS));
    }

    // member.profile.updated is published to member.profile.v1.
    public String topic() {
        return eventType.substring(0, eventType.lastIndexOf('.')) + ".v1";
    }
}
