package com.kjh.member.outbox.application.port.out;

import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface OutboxStorePort {

    // Joins the caller's transaction so the event exists only if the state change commits.
    // Assigns the aggregate's next sequence; call it inside a transaction so the order follows commits.
    void append(OutboxEvent event);

    // Returns unpublished events grouped by aggregate, each aggregate in commit order, skipping the excluded ones.
    List<OutboxEvent> findUnpublished(int limit, Set<UUID> excludedAggregates);

    void markPublished(UUID eventId, Instant publishedAt);
}
