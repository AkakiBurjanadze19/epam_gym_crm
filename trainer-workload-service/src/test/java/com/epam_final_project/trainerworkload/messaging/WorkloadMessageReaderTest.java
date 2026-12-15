package com.epam_final_project.trainerworkload.messaging;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorkloadMessageReaderTest {

    private static final String VALID = """
            {"trainingId":42,"trainerUsername":"Jane.Smith","trainerFirstName":"Jane","trainerLastName":"Smith",
             "isActive":true,"trainingDate":"2024-01-15","trainingDuration":60,"actionType":"ADD"}""";

    private static ValidatorFactory validatorFactory;
    private static WorkloadMessageReader reader;

    @BeforeAll
    static void setUp() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        // Like Boot's ObjectMapper with this service's spring.jackson.* settings
        ObjectMapper objectMapper = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        reader = new WorkloadMessageReader(objectMapper, validatorFactory.getValidator());
    }

    @AfterAll
    static void tearDown() {
        validatorFactory.close();
    }

    private static Message<Object> message(Object payload, String typeId) {
        MessageBuilder<Object> builder = MessageBuilder.withPayload(payload);
        if (typeId != null) {
            builder.setHeader(WorkloadMessageReader.TYPE_ID_PROPERTY, typeId);
        }
        return builder.build();
    }

    @Test
    void read_shouldParseAValidTextMessage() {
        TrainerWorkloadRequestDto request = reader.read(message(VALID, "trainerWorkload"));

        assertEquals(42L, request.trainingId());
        assertEquals("Jane.Smith", request.trainerUsername());
        assertEquals(LocalDate.of(2024, 1, 15), request.trainingDate());
        assertEquals(60, request.trainingDuration());
        assertEquals(TrainerWorkloadRequestDto.ActionType.ADD, request.actionType());
    }

    @Test
    void read_shouldAcceptUtf8Bytes_andAMissingTypeId() {
        TrainerWorkloadRequestDto request = reader.read(message(VALID.getBytes(StandardCharsets.UTF_8), null));

        assertEquals(42L, request.trainingId());
    }

    @Test
    void read_shouldIgnoreUnknownFields() {
        String withExtra = VALID.replace("}", ",\"fieldAddedLater\":\"x\",\"nested\":{\"a\":1}}");

        assertEquals(42L, reader.read(message(withExtra, "trainerWorkload")).trainingId());
    }

    @Test
    void read_shouldRejectAnotherMessageType() {
        InvalidWorkloadMessageException e = assertThrows(InvalidWorkloadMessageException.class,
                () -> reader.read(message(VALID, "somethingElse")));

        assertEquals(DeadLetterReason.UNKNOWN_TYPE, e.getReason());
        assertTrue(e.getMessage().contains("somethingElse"));
    }

    @Test
    void read_shouldRejectANonTextPayload() {
        InvalidWorkloadMessageException e = assertThrows(InvalidWorkloadMessageException.class,
                () -> reader.read(message(Map.of("trainingId", 1), "trainerWorkload")));

        assertEquals(DeadLetterReason.UNSUPPORTED_PAYLOAD, e.getReason());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"trainingId\":",                                  // truncated
            "not json at all",
            "[1,2,3]",                                           // wrong shape
            "null",
            "{\"trainingId\":\"abc\"}",                          // wrong value type
            "{\"actionType\":\"UPSERT\"}",                       // unknown action
            "{\"trainingDate\":\"15/01/2024\"}"                  // not an ISO date
    })
    void read_shouldRejectMalformedJson(String body) {
        InvalidWorkloadMessageException e = assertThrows(InvalidWorkloadMessageException.class,
                () -> reader.read(message(body, "trainerWorkload")));

        assertEquals(DeadLetterReason.MALFORMED_JSON, e.getReason());
    }

    @Test
    void read_shouldRejectMissingAndInvalidFields_listingEveryField() {
        String invalid = """
                {"trainingId":42,"trainerUsername":"","trainerLastName":"Smith","isActive":true,
                 "trainingDate":"2024-01-15","trainingDuration":0,"actionType":"ADD"}""";

        InvalidWorkloadMessageException e = assertThrows(InvalidWorkloadMessageException.class,
                () -> reader.read(message(invalid, "trainerWorkload")));

        assertEquals(DeadLetterReason.VALIDATION_FAILED, e.getReason());
        assertEquals("trainerFirstName: Trainer first name is required; "
                + "trainerUsername: Trainer username is required; "
                + "trainingDuration: Training duration must be positive", e.getMessage());
    }
}
