package com.epam_final_project.component;

import com.fasterxml.jackson.databind.JsonNode;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** Registration, login, trainer status and trainer assignment. */
public class AccountSteps {

    private final MainComponentContext context;

    public AccountSteps(MainComponentContext context) {
        this.context = context;
    }

    // ------------------------------------------------------------------ registration

    @When("a trainee registers as {string}")
    public void traineeRegisters(String alias) throws Exception {
        registerTrainee(context.newUser(alias));
    }

    @When("a trainer registers as {string} specialised in {string}")
    public void trainerRegisters(String alias, String specialization) throws Exception {
        registerTrainer(context.newUser(alias), specialization);
    }

    @When("a trainer registers with first name {string}, last name {string} and specialization {string}")
    public void trainerRegistersWith(String firstName, String lastName, String specialization) throws Exception {
        String uniqueLastName = lastName.isBlank() ? lastName : lastName + context.nameSuffix();
        context.perform(post("/api/trainers").contentType(MediaType.APPLICATION_JSON).content(context.json(
                Map.of("firstName", firstName, "lastName", uniqueLastName, "specialization", specialization))), null);
    }

    @When("a trainer registers with the same name as trainee {string}, specialised in {string}")
    public void trainerRegistersWithTraineeName(String traineeAlias, String specialization) throws Exception {
        MainComponentContext.User trainee = context.user(traineeAlias);
        context.perform(post("/api/trainers").contentType(MediaType.APPLICATION_JSON).content(context.json(
                Map.of("firstName", trainee.firstName, "lastName", trainee.lastName,
                        "specialization", specialization))), null);
    }

    @When("{string} registers as a trainee again")
    public void traineeRegistersAgain(String alias) throws Exception {
        MainComponentContext.User trainee = context.user(alias);
        context.perform(post("/api/trainees").contentType(MediaType.APPLICATION_JSON).content(
                context.json(Map.of("firstName", trainee.firstName, "lastName", trainee.lastName))), null);
    }

    @Then("the generated username differs from the username of {string}")
    public void usernameDiffers(String alias) throws Exception {
        String generated = context.lastBody().path("username").asText();
        assertThat(generated).isNotBlank().isNotEqualTo(context.user(alias).username);
    }

    @Given("a trainee {string} is registered")
    public void traineeIsRegistered(String alias) throws Exception {
        MainComponentContext.User trainee = context.newUser(alias);
        expectStatus(registerTrainee(trainee), 201);
        expectStatus(login(trainee, trainee.password), 200);
    }

    @Given("a trainer {string} specialised in {string} is registered and active")
    public void trainerIsRegisteredAndActive(String alias, String specialization) throws Exception {
        MainComponentContext.User trainer = context.newUser(alias);
        expectStatus(registerTrainer(trainer, specialization), 201);
        expectStatus(login(trainer, trainer.password), 200);
        expectStatus(context.perform(patch("/api/trainers/" + trainer.username + "/status")
                .contentType(MediaType.APPLICATION_JSON).content("{\"isActive\":true}"), trainer.token), 200);
    }

    @Given("{string} has assigned the trainer {string}")
    public void traineeAssignsTrainer(String traineeAlias, String trainerAlias) throws Exception {
        MainComponentContext.User trainee = context.user(traineeAlias);
        expectStatus(context.perform(put("/api/trainees/" + trainee.username + "/trainers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(context.json(List.of(context.user(trainerAlias).username))), trainee.token), 200);
    }

    @Then("the response contains the generated username of {string} and a {int} character password")
    public void responseContainsCredentials(String alias, int passwordLength) throws Exception {
        MainComponentContext.User user = context.user(alias);
        JsonNode body = context.lastBody();
        assertThat(body.path("username").asText()).isEqualTo(user.firstName + "." + user.lastName);
        assertThat(body.path("password").asText()).hasSize(passwordLength);
    }

    // ------------------------------------------------------------------ login

    @When("{string} logs in with the generated password")
    public void logsInWithGeneratedPassword(String alias) throws Exception {
        MainComponentContext.User user = context.user(alias);
        login(user, user.password);
    }

    @When("{string} logs in with the password {string}")
    public void logsInWithPassword(String alias, String password) throws Exception {
        login(context.user(alias), password);
    }

    @When("{string} logs in with the password {string} {int} times")
    public void logsInRepeatedly(String alias, String password, int times) throws Exception {
        for (int i = 0; i < times; i++) {
            login(context.user(alias), password);
        }
    }

    @Then("the response contains a bearer access token for a {string}")
    public void responseContainsToken(String userType) throws Exception {
        JsonNode body = context.lastBody();
        assertThat(body.path("tokenType").asText()).isEqualTo("Bearer");
        assertThat(body.path("userType").asText()).isEqualTo(userType);
        assertThat(body.path("token").asText()).isNotBlank();
        assertThat(body.path("refreshToken").asText()).isNotBlank();
    }

    @When("a profile is requested without an access token")
    public void profileWithoutToken() throws Exception {
        context.perform(get("/api/trainees/John.Doe"), null);
    }

    // ------------------------------------------------------------------ helpers

    private MvcResult registerTrainee(MainComponentContext.User trainee) throws Exception {
        MvcResult result = context.perform(post("/api/trainees").contentType(MediaType.APPLICATION_JSON).content(
                context.json(Map.of("firstName", trainee.firstName, "lastName", trainee.lastName))), null);
        rememberCredentials(trainee, result);
        return result;
    }

    private MvcResult registerTrainer(MainComponentContext.User trainer, String specialization) throws Exception {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("firstName", trainer.firstName);
        request.put("lastName", trainer.lastName);
        request.put("specialization", specialization);
        MvcResult result = context.perform(post("/api/trainers").contentType(MediaType.APPLICATION_JSON)
                .content(context.json(request)), null);
        rememberCredentials(trainer, result);
        return result;
    }

    private void rememberCredentials(MainComponentContext.User user, MvcResult result) throws Exception {
        if (result.getResponse().getStatus() == 201) {
            JsonNode body = context.lastBody();
            user.username = body.path("username").asText();
            user.password = body.path("password").asText();
        }
    }

    private MvcResult login(MainComponentContext.User user, String password) throws Exception {
        MvcResult result = context.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(context.json(Map.of("username", user.username, "password", password))), null);
        if (result.getResponse().getStatus() == 200) {
            user.token = context.lastBody().path("token").asText();
        }
        return result;
    }

    private static void expectStatus(MvcResult result, int status) throws Exception {
        assertThat(result.getResponse().getStatus())
                .as("%s %s: %s", result.getRequest().getMethod(), result.getRequest().getRequestURI(),
                        result.getResponse().getContentAsString())
                .isEqualTo(status);
    }
}
