package com.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {
    @Bean
    public NewTopic claimCreateRequestTopic() {
        return TopicBuilder.name("claim-create-request")
                .partitions(1)
                .replicas(1)
                .build();
    }
    @Bean
    public NewTopic claimApprovedTopic() {
        return TopicBuilder.name("claim-request-approved")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic claimAcceptedEventTopic() {
        return TopicBuilder.name("claim-accepted-event")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic claimStatusChangedTopic() {
        return TopicBuilder.name("claim-status-changed")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic pickupAwaitingDatesTopic() {
        return TopicBuilder.name("pickup-awaiting-dates")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic pickupDatesOfferedTopic() {
        return TopicBuilder.name("pickup-dates-offered")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic pickupScheduledTopic() {
        return TopicBuilder.name("pickup-scheduled")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic pickupReleasedTopic() {
        return TopicBuilder.name("pickup-released")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic pickupOtpTopic() {
        return TopicBuilder.name("pickup-otp")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic pickupCollectedTopic() {
        return TopicBuilder.name("pickup-collected")
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic ngoItemNoShowTopic() {
        return TopicBuilder.name("ngo-item-no-show")
                .partitions(1)
                .replicas(1)
                .build();
    }
}
