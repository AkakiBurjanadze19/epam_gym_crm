package com.epam_final_project.integration;

import com.epam_final_project.integration.support.ApiClient;
import com.epam_final_project.integration.support.ApiClient.ApiResponse;
import com.epam_final_project.integration.support.MicroservicesEnvironment;
import com.fasterxml.jackson.databind.JsonNode;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.bson.Document;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.mongodb.client.model.Filters.eq;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * The trainer's workload as the trainer sees it (through the main app) and as the workload service stores it
 * (MongoDB). Notifications travel asynchronously, so results are awaited.
 */
public class WorkloadSteps {

    /** Covers a service that was just restarted and still has to be found through Eureka. */
    private static final Duration EVENTUALLY = Duration.ofSeconds(90);

    private final World world;

    public WorkloadSteps(World world) {
        this.world = world;
    }

    // ------------------------------------------------------------------ through the main app

    @When("{string} requests the own workload summary")
    public void requestsOwnSummary(String alias) {
        world.remember(summary(alias, alias, null));
    }

    @When("{string} requests the workload summary of {string}")
    public void requestsSummaryOf(String callerAlias, String trainerAlias) {
        world.remember(summary(callerAlias, trainerAlias, null));
    }

    @Then("the workload summary of {string} eventually is:")
    public void summaryEventuallyIs(String trainerAlias, DataTable expected) {
        awaitSummary(trainerAlias, null, expected(expected));
    }

    @Then("the {int} workload summary of {string} eventually is:")
    public void yearSummaryEventuallyIs(int year, String trainerAlias, DataTable expected) {
        awaitSummary(trainerAlias, year, expected(expected));
    }

    @Then("the workload summary of {string} eventually has no training minutes")
    public void summaryEventuallyEmpty(String trainerAlias) {
        awaitSummary(trainerAlias, null, List.of());
    }

    @Then("the workload summary of {string} has no training minutes")
    public void summaryEmpty(String trainerAlias) {
        ApiResponse response = summary(trainerAlias, trainerAlias, null);
        assertThat(response.status()).isEqualTo(200);
        assertThat(months(response.json())).isEmpty();
    }

    @Then("the workload summary belongs to {string} with status {status}")
    public void summaryBelongsTo(String trainerAlias, Boolean active) {
        World.User trainer = world.user(trainerAlias);
        JsonNode summary = world.lastResponse().json();
        assertThat(summary.path("trainerUsername").asText()).isEqualTo(trainer.username);
        assertThat(summary.path("trainerFirstName").asText()).isEqualTo(trainer.firstName);
        assertThat(summary.path("trainerLastName").asText()).isEqualTo(trainer.lastName);
        assertThat(summary.path("trainerStatus").asBoolean()).isEqualTo(active);
    }

    @When("{string} calls the workload service directly with the own access token")
    public void callsWorkloadServiceDirectly(String alias) {
        World.User user = world.user(alias);
        world.remember(ApiClient.get(world.environment.workloadService().baseUrl()
                + "/api/trainer-workload/summary/" + user.username, user.token));
    }

    // ------------------------------------------------------------------ in MongoDB

    @Then("the MongoDB document of {string} eventually has {int} minutes in {month}")
    public void mongoDocumentHasMinutes(String trainerAlias, int minutes, int[] yearMonth) {
        String username = world.user(trainerAlias).username;
        await("MongoDB document of " + username).atMost(EVENTUALLY).untilAsserted(() -> {
            Document document = mongoDocument(username);
            assertThat(document).as("trainer document").isNotNull();
            assertThat(minutesIn(document, yearMonth[0], yearMonth[1])).isEqualTo(minutes);
        });
    }

    @Then("the MongoDB document of {string} records {int} trainings as {string}")
    public void mongoDocumentRecordsTrainings(String trainerAlias, int count, String action) {
        Document document = mongoDocument(world.user(trainerAlias).username);
        Document trainings = document.get("trainings", Document.class);
        assertThat(trainings.values()).hasSize(count).allMatch(action::equals);
        assertThat(document.get("trainerStatus")).isEqualTo(Boolean.TRUE);
    }

    // ------------------------------------------------------------------ helpers

    private void awaitSummary(String trainerAlias, Integer year, List<String> expectedMonths) {
        await("workload summary of " + trainerAlias).atMost(EVENTUALLY).pollInterval(Duration.ofSeconds(1))
                .untilAsserted(() -> {
                    ApiResponse response = world.remember(summary(trainerAlias, trainerAlias, year));
                    assertThat(response.status()).as("summary response %s", response.body()).isEqualTo(200);
                    assertThat(months(response.json())).containsExactlyElementsOf(expectedMonths);
                });
    }

    private ApiResponse summary(String callerAlias, String trainerAlias, Integer year) {
        String url = world.mainApp() + "/api/trainers/" + world.user(trainerAlias).username + "/workload"
                + (year == null ? "" : "?year=" + year);
        return ApiClient.get(url, world.user(callerAlias).token);
    }

    private static List<String> expected(DataTable table) {
        return table.asMaps().stream()
                .map(row -> row.get("year") + "/" + row.get("month") + " = " + row.get("minutes"))
                .toList();
    }

    private static List<String> months(JsonNode summary) {
        List<String> months = new ArrayList<>();
        for (JsonNode year : summary.path("yearlySummaries")) {
            for (JsonNode month : year.path("monthlySummaries")) {
                months.add(year.path("year").asInt() + "/" + month.path("month").asInt() + " = "
                        + month.path("trainingSummaryDuration").asInt());
            }
        }
        return months;
    }

    private Document mongoDocument(String username) {
        try (MongoClient client = MongoClients.create(world.environment.mongoUri())) {
            return client.getDatabase(MicroservicesEnvironment.MONGO_DATABASE)
                    .getCollection("trainer_training_summaries")
                    .find(eq("trainerUsername", username))
                    .first();
        }
    }

    private static int minutesIn(Document document, int year, int month) {
        for (Document yearSummary : document.getList("years", Document.class)) {
            if (yearSummary.getInteger("year") == year) {
                for (Document monthSummary : yearSummary.getList("months", Document.class)) {
                    if (monthSummary.getInteger("month") == month) {
                        return ((Number) monthSummary.get("trainingsSummaryDuration")).intValue();
                    }
                }
            }
        }
        return 0;
    }
}
