package com.epam_final_project.integration;

import io.cucumber.java.en.Then;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** The transaction ID of a request in the logs of both services. */
public class ObservabilitySteps {

    private final World world;

    public ObservabilitySteps(World world) {
        this.world = world;
    }

    @Then("the main app logs {string} with the transaction ID of the response")
    public void mainAppLogs(String fragment) {
        String transactionId = transactionId();
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(world.environment.mainApp().logLinesContaining(fragment, transactionId))
                        .as("main app log lines with %s and %s", fragment, transactionId).isNotEmpty());
    }

    @Then("the workload service eventually logs {string} with the transaction ID of the response")
    public void workloadServiceLogs(String fragment) {
        String transactionId = transactionId();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(world.environment.workloadService().logLinesContaining(fragment, transactionId))
                        .as("workload service log lines with %s and %s", fragment, transactionId).isNotEmpty());
    }

    private String transactionId() {
        String transactionId = world.lastResponse().header("X-Transaction-ID");
        assertThat(transactionId).as("X-Transaction-ID of the last response").isNotBlank();
        return transactionId;
    }
}
