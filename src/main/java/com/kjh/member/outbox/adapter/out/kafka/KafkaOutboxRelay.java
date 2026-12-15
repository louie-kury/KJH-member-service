package com.kjh.member.outbox.adapter.out.kafka;

import com.kjh.member.outbox.application.domain.model.OutboxEvent;
import com.kjh.member.outbox.application.port.out.OutboxStorePort;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

// Publishes committed outbox events at least once; consumers drop duplicates by eventId.
@Component
@ConditionalOnProperty(prefix = "member.outbox.relay", name = "enabled", havingValue = "true")
public class KafkaOutboxRelay {

    private static final Logger LOGGER = LoggerFactory.getLogger(KafkaOutboxRelay.class);
    private static final int BATCH_SIZE = 100;
    private static final int PER_AGGREGATE_QUOTA = 100;
    private static final long SEND_TIMEOUT_SECONDS = 15;

    private final OutboxStorePort outbox;
    private final KafkaTemplate<String, String> kafka;
    private final KafkaAdmin admin;
    private final ObjectMapper json;
    private boolean topicsConfigured;

    public KafkaOutboxRelay(OutboxStorePort outbox, KafkaTemplate<String, String> kafka, KafkaAdmin admin,
            ObjectMapper json) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.admin = admin;
        this.json = json;
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.SECONDS)
    public void relay() {
        // Until the compacted profile topic is confirmed, profile events wait in the outbox: the first send would
        // otherwise auto-create the topic with the broker's delete policy and withdrawals could expire.
        if (!topicsConfigured) {
            try {
                topicsConfigured = admin.initialize();
                if (topicsConfigured) {
                    LOGGER.info("Member relay confirmed Kafka topics");
                }
            } catch (RuntimeException exception) {
                // After startup KafkaAdmin throws instead of returning false; other topics still publish.
                LOGGER.warn("Kafka topic configuration is not confirmed ({})", exception.getClass().getSimpleName());
            }
        }
        // Aggregates that failed or used their per-run quota are skipped in later pages, so neither a stuck batch nor
        // a busy aggregate hides other aggregates' events; the skipped ones continue in commit order next run.
        // Every read event is published or skips its aggregate, and each aggregate sends at most its quota per run.
        Set<UUID> skipped = new HashSet<>();
        Map<UUID, Integer> sent = new HashMap<>();
        while (true) {
            List<OutboxEvent> events;
            try {
                events = outbox.findUnpublished(BATCH_SIZE, skipped);
            } catch (RuntimeException exception) {
                LOGGER.warn("Outbox read failed ({})", exception.getClass().getSimpleName());
                return;
            }
            if (events.isEmpty()) {
                return;
            }
            for (OutboxEvent event : events) {
                if (skipped.contains(event.aggregateUuid())) {
                    continue;
                }
                if (!topicsConfigured && (event.topic().equals(KafkaTopicConfiguration.PROFILE_TOPIC)
                        || event.topic().equals(KafkaTopicConfiguration.PHOTO_TOPIC))) {
                    skipped.add(event.aggregateUuid());
                    continue;
                }
                try {
                    kafka.send(event.topic(), event.aggregateUuid().toString(), envelope(event))
                            .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    outbox.markPublished(event.eventId(), Instant.now());
                    if (sent.merge(event.aggregateUuid(), 1, Integer::sum) >= PER_AGGREGATE_QUOTA) {
                        skipped.add(event.aggregateUuid());
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (ExecutionException | TimeoutException | RuntimeException exception) {
                    // Later events of the same aggregate wait so the key's partition keeps the commit order.
                    skipped.add(event.aggregateUuid());
                    LOGGER.warn("Outbox event {} was not published ({})", event.eventId(),
                            exception.getClass().getSimpleName());
                }
            }
        }
    }

    private String envelope(OutboxEvent event) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", event.eventId().toString());
        envelope.put("eventType", event.eventType());
        envelope.put("aggregateUuid", event.aggregateUuid().toString());
        envelope.put("occurredAt", event.occurredAt().toString());
        envelope.put("payload", event.payload());
        return json.writeValueAsString(envelope);
    }
}
