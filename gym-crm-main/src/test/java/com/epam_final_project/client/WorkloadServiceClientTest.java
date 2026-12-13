package com.epam_final_project.client;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.exception.WorkloadServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class WorkloadServiceClientTest {

    private static final String BASE_URL = "http://workload.test";
    private static final String JWT_SECRET = "test-secret-key-that-is-at-least-32-characters-long";

    private MockRestServiceServer server;
    private WorkloadServiceClient client;

    private final TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
            5L, "Jane.Smith", "Jane", "Smith", true,
            LocalDate.of(2024, 1, 15), 60, TrainerWorkloadRequestDto.ActionType.ADD);

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new WorkloadServiceClient(builder, new JwtService(JWT_SECRET, 60_000, 60_000), BASE_URL);
    }

    @Test
    void deliver_shouldPostWithServiceToken_whenServiceAccepts() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/api/trainer-workload"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")))
                .andExpect(jsonPath("$.trainerUsername").value("Jane.Smith"))
                .andExpect(jsonPath("$.actionType").value("ADD"))
                .andRespond(withSuccess());

        // Act
        client.deliver(request);

        // Assert
        server.verify();
    }

    @Test
    void deliver_shouldSendShortLivedTokenAddressedToWorkloadService() {
        // Arrange
        JwtService verifier = new JwtService(JWT_SECRET, 60_000, 60_000);
        server.expect(requestTo(BASE_URL + "/api/trainer-workload"))
                .andExpect(req -> {
                    String token = req.getHeaders().getFirst("Authorization").substring("Bearer ".length());
                    assertTrue(verifier.isServiceTokenFor(token, "trainer-workload-service"));
                    assertTrue(Duration.between(verifier.extractIssuedAt(token), verifier.extractExpiration(token))
                            .compareTo(Duration.ofSeconds(60)) <= 0);
                })
                .andRespond(withSuccess());

        // Act
        client.deliver(request);

        // Assert
        server.verify();
    }

    @Test
    void deliver_shouldThrowTransientExceptionWithStatus_whenServiceFails() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/api/trainer-workload"))
                .andRespond(withServerError().body("boom"));

        // Act + Assert
        WorkloadServiceException ex = assertThrows(WorkloadServiceException.class, () -> client.deliver(request));
        assertTrue(ex.getMessage().contains("500"));
        assertEquals(500, ex.getStatus());
        assertFalse(ex.isPermanent());
    }

    @Test
    void deliver_shouldThrowPermanentException_whenServiceRejectsTheRequest() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/api/trainer-workload"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("{\"message\":\"Validation failed\"}"));

        // Act + Assert
        WorkloadServiceException ex = assertThrows(WorkloadServiceException.class, () -> client.deliver(request));
        assertEquals(400, ex.getStatus());
        assertTrue(ex.isPermanent());
    }

    @Test
    void deliver_shouldTreatUnauthorizedAsTransient() {
        // A 401 is a configuration problem (e.g. secret mismatch) that can be fixed: keep retrying
        server.expect(requestTo(BASE_URL + "/api/trainer-workload"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        WorkloadServiceException ex = assertThrows(WorkloadServiceException.class, () -> client.deliver(request));
        assertEquals(401, ex.getStatus());
        assertFalse(ex.isPermanent());
    }

    @Test
    void deliver_shouldThrowExceptionWithoutStatus_whenNoResponse() {
        server.expect(requestTo(BASE_URL + "/api/trainer-workload"))
                .andRespond(withException(new java.net.ConnectException("Connection refused")));

        WorkloadServiceException ex = assertThrows(WorkloadServiceException.class, () -> client.deliver(request));
        assertNull(ex.getStatus());
        assertFalse(ex.isPermanent());
    }

    @Test
    void failurePredicate_shouldNotRecordPermanentClientErrors() {
        WorkloadServiceFailurePredicate predicate = new WorkloadServiceFailurePredicate();

        assertFalse(predicate.test(new WorkloadServiceException("bad", 400, null)));
        assertFalse(predicate.test(new WorkloadServiceException("conflict", 409, null)));
        assertTrue(predicate.test(new WorkloadServiceException("down", 503, null)));
        assertTrue(predicate.test(new WorkloadServiceException("no response", (Throwable) null)));
        assertTrue(predicate.test(new IllegalStateException("anything else")));
    }

    @Test
    void getTrainerSummary_shouldGetWithServiceTokenAndParseBody() {
        server.expect(requestTo(BASE_URL + "/api/trainer-workload/summary/Jane.Smith"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", org.hamcrest.Matchers.startsWith("Bearer ")))
                .andRespond(withSuccess("""
                        {"trainerUsername":"Jane.Smith","trainerFirstName":"Jane","trainerLastName":"Smith",
                         "trainerStatus":true,"yearlySummaries":[{"year":2024,
                         "monthlySummaries":[{"month":1,"trainingSummaryDuration":105}]}]}
                        """, org.springframework.http.MediaType.APPLICATION_JSON));

        var summary = client.getTrainerSummary("Jane.Smith", null);

        server.verify();
        assertEquals("Jane.Smith", summary.trainerUsername());
        assertEquals(105, summary.yearlySummaries().get(0).monthlySummaries().get(0).trainingSummaryDuration());
    }

    @Test
    void getTrainerSummary_shouldUseYearPath_whenYearGiven() {
        server.expect(requestTo(BASE_URL + "/api/trainer-workload/summary/Jane.Smith/2024"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"trainerUsername":"Jane.Smith","trainerFirstName":"","trainerLastName":"",
                         "trainerStatus":false,"yearlySummaries":[{"year":2024,"monthlySummaries":[]}]}
                        """, org.springframework.http.MediaType.APPLICATION_JSON));

        var summary = client.getTrainerSummary("Jane.Smith", 2024);

        server.verify();
        assertEquals(2024, summary.yearlySummaries().get(0).year());
    }

    @Test
    void getTrainerSummary_shouldThrowWorkloadServiceException_whenServiceFails() {
        server.expect(requestTo(BASE_URL + "/api/trainer-workload/summary/Jane.Smith"))
                .andRespond(withServerError());

        assertThrows(WorkloadServiceException.class, () -> client.getTrainerSummary("Jane.Smith", null));
    }
}
