package com.epam_final_project.trainerworkload.component;

import com.epam_final_project.common.security.GymUserDetails;
import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.common.security.UserType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Steps that call the workload summary API through the full security chain and check its answers. */
public class WorkloadSummaryApiSteps {

    private static final String SUMMARY = "/api/trainer-workload/summary/";
    private static final String SERVICE_NAME = "trainer-workload-service";
    private static final long HOUR = 3_600_000L;

    private final WorkloadComponentContext context;
    private final MockMvc mockMvc;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public WorkloadSummaryApiSteps(WorkloadComponentContext context, MockMvc mockMvc, JwtService jwtService,
                                   ObjectMapper objectMapper) {
        this.context = context;
        this.mockMvc = mockMvc;
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    // ------------------------------------------------------------------ When

    @When("a service requests the workload summary of {string}")
    public void serviceRequestsSummary(String username) throws Exception {
        perform(get(SUMMARY + username), serviceToken());
    }

    @When("a service requests the yearly workload summary of {string}")
    public void serviceRequestsYearlySummary(String username) throws Exception {
        perform(get(SUMMARY + username + "/yearly"), serviceToken());
    }

    @When("a service requests the workload summary of {string} for the year {string}")
    public void serviceRequestsSummaryForYear(String username, String year) throws Exception {
        perform(get(SUMMARY + username + "/" + year), serviceToken());
    }

    @When("the workload summary of {string} is requested with {string}")
    public void summaryRequestedWith(String username, String credentials) throws Exception {
        String token = switch (credentials) {
            case "no token" -> null;
            case "a trainer's access token" ->
                    jwtService.generateToken(new GymUserDetails(username, "x", UserType.TRAINER, true));
            case "an expired service token" -> new JwtService(CucumberSpringConfiguration.JWT_SECRET, HOUR, HOUR, -1_000L)
                    .generateServiceToken(SERVICE_NAME);
            case "a service token for another service" -> jwtService.generateServiceToken("gym-crm-main");
            case "a token signed with another secret" ->
                    new JwtService("another-secret-key-that-is-also-32-characters-long", HOUR, HOUR)
                            .generateServiceToken(SERVICE_NAME);
            default -> throw new IllegalArgumentException("Unknown credentials: " + credentials);
        };
        perform(get(SUMMARY + username), token);
    }

    @When("a service posts a workload update for {string} over HTTP")
    public void servicePostsUpdate(String username) throws Exception {
        String body = context.toJson(WorkloadComponentContext.notification(999, username, "Jane", "Smith", true,
                java.time.LocalDate.of(2024, 1, 1), 500, "ADD"));
        perform(post("/api/trainer-workload").contentType(MediaType.APPLICATION_JSON).content(body), serviceToken());
    }

    // ------------------------------------------------------------------ Then

    @Then("the response status is {int}")
    public void responseStatusIs(int status) {
        assertThat(context.lastResponse().getResponse().getStatus()).isEqualTo(status);
    }

    @Then("the response header {string} is {string}")
    public void responseHeaderIs(String name, String value) {
        assertThat(context.lastResponse().getResponse().getHeader(name)).isEqualTo(value);
    }

    @Then("the error message is {string}")
    public void errorMessageIs(String message) throws Exception {
        assertThat(body().path("message").asText()).isEqualTo(message);
    }

    @Then("the summary belongs to {string} {string} with status {status}")
    public void summaryBelongsTo(String firstName, String lastName, Boolean active) throws Exception {
        JsonNode summary = body();
        assertThat(summary.path("trainerFirstName").asText()).isEqualTo(firstName);
        assertThat(summary.path("trainerLastName").asText()).isEqualTo(lastName);
        assertThat(summary.path("trainerStatus").asBoolean()).isEqualTo(active);
    }

    @Then("the summary contains:")
    public void summaryContains(DataTable expected) throws Exception {
        assertThat(monthsOf(body())).containsExactlyElementsOf(expected.asMaps().stream()
                .map(row -> row.get("year") + "/" + row.get("month") + " = " + row.get("minutes"))
                .toList());
    }

    @Then("the summary has the year {int} without months")
    public void summaryHasEmptyYear(int year) throws Exception {
        JsonNode years = body().path("yearlySummaries");
        assertThat(years).hasSize(1);
        assertThat(years.get(0).path("year").asInt()).isEqualTo(year);
        assertThat(years.get(0).path("monthlySummaries")).isEmpty();
    }

    @Then("the summary has no trainer details and no training minutes")
    public void summaryIsEmpty() throws Exception {
        JsonNode summary = body();
        assertThat(summary.path("trainerFirstName").asText()).isEmpty();
        assertThat(summary.path("trainerLastName").asText()).isEmpty();
        assertThat(summary.path("trainerStatus").asBoolean()).isFalse();
        assertThat(summary.path("yearlySummaries")).isEmpty();
    }

    // ------------------------------------------------------------------ helpers

    private String serviceToken() {
        return jwtService.generateServiceToken(SERVICE_NAME);
    }

    private void perform(MockHttpServletRequestBuilder request, String token) throws Exception {
        context.awaitProcessed();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        context.setLastResponse(mockMvc.perform(request).andReturn());
    }

    private JsonNode body() throws Exception {
        return objectMapper.readTree(context.lastResponse().getResponse().getContentAsString());
    }

    private static List<String> monthsOf(JsonNode summary) {
        List<String> months = new ArrayList<>();
        for (JsonNode year : summary.path("yearlySummaries")) {
            for (JsonNode month : year.path("monthlySummaries")) {
                months.add(year.path("year").asInt() + "/" + month.path("month").asInt() + " = "
                        + month.path("trainingSummaryDuration").asInt());
            }
        }
        return months;
    }
}
