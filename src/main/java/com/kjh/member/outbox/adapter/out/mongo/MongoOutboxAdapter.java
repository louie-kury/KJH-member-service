package com.kjh.member.outbox.adapter.out.mongo;

import com.kjh.member.common.MongoIndexStartup;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

// Storage failures propagate as DataAccessException; the web layer answers 503 and the relay retries later.
@Repository
public class MongoOutboxAdapter implements OutboxStorePort, InitializingBean {

    private static final Duration PUBLISHED_RETENTION = Duration.ofDays(7);

    private final MongoTemplate mongo;

    public MongoOutboxAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Override
    public void afterPropertiesSet() {
        MongoIndexStartup.ensure("uk_outbox_event_id", () -> mongo.indexOps(OutboxDocument.class).createIndex(
                new Index().on("eventId", Sort.Direction.ASC).unique().named("uk_outbox_event_id")));
        // Unpublished events have no publishedAt, so the TTL index removes only published ones.
        MongoIndexStartup.ensure("ttl_outbox_published", () -> mongo.indexOps(OutboxDocument.class).createIndex(
                new Index().on("publishedAt", Sort.Direction.ASC).expire(PUBLISHED_RETENTION)
                        .named("ttl_outbox_published")));
    }

    @Override
    public void append(OutboxEvent event) {
        mongo.insert(OutboxDocument.from(event));
    }

    @Override
    public List<OutboxEvent> findUnpublished(int limit) {
        Query query = Query.query(Criteria.where("publishedAt").is(null))
                .with(Sort.by(Sort.Direction.ASC, "_id")).limit(limit);
        return mongo.find(query, OutboxDocument.class).stream().map(OutboxDocument::toEvent).toList();
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        mongo.updateFirst(Query.query(Criteria.where("eventId").is(eventId.toString())),
                new Update().set("publishedAt", publishedAt), OutboxDocument.class);
    }
}
