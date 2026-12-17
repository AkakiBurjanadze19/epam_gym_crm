package com.epam_final_project.component;

import io.cucumber.java.Before;
import io.cucumber.java.en.Then;

import static org.assertj.core.api.Assertions.assertThat;

/** Clean start of every scenario, and checks of the last HTTP response. */
public class CommonSteps {

    private final MainComponentContext context;

    public CommonSteps(MainComponentContext context) {
        this.context = context;
    }

    @Before
    public void startClean() {
        context.drainWorkloadQueue();
        CucumberSpringConfiguration.WORKLOAD_SERVICE.reset();
    }

    @Then("the response status is {int}")
    public void responseStatusIs(int status) throws Exception {
        assertThat(context.lastResponse().getResponse().getStatus())
                .as("status of %s, body %s", context.lastResponse().getRequest().getRequestURI(),
                        context.lastResponse().getResponse().getContentAsString())
                .isEqualTo(status);
    }

    @Then("the error message is {string}")
    public void errorMessageIs(String message) throws Exception {
        assertThat(context.lastBody().path("message").asText()).isEqualTo(message);
    }

    @Then("the error details mention the field {string}")
    public void errorDetailsMention(String field) throws Exception {
        assertThat(context.lastBody().path("details").has(field))
                .as("details %s", context.lastBody().path("details")).isTrue();
    }

    @Then("the response has a {string} header")
    public void responseHasHeader(String name) {
        assertThat(context.lastResponse().getResponse().getHeader(name)).isNotBlank();
    }
}
