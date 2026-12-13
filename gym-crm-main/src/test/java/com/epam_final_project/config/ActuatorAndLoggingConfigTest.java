package com.epam_final_project.config;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * File-level guard for every main-app profile: only harmless actuator endpoints, health without details,
 * and no logger level that writes request bodies or SQL bind values (passwords, tokens, their hashes).
 */
class ActuatorAndLoggingConfigTest {

    private static final Set<String> ALLOWED_ENDPOINTS = Set.of("health", "info", "metrics", "prometheus");

    @ParameterizedTest
    @ValueSource(strings = {"application.properties", "application-local.properties", "application-dev.properties",
            "application-stg.properties", "application-prod.properties"})
    void profile_shouldExposeOnlyMonitoringEndpoints(String file) throws IOException {
        Properties props = load(file);

        Set<String> exposed = Arrays.stream(props.getProperty("management.endpoints.web.exposure.include").split(","))
                .map(String::trim)
                .collect(Collectors.toSet());
        assertTrue(ALLOWED_ENDPOINTS.containsAll(exposed), file + " exposes " + exposed);
        assertNull(props.getProperty("management.endpoints.web.exposure.exclude"));
        assertEquals("never", props.getProperty("management.endpoint.health.show-details"), file);
    }

    @ParameterizedTest
    @ValueSource(strings = {"application.properties", "application-local.properties", "application-dev.properties",
            "application-stg.properties", "application-prod.properties"})
    void profile_shouldNotLogBodiesOrBindValues(String file) throws IOException {
        Properties props = load(file);

        String webLevel = props.getProperty("logging.level.org.springframework.web");
        if (webLevel != null) {
            assertFalse(Set.of("DEBUG", "TRACE", "ALL").contains(webLevel.trim().toUpperCase(Locale.ROOT)),
                    file + " logs request/response bodies (org.springframework.web=" + webLevel + ")");
        }
        assertNull(props.getProperty("logging.level.org.hibernate.orm.jdbc.bind"), file);
        assertNull(props.getProperty("logging.level.org.hibernate.type.descriptor.sql.BasicBinder"), file);
        assertNull(props.getProperty("logging.level.org.springframework.web.servlet.mvc.method.annotation"), file);
    }

    /** Read from the sources: on the test classpath src/test/resources/application.properties shadows the main one. */
    private static Properties load(String file) throws IOException {
        return PropertiesLoaderUtils.loadProperties(new FileSystemResource("src/main/resources/" + file));
    }
}
