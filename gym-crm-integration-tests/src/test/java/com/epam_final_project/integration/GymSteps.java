package com.epam_final_project.integration;

import com.epam_final_project.integration.support.ApiClient;
import com.epam_final_project.integration.support.ApiClient.ApiResponse;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Users and trainings, managed through the main app's public REST API. */
public class GymSteps {

    private final World world;

    public GymSteps(World world) {
        this.world = world;
    }

    // ------------------------------------------------------------------ users

    @Given("a trainer {string} specialised in {string} is registered and active")
    public void trainerIsRegisteredAndActive(String alias, String specialization) {
        World.User trainer = world.newUser(alias);
        register(trainer, "/api/trainers", Map.of("firstName", trainer.firstName, "lastName", trainer.lastName,
                "specialization", specialization));
        expect(ApiClient.patch(world.mainApp() + "/api/trainers/" + trainer.username + "/status",
                Map.of("isActive", true), trainer.token), 200);
    }

    @Given("a trainee {string} is registered")
    public void traineeIsRegistered(String alias) {
        World.User trainee = world.newUser(alias);
        register(trainee, "/api/trainees", Map.of("firstName", trainee.firstName, "lastName", trainee.lastName));
    }

    @Given("{string} has assigned the trainer {string}")
    public void traineeAssignsTrainer(String traineeAlias, String trainerAlias) {
        World.User trainee = world.user(traineeAlias);
        expect(ApiClient.put(world.mainApp() + "/api/trainees/" + trainee.username + "/trainers",
                List.of(world.user(trainerAlias).username), trainee.token), 200);
    }

    @When("{string} deletes the trainee profile")
    public void deletesTraineeProfile(String alias) {
        World.User trainee = world.user(alias);
        world.remember(ApiClient.delete(world.mainApp() + "/api/trainees/" + trainee.username, trainee.token));
    }

    // ------------------------------------------------------------------ trainings

    @When("{string} creates these trainings with {string}:")
    public void createsTrainings(String traineeAlias, String trainerAlias, DataTable trainings) {
        hasCreatedTrainings(traineeAlias, trainerAlias, trainings);
    }

    @Given("{string} has created these trainings with {string}:")
    public void hasCreatedTrainings(String traineeAlias, String trainerAlias, DataTable trainings) {
        for (Map<String, String> row : trainings.asMaps()) {
            expect(createTraining(traineeAlias, trainerAlias, LocalDate.parse(row.get("date")),
                    Integer.parseInt(row.get("minutes"))), 200);
        }
    }

    @When("{string} creates a training with {string} on {date} for {int} minutes")
    public void createsTraining(String traineeAlias, String trainerAlias, LocalDate date, int minutes) {
        createTraining(traineeAlias, trainerAlias, date, minutes);
    }

    /** Training IDs are not part of any API response: read it from the main app's database. */
    @When("{string} deletes the training of {date}")
    public void deletesTrainingOf(String trainerAlias, LocalDate date) throws SQLException {
        World.User trainer = world.user(trainerAlias);
        long trainingId = trainingId(trainer.username, date);
        world.remember(ApiClient.delete(world.mainApp() + "/api/trainings/" + trainingId, trainer.token));
    }

    @Then("the response status is {int}")
    public void responseStatusIs(int status) {
        assertThat(world.lastResponse().status()).as("response %s", world.lastResponse().body()).isEqualTo(status);
    }

    // ------------------------------------------------------------------ helpers

    private void register(World.User user, String path, Map<String, Object> request) {
        ApiResponse registered = expect(ApiClient.post(world.mainApp() + path, request, null), 201);
        user.username = registered.json().path("username").asText();
        user.password = registered.json().path("password").asText();
        ApiResponse login = expect(ApiClient.post(world.mainApp() + "/api/auth/login",
                Map.of("username", user.username, "password", user.password), null), 200);
        user.token = login.json().path("token").asText();
    }

    private ApiResponse createTraining(String traineeAlias, String trainerAlias, LocalDate date, int minutes) {
        World.User trainee = world.user(traineeAlias);
        Map<String, Object> training = new LinkedHashMap<>();
        training.put("traineeUsername", trainee.username);
        training.put("trainerUsername", world.user(trainerAlias).username);
        training.put("trainingName", "Session " + date);
        training.put("trainingDate", date.toString());
        training.put("trainingDuration", minutes);
        return world.remember(ApiClient.post(world.mainApp() + "/api/trainings", training, trainee.token));
    }

    private long trainingId(String trainerUsername, LocalDate date) throws SQLException {
        try (Connection connection = DriverManager.getConnection(world.environment.postgresJdbcUrl(),
                world.environment.postgresUsername(), world.environment.postgresPassword());
             PreparedStatement query = connection.prepareStatement("SELECT t.id FROM trainings t "
                     + "JOIN users u ON u.id = t.trainer_id WHERE u.username = ? AND t.training_date = ?")) {
            query.setString(1, trainerUsername);
            query.setObject(2, date);
            try (ResultSet result = query.executeQuery()) {
                assertThat(result.next()).as("a training of %s on %s", trainerUsername, date).isTrue();
                return result.getLong(1);
            }
        }
    }

    private ApiResponse expect(ApiResponse response, int status) {
        world.remember(response);
        assertThat(response.status()).as("response %s", response.body()).isEqualTo(status);
        return response;
    }
}
