package com.epam_final_project.trainerworkload.component;

import org.junit.platform.suite.api.ConfigurationParameter;
import org.junit.platform.suite.api.IncludeEngines;
import org.junit.platform.suite.api.SelectClasspathResource;
import org.junit.platform.suite.api.Suite;

import static io.cucumber.junit.platform.engine.Constants.GLUE_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PROPERTY_NAME;
import static io.cucumber.junit.platform.engine.Constants.PLUGIN_PUBLISH_QUIET_PROPERTY_NAME;

/**
 * Component tests of the trainer workload service, written in Gherkin ({@code features/component/*.feature}).
 * The whole service runs in one Spring context with its real inputs and outputs: notifications on an embedded
 * ActiveMQ broker, MongoDB in Docker (Testcontainers) and the REST API behind the full security chain. Run by
 * Surefire like any other test class; the report is written to {@code target/cucumber-reports}.
 */
@Suite
@IncludeEngines("cucumber")
@SelectClasspathResource("features/component")
@ConfigurationParameter(key = GLUE_PROPERTY_NAME, value = "com.epam_final_project.trainerworkload.component")
@ConfigurationParameter(key = PLUGIN_PROPERTY_NAME,
        value = "pretty, html:target/cucumber-reports/workload-component-tests.html")
@ConfigurationParameter(key = PLUGIN_PUBLISH_QUIET_PROPERTY_NAME, value = "true")
public class CucumberComponentTest {
}
