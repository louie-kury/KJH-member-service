package com.kjh.member.outbox.adapter.out.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.kafka.common.config.TopicConfig;
import org.junit.jupiter.api.Test;

class KafkaTopicConfigurationTest {

    @Test
    void photoReleasesAreNeitherCompactedNorAutomaticallyExpired() {
        var topic = new KafkaTopicConfiguration().memberPhotoTopic();

        assertEquals("member.photo.v1", topic.name());
        assertEquals("delete", topic.configs().get(TopicConfig.CLEANUP_POLICY_CONFIG));
        assertEquals("-1", topic.configs().get(TopicConfig.RETENTION_MS_CONFIG));
        assertEquals("-1", topic.configs().get(TopicConfig.RETENTION_BYTES_CONFIG));
    }
}
