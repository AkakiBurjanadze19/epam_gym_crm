package com.epam_final_project.messaging;

import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jms.support.converter.MappingJackson2MessageConverter;
import org.springframework.jms.support.converter.MessageConverter;
import org.springframework.jms.support.converter.MessageType;

import java.util.Map;

/**
 * JSON on the wire for every message the app sends. Boot's auto-configured {@code JmsTemplate} picks up the
 * {@link MessageConverter} bean, so {@code convertAndSend(queue, dto)} produces a {@code TextMessage} with the
 * DTO as JSON.
 * <p>
 * The message type travels in the {@value #TYPE_ID_PROPERTY} property as a logical id
 * ({@value #WORKLOAD_TYPE_ID}), not as a Java class name: the two services don't share classes, and a consumer
 * must never be told by a header which class to instantiate.
 */
@Configuration
public class WorkloadMessagingConfig {

    /** JMS property holding the logical message type. */
    public static final String TYPE_ID_PROPERTY = "_type";
    /** Logical type id of a trainer workload notification. */
    public static final String WORKLOAD_TYPE_ID = "trainerWorkload";

    @Bean
    public MessageConverter jacksonJmsMessageConverter(ObjectMapper objectMapper) {
        MappingJackson2MessageConverter converter = new MappingJackson2MessageConverter();
        converter.setTargetType(MessageType.TEXT);
        converter.setTypeIdPropertyName(TYPE_ID_PROPERTY);
        converter.setTypeIdMappings(Map.of(WORKLOAD_TYPE_ID, TrainerWorkloadRequestDto.class));
        // A copy: dates as ISO-8601 strings ("2026-12-20") without changing the app's own ObjectMapper
        converter.setObjectMapper(objectMapper.copy().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS));
        return converter;
    }
}
