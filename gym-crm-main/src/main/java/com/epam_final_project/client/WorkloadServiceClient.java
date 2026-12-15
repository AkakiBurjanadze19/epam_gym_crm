package com.epam_final_project.client;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;
import com.epam_final_project.exception.WorkloadServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Synchronous REST client of the trainer workload service, used only to read a trainer's workload summary:
 * a query whose answer the HTTP request is waiting for. Workload notifications (ADD/DELETE) are not sent
 * from here: they go through the transactional outbox to ActiveMQ ({@code WorkloadMessagePublisher}).
 */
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
