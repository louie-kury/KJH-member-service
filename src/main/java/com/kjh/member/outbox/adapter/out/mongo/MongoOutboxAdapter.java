package com.kjh.member.outbox.adapter.out.mongo;

import com.kjh.member.common.MongoIndexStartup;
import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.bson.Document;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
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
    private static final String SEQUENCES = "outbox_sequences";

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
        MongoIndexStartup.ensure("uk_outbox_aggregate_sequence", () -> mongo.indexOps(OutboxDocument.class)
                .createIndex(new Index().on("aggregateUuid", Sort.Direction.ASC).on("sequence", Sort.Direction.ASC)
                        .unique().named("uk_outbox_aggregate_sequence")));
    }

    @Override
    public void append(OutboxEvent event) {
        // The counter write conflicts between concurrent transactions of one aggregate, so they commit one by one
        // and the sequence order matches the commit order.
        Document counter = mongo.findAndModify(
                Query.query(Criteria.where("_id").is(event.aggregateUuid().toString())), new Update().inc("value", 1L),
                FindAndModifyOptions.options().upsert(true).returnNew(true), Document.class, SEQUENCES);
        mongo.insert(OutboxDocument.from(event, counter.getLong("value")));
    }

    @Override
    public List<OutboxEvent> findUnpublished(int limit, Set<UUID> excludedAggregates) {
        Criteria criteria = Criteria.where("publishedAt").is(null);
        if (!excludedAggregates.isEmpty()) {
            criteria.and("aggregateUuid").nin(excludedAggregates.stream().map(UUID::toString).toList());
        }
        Query query = Query.query(criteria)
                .with(Sort.by(Sort.Direction.ASC, "aggregateUuid", "sequence")).limit(limit);
        return mongo.find(query, OutboxDocument.class).stream().map(OutboxDocument::toEvent).toList();
    }

    @Override
    public void markPublished(UUID eventId, Instant publishedAt) {
        mongo.updateFirst(Query.query(Criteria.where("eventId").is(eventId.toString())),
                new Update().set("publishedAt", publishedAt), OutboxDocument.class);
    }
}
