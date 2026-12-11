package com.kjh.member.outbox.adapter.out.mongo;

import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

// The generated ObjectId orders events by storage; publishedAt stays absent until Kafka acknowledges the event.
@Document("outbox")
record OutboxDocument(@Id ObjectId id, String eventId, String eventType, String aggregateUuid,
        Map<String, Object> payload, Instant occurredAt, Instant publishedAt) {

    static OutboxDocument from(OutboxEvent event) {
        return new OutboxDocument(null, event.eventId().toString(), event.eventType(),
                event.aggregateUuid().toString(), event.payload(), event.occurredAt(), null);
    }

    OutboxEvent toEvent() {
        return new OutboxEvent(UUID.fromString(eventId), eventType, UUID.fromString(aggregateUuid), payload,
                occurredAt);
    }
}
