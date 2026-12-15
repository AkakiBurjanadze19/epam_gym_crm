package com.epam_final_project.trainerworkload.messaging;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns a message from the workload queue into a validated {@link TrainerWorkloadRequestDto}, or throws
 * {@link InvalidWorkloadMessageException} saying why it never can be.
 * <ul>
 *   <li>{@value #TYPE_ID_PROPERTY}: the producer sends {@value #WORKLOAD_TYPE_ID}. A message without the property is
 *       read as a workload message (the queue carries nothing else); one naming another type is rejected.</li>
 *   <li>Body: JSON text ({@code TextMessage}) or UTF-8 bytes ({@code BytesMessage}). It is parsed with Boot's
 *       {@code ObjectMapper} ({@code spring.jackson.*}: unknown fields ignored, ISO dates).</li>
 *   <li>Then the DTO's Bean Validation constraints.</li>
 * </ul>
 */
@Component
public class WorkloadMessageReader {

    /** JMS property with the logical message type (set by the main app's JSON converter). */
    public static final String TYPE_ID_PROPERTY = "_type";
    public static final String WORKLOAD_TYPE_ID = "trainerWorkload";

    private final ObjectMapper objectMapper;
    private final Validator validator;

    public WorkloadMessageReader(ObjectMapper objectMapper, Validator validator) {
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    public TrainerWorkloadRequestDto read(Message<?> message) {
        Object typeId = message.getHeaders().get(TYPE_ID_PROPERTY);
        if (typeId != null && !WORKLOAD_TYPE_ID.equals(typeId.toString())) {
            throw new InvalidWorkloadMessageException(DeadLetterReason.UNKNOWN_TYPE,
                    "Unexpected message type '" + typeId + "', expected '" + WORKLOAD_TYPE_ID + "'");
        }

        TrainerWorkloadRequestDto request = parse(bodyOf(message.getPayload()));

        Set<ConstraintViolation<TrainerWorkloadRequestDto>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .collect(Collectors.joining("; "));
            throw new InvalidWorkloadMessageException(DeadLetterReason.VALIDATION_FAILED, details);
        }
        return request;
    }

    private static String bodyOf(Object payload) {
        if (payload instanceof String text) {
            return text;
        }
        if (payload instanceof byte[] bytes) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        throw new InvalidWorkloadMessageException(DeadLetterReason.UNSUPPORTED_PAYLOAD,
                "Expected a JSON text or bytes message, got " + (payload == null ? "no body" : payload.getClass().getSimpleName()));
    }

    private TrainerWorkloadRequestDto parse(String json) {
        TrainerWorkloadRequestDto request;
        try {
            request = objectMapper.readValue(json, TrainerWorkloadRequestDto.class);
        } catch (JsonProcessingException e) {
            // getOriginalMessage(): the parser's reason without the echoed source text
            throw new InvalidWorkloadMessageException(DeadLetterReason.MALFORMED_JSON,
                    "Body is not a valid workload JSON document: " + e.getOriginalMessage());
        }
        if (request == null) {
            throw new InvalidWorkloadMessageException(DeadLetterReason.MALFORMED_JSON, "Body is JSON null");
        }
        return request;
    }
}
