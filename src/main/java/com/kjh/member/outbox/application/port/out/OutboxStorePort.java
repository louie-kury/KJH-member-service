package com.kjh.member.outbox.application.port.out;

import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface OutboxStorePort {

    // Joins the caller's transaction so the event exists only if the state change commits.
    void append(OutboxEvent event);

    // Returns unpublished events in the order they were stored.
    List<OutboxEvent> findUnpublished(int limit);

    void markPublished(UUID eventId, Instant publishedAt);
}
