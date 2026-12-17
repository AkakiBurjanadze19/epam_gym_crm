package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.trainerworkload.support.WithMongoContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Actuator as the container runs it ({@code docker} profile, application.yml unchanged): health, info and
 * prometheus are public; any other path outside the API (also the former H2 console path) is denied by the
 * security chain (401 without a service token, 403 with one), and the endpoints behind it are not exposed either.
 * The docker profile's MongoDB URI is replaced by the test container's ({@link WithMongoContainer}).
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min",
        "app.jwt.service-password=unused",
        // the docker profile points at the Compose broker and requires credentials: use the embedded one
        "spring.activemq.broker-url=vm://workload-docker-${random.uuid}?broker.persistent=false&broker.useJmx=false",
        "spring.activemq.user=",
        "spring.activemq.password="
})
@AutoConfigureMockMvc
@ActiveProfiles("docker")
@WithMongoContainer
class WorkloadActuatorExposureTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @Test
    void health_shouldShowOnlyStatus() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void prometheusAndInfo_shouldBeAvailable() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/info")).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/metrics", "/actuator/circuitbreakers", "/actuator/env", "/actuator/beans",
            "/actuator/loggers", "/actuator/heapdump", "/h2-console", "/h2-console/"})
    void adminEndpointsAndOtherPaths_shouldBeDeniedAnonymously(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/metrics", "/actuator/env", "/actuator/heapdump", "/h2-console/"})
    void adminEndpointsAndOtherPaths_shouldBeDenied_evenWithAServiceToken(String path) throws Exception {
        mockMvc.perform(get(path).header("Authorization",
                        "Bearer " + jwtService.generateServiceToken("trainer-workload-service")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Access denied"));
    }
}
