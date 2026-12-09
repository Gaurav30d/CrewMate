package com.crewmate.content.config;

import com.crewmate.content.dto.TaskReminderEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;

/**
 * Configures Kafka topic definitions and JSON serialization for outbound task reminder events.
 */
@Configuration
public class KafkaProducerConfig {

    @Bean
    public ProducerFactory<String, TaskReminderEvent> taskReminderProducerFactory(
            @Value("${spring.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers
    ) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.RETRIES_CONFIG, 3);

        // Omit Java class type headers so consumers decouple from producer package names.
        JacksonJsonSerializer<TaskReminderEvent> valueSerializer =
                new JacksonJsonSerializer<TaskReminderEvent>(JacksonMapperUtils.enhancedJsonMapper())
                        .noTypeInfo();

        return new DefaultKafkaProducerFactory<>(props, new StringSerializer(), valueSerializer);
    }

    @Bean
    public KafkaTemplate<String, TaskReminderEvent> taskReminderKafkaTemplate(
            ProducerFactory<String, TaskReminderEvent> taskReminderProducerFactory
    ) {
        return new KafkaTemplate<>(taskReminderProducerFactory);
    }

    @Bean
    public NewTopic taskRemindersTopic(
            @Value("${crewmate.kafka.topics.task-reminders:task-reminders}") String topicName,
            @Value("${crewmate.kafka.topics.task-reminders-partitions:3}") int partitions,
            @Value("${crewmate.kafka.topics.task-reminders-replicas:1}") int replicas
    ) {
        return TopicBuilder.name(topicName)
                .partitions(partitions)
                .replicas(replicas)
                .build();
    }

    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }
}
