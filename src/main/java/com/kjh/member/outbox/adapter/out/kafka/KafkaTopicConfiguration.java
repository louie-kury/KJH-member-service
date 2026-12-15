package com.kjh.member.outbox.adapter.out.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfiguration {

    static final String PROFILE_TOPIC = "member.profile.v1";
    static final String PHOTO_TOPIC = "member.photo.v1";

    // Compaction keeps the latest event per account UUID with no time limit, so a consumer that subscribes later
    // still reads every member.profile.withdrawn (nothing follows it for the same key).
    @Bean
    public NewTopic memberProfileTopic() {
        return TopicBuilder.name(PROFILE_TOPIC).compact().build();
    }

    // Every release must survive delayed consumption; keep records until an explicit retention policy is agreed.
    @Bean
    public NewTopic memberPhotoTopic() {
        return TopicBuilder.name(PHOTO_TOPIC)
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, TopicConfig.CLEANUP_POLICY_DELETE)
                .config(TopicConfig.RETENTION_MS_CONFIG, "-1")
                .config(TopicConfig.RETENTION_BYTES_CONFIG, "-1")
                .build();
    }
}
