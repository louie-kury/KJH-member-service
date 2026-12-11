package com.kjh.member.outbox.adapter.out.mongo;

import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

// sequence orders events of one aggregate by commit; ObjectId order is not reliable across processes or clocks.
// publishedAt stays absent until Kafka acknowledges the event.
@Document("outbox")
record OutboxDocument(@Id ObjectId id, String eventId, String eventType, String aggregateUuid, long sequence,
        Map<String, Object> payload, Instant occurredAt, Instant publishedAt) {

    static OutboxDocument from(OutboxEvent event, long sequence) {
        return new OutboxDocument(null, event.eventId().toString(), event.eventType(),
                event.aggregateUuid().toString(), sequence, event.payload(), event.occurredAt(), null);
    }

    OutboxEvent toEvent() {
        return new OutboxEvent(UUID.fromString(eventId), eventType, UUID.fromString(aggregateUuid), payload,
                occurredAt);
    }
}
