package com.epam_final_project.client;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.exception.WorkloadServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/** The REST client is only used to read summaries; notifications go through ActiveMQ. */
class WorkloadServiceClientTest {

    private static final String BASE_URL = "http://workload.test";
    private static final String JWT_SECRET = "test-secret-key-that-is-at-least-32-characters-long";

    private MockRestServiceServer server;
    private WorkloadServiceClient client;

    private static final String EMPTY_SUMMARY = """
            {"trainerUsername":"Jane.Smith","trainerFirstName":"","trainerLastName":"",
             "trainerStatus":false,"yearlySummaries":[]}
            """;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new WorkloadServiceClient(builder, new JwtService(JWT_SECRET, 60_000, 60_000), BASE_URL);
    }

    @Test
    void getTrainerSummary_shouldSendShortLivedTokenAddressedToWorkloadService() {
        // Arrange
        JwtService verifier = new JwtService(JWT_SECRET, 60_000, 60_000);
        server.expect(requestTo(BASE_URL + "/api/trainer-workload/summary/Jane.Smith"))
                .andExpect(req -> {
                    String token = req.getHeaders().getFirst("Authorization").substring("Bearer ".length());
                    assertTrue(verifier.isServiceTokenFor(token, "trainer-workload-service"));
                    assertTrue(Duration.between(verifier.extractIssuedAt(token), verifier.extractExpiration(token))
                            .compareTo(Duration.ofSeconds(60)) <= 0);
                })
                .andRespond(withSuccess(EMPTY_SUMMARY, MediaType.APPLICATION_JSON));

        // Act
        client.getTrainerSummary("Jane.Smith", null);

        // Assert
        server.verify();
    }

    @Test
    void getTrainerSummary_shouldThrowExceptionWithoutStatus_whenNoResponse() {
        server.expect(requestTo(BASE_URL + "/api/trainer-workload/summary/Jane.Smith"))
                .andRespond(withException(new java.net.ConnectException("Connection refused")));

        WorkloadServiceException ex = assertThrows(WorkloadServiceException.class,
                () -> client.getTrainerSummary("Jane.Smith", null));
        assertNull(ex.getStatus());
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

        WorkloadServiceException ex = assertThrows(WorkloadServiceException.class,
                () -> client.getTrainerSummary("Jane.Smith", null));
        assertEquals(500, ex.getStatus());
    }
}
