package com.epam_final_project.component;

import com.epam_final_project.common.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.ArrayList;
import java.util.List;

import static com.epam_final_project.component.CucumberSpringConfiguration.WORKLOAD_SERVICE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** A trainer's workload summary, read through the main app from the (stubbed) workload service. */
public class WorkloadSummarySteps {

    private final MainComponentContext context;
    private final JwtService jwtService;

    public WorkloadSummarySteps(MainComponentContext context, JwtService jwtService) {
        this.context = context;
        this.jwtService = jwtService;
    }

    // ------------------------------------------------------------------ Given: the workload service

    @Given("the workload service has this summary for trainer {string}:")
    public void workloadServiceHasSummary(String trainerAlias, DataTable months) {
        MainComponentContext.User trainer = context.user(trainerAlias);
        months.asMaps().forEach(row -> WORKLOAD_SERVICE.addMinutes(trainer.username, trainer.firstName,
                trainer.lastName, Integer.parseInt(row.get("year")), Integer.parseInt(row.get("month")),
                Integer.parseInt(row.get("minutes"))));
    }

    @Given("the workload service answers with status {int}")
    public void workloadServiceFails(int status) {
        WORKLOAD_SERVICE.failWithStatus(status);
    }

    @Given("the workload service drops the connection")
    public void workloadServiceDropsConnection() {
        WORKLOAD_SERVICE.dropConnections();
    }

    // ------------------------------------------------------------------ When

    @When("{string} requests the own workload summary")
    public void requestsOwnSummary(String alias) throws Exception {
        requestSummary(alias, alias, null);
    }

    @When("{string} requests the own workload summary for {int}")
    public void requestsOwnSummaryForYear(String alias, int year) throws Exception {
        requestSummary(alias, alias, String.valueOf(year));
    }

    @When("{string} requests the own workload summary for {string}")
    public void requestsOwnSummaryForInvalidYear(String alias, String year) throws Exception {
        requestSummary(alias, alias, year);
    }

    @When("{string} requests the workload summary of {string}")
    public void requestsSummaryOf(String callerAlias, String trainerAlias) throws Exception {
        requestSummary(callerAlias, trainerAlias, null);
    }

    // ------------------------------------------------------------------ Then

    @Then("the workload summary contains:")
    public void summaryContains(DataTable expected) throws Exception {
        JsonNode summary = context.lastBody();
        List<String> months = new ArrayList<>();
        for (JsonNode year : summary.path("yearlySummaries")) {
            for (JsonNode month : year.path("monthlySummaries")) {
                months.add(year.path("year").asInt() + "/" + month.path("month").asInt() + " = "
                        + month.path("trainingSummaryDuration").asInt());
            }
        }
        assertThat(months).containsExactlyElementsOf(expected.asMaps().stream()
                .map(row -> row.get("year") + "/" + row.get("month") + " = " + row.get("minutes")).toList());
    }

    @Then("the workload service was asked for the summary of {string}")
    public void askedForSummary(String trainerAlias) {
        assertThat(lastWorkloadRequest().path())
                .isEqualTo("/api/trainer-workload/summary/" + context.user(trainerAlias).username);
    }

    @Then("the workload service was asked for the {int} summary of {string}")
    public void askedForYearSummary(int year, String trainerAlias) {
        assertThat(lastWorkloadRequest().path())
                .isEqualTo("/api/trainer-workload/summary/" + context.user(trainerAlias).username + "/" + year);
    }

    @Then("the workload service request carried a service token for {string}")
    public void requestCarriedServiceToken(String audience) {
        String authorization = lastWorkloadRequest().authorization();
        assertThat(authorization).startsWith("Bearer ");
        assertThat(jwtService.isServiceTokenFor(authorization.substring("Bearer ".length()), audience)).isTrue();
    }

    @Then("the workload service request carried the transaction ID of the response")
    public void requestCarriedTransactionId() {
        String transactionId = context.lastResponse().getResponse().getHeader("X-Transaction-ID");
        assertThat(transactionId).isNotBlank();
        assertThat(lastWorkloadRequest().transactionId()).isEqualTo(transactionId);
    }

    @Then("the workload service was not called")
    public void workloadServiceNotCalled() {
        assertThat(WORKLOAD_SERVICE.requests()).isEmpty();
    }

    // ------------------------------------------------------------------ helpers

    private void requestSummary(String callerAlias, String trainerAlias, String year) throws Exception {
        String path = "/api/trainers/" + context.user(trainerAlias).username + "/workload";
        context.perform(year == null ? get(path) : get(path).param("year", year), context.user(callerAlias).token);
    }

    private WorkloadServiceStub.RecordedRequest lastWorkloadRequest() {
        List<WorkloadServiceStub.RecordedRequest> requests = WORKLOAD_SERVICE.requests();
        assertThat(requests).as("requests received by the workload service").isNotEmpty();
        return requests.get(requests.size() - 1);
    }
}
