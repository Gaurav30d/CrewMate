package com.crewmate.notification.config;

import com.crewmate.notification.dto.TaskReminderEvent;
import com.crewmate.notification.exception.InvalidTaskReminderEventException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.JacksonMapperUtils;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import org.springframework.kafka.support.serializer.StringOrBytesSerializer;
import org.springframework.util.backoff.FixedBackOff;

import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Configures Kafka consumers, JSON deserialization, retries, and dead-letter handling for notifications.
 */
@Configuration
@EnableKafka
public class KafkaConsumerConfig {

    @Bean
    public ConsumerFactory<String, TaskReminderEvent> taskReminderConsumerFactory(
            @Value("${spring.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers,
            @Value("${spring.kafka.consumer.group-id:crewmate-notification-group}") String groupId,
            @Value("${spring.kafka.consumer.auto-offset-reset:earliest}") String autoOffsetReset
    ) {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, autoOffsetReset);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);

        return new DefaultKafkaConsumerFactory<>(
                props,
                () -> new ErrorHandlingDeserializer<>(new StringDeserializer()),
                () -> {
                    JacksonJsonDeserializer<TaskReminderEvent> valueDeserializer =
                            new JacksonJsonDeserializer<>(
                                    TaskReminderEvent.class,
                                    JacksonMapperUtils.enhancedJsonMapper(),
                                    false
                            ).trustedPackages("com.crewmate.notification.dto");
                    return new ErrorHandlingDeserializer<>(valueDeserializer);
                }
        );
    }

    @Bean
    public ProducerFactory<Object, Object> deadLetterProducerFactory(
            @Value("${spring.kafka.bootstrap-servers:localhost:9092}") String bootstrapServers
    ) {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);

        Map<Class<?>, Serializer<?>> delegates = new LinkedHashMap<>();
        delegates.put(byte[].class, new ByteArraySerializer());
        delegates.put(String.class, new StringSerializer());
        delegates.put(
                Object.class,
                new JacksonJsonSerializer<>(JacksonMapperUtils.enhancedJsonMapper()).noTypeInfo()
        );

        return new DefaultKafkaProducerFactory<>(
                props,
                new StringOrBytesSerializer(),
                new DelegatingByTypeSerializer(delegates, true)
        );
    }

    @Bean
    public KafkaTemplate<Object, Object> deadLetterKafkaTemplate(
            ProducerFactory<Object, Object> deadLetterProducerFactory
    ) {
        return new KafkaTemplate<>(deadLetterProducerFactory);
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<Object, Object> deadLetterKafkaTemplate,
            @Value("${crewmate.kafka.topics.task-reminders-dlt:task-reminders-dlt}") String dltTopic,
            @Value("${crewmate.kafka.consumer.retry-backoff-ms:1000}") long retryBackoffMs,
            @Value("${crewmate.kafka.consumer.max-retries:2}") long maxRetries
    ) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                deadLetterKafkaTemplate,
                (record, ex) -> new TopicPartition(dltTopic, -1)
        );
        DefaultErrorHandler errorHandler = new DefaultErrorHandler(
                recoverer,
                new FixedBackOff(retryBackoffMs, maxRetries)
        );
        errorHandler.addNotRetryableExceptions(
                InvalidTaskReminderEventException.class,
                IllegalArgumentException.class
        );
        return errorHandler;
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, TaskReminderEvent> taskReminderKafkaListenerContainerFactory(
            ConsumerFactory<String, TaskReminderEvent> taskReminderConsumerFactory,
            DefaultErrorHandler kafkaErrorHandler,
            @Value("${spring.kafka.listener.auto-startup:true}") boolean autoStartup
    ) {
        ConcurrentKafkaListenerContainerFactory<String, TaskReminderEvent> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(taskReminderConsumerFactory);
        factory.setCommonErrorHandler(kafkaErrorHandler);
        factory.setAutoStartup(autoStartup);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        return factory;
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
    public NewTopic taskRemindersDltTopic(
            @Value("${crewmate.kafka.topics.task-reminders-dlt:task-reminders-dlt}") String dltTopicName,
            @Value("${crewmate.kafka.topics.task-reminders-replicas:1}") int replicas
    ) {
        return TopicBuilder.name(dltTopicName)
                .partitions(1)
                .replicas(replicas)
                .build();
    }

    @Bean
    public Clock utcClock() {
        return Clock.systemUTC();
    }
}
