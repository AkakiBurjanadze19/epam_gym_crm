package com.epam_final_project.integration;

import com.epam_final_project.integration.support.ApiClient;
import com.epam_final_project.integration.support.ApiClient.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.epam_final_project.integration.support.MicroservicesEnvironment.EUREKA_PASSWORD;
import static com.epam_final_project.integration.support.MicroservicesEnvironment.EUREKA_USERNAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Health of the services and the Eureka registry. */
public class DiscoverySteps {

    private final World world;

    public DiscoverySteps(World world) {
        this.world = world;
    }

    @Then("the health of {string} is {string}")
    public void healthIs(String service, String status) {
        assertThat(world.environment.service(service).healthStatus()).isEqualTo(status);
    }

    @When("the Eureka registry is read with the Eureka credentials")
    public void registryWithCredentials() {
        world.remember(readRegistry(EUREKA_USERNAME, EUREKA_PASSWORD));
    }

    @When("the Eureka registry is read with the password {string}")
    public void registryWithPassword(String password) {
        world.remember(readRegistry(EUREKA_USERNAME, password));
    }

    @When("the Eureka registry is read without credentials")
    public void registryWithoutCredentials() {
        world.remember(ApiClient.get(world.environment.eurekaUrl() + "/eureka/apps", null));
    }

    @Then("the registry eventually lists {string} as UP")
    public void registryListsUp(String application) {
        await(application + " in the Eureka registry").atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            ApiResponse registry = readRegistry(EUREKA_USERNAME, EUREKA_PASSWORD);
            assertThat(instanceStatuses(registry.json(), application)).contains("UP");
        });
    }

    private ApiResponse readRegistry(String username, String password) {
        return ApiClient.getWithBasicAuth(world.environment.eurekaUrl() + "/eureka/apps", username, password);
    }

    /** Eureka's JSON uses an object instead of a one-element array, so both shapes are read. */
    private static List<String> instanceStatuses(JsonNode registry, String application) {
        List<String> statuses = new ArrayList<>();
        for (JsonNode app : asList(registry.path("applications").path("application"))) {
            if (application.equals(app.path("name").asText())) {
                for (JsonNode instance : asList(app.path("instance"))) {
                    statuses.add(instance.path("status").asText());
                }
            }
        }
        return statuses;
    }

    private static List<JsonNode> asList(JsonNode node) {
        List<JsonNode> list = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(list::add);
        } else if (!node.isMissingNode()) {
            list.add(node);
        }
        return list;
    }
}
