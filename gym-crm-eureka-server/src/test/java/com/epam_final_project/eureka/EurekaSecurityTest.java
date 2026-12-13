package com.epam_final_project.eureka;

import com.epam_final_project.eureka.config.EurekaSecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Registry API and dashboard need HTTP Basic; only the health check is public. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "EUREKA_USERNAME=eureka-test",
        "EUREKA_PASSWORD=test-password-123",
        "logging.level.com.netflix=WARN"
})
class EurekaSecurityTest {

    private static final String USER = "eureka-test";
    private static final String PASSWORD = "test-password-123";
    private static final String PROBE_INSTANCE = """
            {"instance":{"instanceId":"probe-1","hostName":"evil.example","app":"AUDIT-PROBE",
             "ipAddr":"10.0.0.66","status":"UP","port":{"$":8083,"@enabled":"true"},
             "dataCenterInfo":{"@class":"com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo","name":"MyOwn"}}}
            """;

    @Autowired
    private TestRestTemplate rest;

    private TestRestTemplate authenticated() {
        return rest.withBasicAuth(USER, PASSWORD);
    }

    private static HttpEntity<String> json(String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        return new HttpEntity<>(body, headers);
    }

    @Test
    void health_shouldBePublic() {
        ResponseEntity<String> response = rest.getForEntity("/actuator/health", String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("{\"status\":\"UP\"}", response.getBody(), "status only, no components or details");
    }

    @Test
    void health_shouldShowOnlyStatus_evenWithCredentials() {
        ResponseEntity<String> response = authenticated().getForEntity("/actuator/health", String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("{\"status\":\"UP\"}", response.getBody());
    }

    @Test
    void registry_shouldReturn401_withoutCredentials() {
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity("/eureka/apps", String.class).getStatusCode());
    }

    @Test
    void registry_shouldReturn401_withWrongPassword() {
        assertEquals(HttpStatus.UNAUTHORIZED,
                rest.withBasicAuth(USER, "wrong").getForEntity("/eureka/apps", String.class).getStatusCode());
    }

    @Test
    void registry_shouldReturn200_withCredentials() {
        assertEquals(HttpStatus.OK, authenticated().getForEntity("/eureka/apps", String.class).getStatusCode());
    }

    @Test
    void dashboard_shouldReturn401_withoutCredentials_and200_withCredentials() {
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity("/", String.class).getStatusCode());
        assertEquals(HttpStatus.OK, authenticated().getForEntity("/", String.class).getStatusCode());
    }

    @Test
    void otherActuatorEndpoints_shouldRequireCredentials() {
        assertEquals(HttpStatus.UNAUTHORIZED, rest.getForEntity("/actuator/info", String.class).getStatusCode());
    }

    @Test
    void register_shouldReturn401_withoutCredentials_andRegisterNothing() {
        ResponseEntity<String> response = rest.exchange("/eureka/apps/AUDIT-PROBE", HttpMethod.POST,
                json(PROBE_INSTANCE), String.class);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        String apps = authenticated().getForEntity("/eureka/apps", String.class).getBody();
        assertNotNull(apps);
        assertFalse(apps.contains("AUDIT-PROBE"));
    }

    @Test
    void registerAndDeregister_shouldWork_withCredentials_withoutCsrfToken() {
        ResponseEntity<String> registered = authenticated().exchange("/eureka/apps/AUDIT-PROBE", HttpMethod.POST,
                json(PROBE_INSTANCE), String.class);
        assertEquals(HttpStatus.NO_CONTENT, registered.getStatusCode());

        assertEquals(HttpStatus.UNAUTHORIZED, rest.exchange("/eureka/apps/AUDIT-PROBE/probe-1",
                HttpMethod.DELETE, null, String.class).getStatusCode());

        assertEquals(HttpStatus.OK, authenticated().exchange("/eureka/apps/AUDIT-PROBE/probe-1",
                HttpMethod.DELETE, null, String.class).getStatusCode());
    }

    @Test
    void userDetailsService_shouldFailFast_whenCredentialsMissing() {
        EurekaSecurityConfig config = new EurekaSecurityConfig();
        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();

        assertThrows(IllegalStateException.class, () -> config.eurekaUserDetailsService("", "secret", encoder));
        assertThrows(IllegalStateException.class, () -> config.eurekaUserDetailsService("eureka", "", encoder));
        assertThrows(IllegalStateException.class, () -> config.eurekaUserDetailsService("eureka", "  ", encoder));
    }
}
