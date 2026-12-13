package com.epam_final_project.integration;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Actuator endpoints as a self-registered trainee sees them, through the real security filter chain.
 *
 * <p>The test profile switches actuator off, so this context loads every {@code management.*} property of
 * {@code application-dev.properties} (the profile Docker Compose runs) on top of it. What is proven here is
 * therefore the dev exposure list and health settings, not a copy of them. The other profiles are checked
 * on file level by {@code ActuatorAndLoggingConfigTest}.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        // own in-memory database, so this context can't disturb the schema of other test contexts
        "spring.datasource.url=jdbc:h2:mem:actuator_exposure_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        // seed the training types after Hibernate builds the schema (TrainingTypeHealthIndicator needs them)
        "spring.jpa.defer-datasource-initialization=true"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ActuatorExposureIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private String traineeToken;

    @DynamicPropertySource
    static void devManagementSettings(DynamicPropertyRegistry registry) throws IOException {
        Properties dev = PropertiesLoaderUtils.loadProperties(new ClassPathResource("application-dev.properties"));
        dev.stringPropertyNames().stream()
                .filter(key -> key.startsWith("management."))
                .forEach(key -> registry.add(key, () -> dev.getProperty(key)));
        // dev relies on the default (enabled) here; the test profile turns it off
        registry.add("management.endpoint.health.enabled", () -> "true");
    }

    @BeforeEach
    void registerAndLoginTrainee() throws Exception {
        MvcResult registration = mockMvc.perform(post("/api/trainees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Probe\",\"lastName\":\"" + uniqueLastName() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String body = registration.getResponse().getContentAsString();
        String username = JsonPath.read(body, "$.username");
        String password = JsonPath.read(body, "$.password");

        MvcResult login = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        traineeToken = JsonPath.read(login.getResponse().getContentAsString(), "$.token");
    }

    @ParameterizedTest
    @ValueSource(strings = {"env", "beans", "loggers", "loggers/org.springframework.web", "configprops",
            "mappings", "conditions", "heapdump", "threaddump", "circuitbreakers", "caches", "scheduledtasks"})
    void adminEndpoints_shouldNotExist_evenForAuthenticatedUser(String endpoint) throws Exception {
        mockMvc.perform(get("/actuator/" + endpoint).header("Authorization", bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void changingLogLevel_shouldNotBePossible() throws Exception {
        mockMvc.perform(post("/actuator/loggers/org.springframework.web").header("Authorization", bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"configuredLevel\":\"DEBUG\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void health_shouldShowOnlyStatus_anonymouslyAndWithToken() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist())
                .andExpect(jsonPath("$.details").doesNotExist());
        mockMvc.perform(get("/actuator/health").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void healthProbes_shouldBePublic() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk())
                .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void prometheusAndInfo_shouldBePublic() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/info")).andExpect(status().isOk());
    }

    @Test
    void metrics_shouldRequireJwt() throws Exception {
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/metrics").header("Authorization", bearer())).andExpect(status().isOk());
    }

    private String bearer() {
        return "Bearer " + traineeToken;
    }

    private static String uniqueLastName() {
        // letters only: the username is First.Last
        StringBuilder name = new StringBuilder("Actuator");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            name.append((char) ('a' + random.nextInt(26)));
        }
        return name.toString();
    }
}
