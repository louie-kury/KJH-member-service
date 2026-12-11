package com.kjh.member.outbox.adapter.out.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfiguration {

    static final String PROFILE_TOPIC = "member.profile.v1";

    // Compaction keeps the latest event per account UUID with no time limit, so a consumer that subscribes later
    // still reads every member.profile.withdrawn (nothing follows it for the same key).
    @Bean
    public NewTopic memberProfileTopic() {
        return TopicBuilder.name(PROFILE_TOPIC).compact().build();
    }
}
