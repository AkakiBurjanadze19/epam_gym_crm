package com.epam_final_project.client;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.exception.WorkloadServiceException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Service
public class WorkloadServiceClient {
    private static final Logger log = LoggerFactory.getLogger(WorkloadServiceClient.class);
    private static final String TRANSACTION_ID_HEADER = "X-Transaction-ID";

    private final RestClient restClient;
    private final JwtService jwtService;

    public WorkloadServiceClient(
            RestClient.Builder restClientBuilder,
            JwtService jwtService,
            @Value("${trainer.workload.service.url:http://trainer-workload-service:8083}") String workloadServiceUrl) {
        this.restClient = restClientBuilder
                .baseUrl(workloadServiceUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .requestInterceptor((request, body, execution) -> {
                    // Propagate Transaction ID to downstream service
                    String transactionId = MDC.get("transactionId");
                    if (transactionId != null) {
                        request.getHeaders().set(TRANSACTION_ID_HEADER, transactionId);
                    }
                    return execution.execute(request, body);
                })
                .build();
        this.jwtService = jwtService;
    }

    /**
     * Immediate delivery of an outbox event right after the business transaction committed:
     * {@link #deliver} through the {@code workloadService} circuit breaker, without retries
     * (the outbox processor retries). While the circuit is open it throws
     * {@link CallNotPermittedException} without calling the service. Permanent client errors
     * (see {@link WorkloadServiceException#isPermanent()}) don't count as circuit-breaker failures.
     */
    @CircuitBreaker(name = "workloadService")
    public void sendWorkloadData(TrainerWorkloadRequestDto request) {
        deliver(request);
    }

    /**
     * Performs the HTTP call only: no circuit breaker, no retries, no outbox writes.
     * Throws {@link WorkloadServiceException} on any failure, carrying the HTTP status when the
     * service answered. The outbox processor uses this directly.
     */
    public void deliver(TrainerWorkloadRequestDto request) {
        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");

        log.info("Sending workload data to trainer-workload-service: training={}, trainer={}, action={}, date={}, duration={}",
                request.trainingId(), request.trainerUsername(), request.actionType(), request.trainingDate(), request.trainingDuration());

        try {
            restClient.post()
                    .uri("/api/trainer-workload")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken)
                    .body(request)
                    .retrieve()
                    .toBodilessEntity();

            log.info("Successfully sent workload data for trainer: {}", request.trainerUsername());
        } catch (RestClientResponseException e) {
            log.error("Failed to send workload data: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new WorkloadServiceException("Workload service returned " + e.getStatusCode() + ": " + e.getResponseBodyAsString(),
                    e.getStatusCode().value(), e);
        } catch (Exception e) {
            log.error("Error sending workload data: {}", e.getMessage());
            throw new WorkloadServiceException("Error sending workload data: " + e.getMessage(), e);
        }
    }

    /**
     * Reads a trainer's workload summary (service token, no circuit breaker: there is no sensible
     * fallback data). Throws {@link WorkloadServiceException} when the service can't answer.
     */
    public TrainerWorkloadSummaryDto getTrainerSummary(String trainerUsername, Integer year) {
        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");
        try {
            RestClient.RequestHeadersSpec<?> request = year == null
                    ? restClient.get().uri("/api/trainer-workload/summary/{username}", trainerUsername)
                    : restClient.get().uri("/api/trainer-workload/summary/{username}/{year}", trainerUsername, year);
            return request
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + serviceToken)
                    .retrieve()
                    .body(TrainerWorkloadSummaryDto.class);
        } catch (RestClientResponseException e) {
            log.error("Workload summary request failed: status={}, body={}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new WorkloadServiceException("Workload service returned " + e.getStatusCode(), e.getStatusCode().value(), e);
        } catch (Exception e) {
            log.error("Error reading workload summary: {}", e.getMessage());
            throw new WorkloadServiceException("Error reading workload summary: " + e.getMessage(), e);
        }
    }
}
