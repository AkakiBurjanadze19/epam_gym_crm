package com.epam_final_project.component;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Creating and deleting trainings, and the workload notifications that follow. */
public class TrainingSteps {

    private static final long WAIT_FOR_NOTIFICATION_MS = 5_000;
    private static final long NO_NOTIFICATION_MS = 500;

    private final MainComponentContext context;

    public TrainingSteps(MainComponentContext context) {
        this.context = context;
    }

    // ------------------------------------------------------------------ When

    @When("{string} creates a training {string} with {string} on {date} for {int} minutes")
    public void traineeCreatesTraining(String traineeAlias, String name, String trainerAlias, LocalDate date,
                                       int minutes) throws Exception {
        createTraining(traineeAlias, name, trainerAlias, traineeAlias, date, minutes);
    }

    @When("{string} creates a training {string} with {string} for {string} on {date} for {int} minutes")
    public void userCreatesTraining(String callerAlias, String name, String trainerAlias, String traineeAlias,
                                    LocalDate date, int minutes) throws Exception {
        createTraining(callerAlias, name, trainerAlias, traineeAlias, date, minutes);
    }

    @Given("{string} has created a training with {string} on {date} for {int} minutes")
    public void traineeHasCreatedTraining(String traineeAlias, String trainerAlias, LocalDate date, int minutes)
            throws Exception {
        createTraining(traineeAlias, "Session", trainerAlias, traineeAlias, date, minutes);
        assertThat(context.lastResponse().getResponse().getStatus()).isEqualTo(200);
        MainComponentContext.Notification added = context.nextNotification(WAIT_FOR_NOTIFICATION_MS);
        assertThat(added).as("ADD notification of the new training").isNotNull();
        context.setLastTrainingId(added.body().path("trainingId").asLong());
    }

    @When("{string} deletes that training")
    public void deletesThatTraining(String alias) throws Exception {
        context.perform(delete("/api/trainings/" + context.lastTrainingId()), context.user(alias).token);
    }

    @When("{string} deletes the trainee profile")
    public void deletesTraineeProfile(String alias) throws Exception {
        MainComponentContext.User trainee = context.user(alias);
        context.perform(delete("/api/trainees/" + trainee.username), trainee.token);
    }

    @When("a training is created without an access token")
    public void trainingWithoutToken() throws Exception {
        context.perform(post("/api/trainings").contentType(MediaType.APPLICATION_JSON).content(context.json(
                training("Anonymous", context.user("Jane Smith").username, context.user("John Doe").username,
                        LocalDate.of(2024, 1, 15), 60))), null);
    }

    // ------------------------------------------------------------------ Then

    @Then("an/a {string} notification for trainer {string} is published with date {date} and {int} minutes")
    public void notificationPublished(String action, String trainerAlias, LocalDate date, int minutes)
            throws Exception {
        MainComponentContext.Notification notification = context.nextNotification(WAIT_FOR_NOTIFICATION_MS);
        assertThat(notification).as("a workload notification").isNotNull();
        assertThat(notification.action()).isEqualTo(action);
        assertThat(notification.trainer()).isEqualTo(context.user(trainerAlias).username);
        assertThat(notification.body().path("trainingDate").asText()).isEqualTo(date.toString());
        assertThat(notification.body().path("trainingDuration").asInt()).isEqualTo(minutes);
        assertThat(notification.body().path("trainingId").asLong()).isPositive();
    }

    @Then("the notification names the trainer {string} with status {status}")
    public void notificationNamesTrainer(String trainerAlias, Boolean active) {
        MainComponentContext.User trainer = context.user(trainerAlias);
        MainComponentContext.Notification notification = lastNotification();
        assertThat(notification.body().path("trainerFirstName").asText()).isEqualTo(trainer.firstName);
        assertThat(notification.body().path("trainerLastName").asText()).isEqualTo(trainer.lastName);
        assertThat(notification.body().path("isActive").asBoolean()).isEqualTo(active);
    }

    @Then("the notification carries the transaction ID of the response")
    public void notificationCarriesTransactionId() {
        String transactionId = context.lastResponse().getResponse().getHeader("X-Transaction-ID");
        assertThat(transactionId).isNotBlank();
        assertThat(lastNotification().transactionId()).isEqualTo(transactionId);
    }

    @Then("the DELETE notification refers to the same training as the ADD notification")
    public void deleteRefersToSameTraining() {
        List<MainComponentContext.Notification> notifications = context.notifications();
        assertThat(notifications).extracting(MainComponentContext.Notification::action).containsExactly("ADD", "DELETE");
        assertThat(notifications.get(1).body().path("trainingId").asLong())
                .isEqualTo(notifications.get(0).body().path("trainingId").asLong())
                .isEqualTo(context.lastTrainingId());
    }

    @Then("{int} {string} notifications for trainer {string} are published")
    public void notificationsPublished(int count, String action, String trainerAlias) throws Exception {
        List<MainComponentContext.Notification> published = new ArrayList<>();
        MainComponentContext.Notification next;
        while ((next = context.nextNotification(published.size() < count ? WAIT_FOR_NOTIFICATION_MS
                : NO_NOTIFICATION_MS)) != null) {
            published.add(next);
        }
        assertThat(published).hasSize(count)
                .allSatisfy(n -> {
                    assertThat(n.action()).isEqualTo(action);
                    assertThat(n.trainer()).isEqualTo(context.user(trainerAlias).username);
                });
        assertThat(published).extracting(n -> n.body().path("trainingId").asLong()).doesNotHaveDuplicates();
    }

    @Then("no workload notification is published")
    public void noNotification() throws Exception {
        assertThat(context.nextNotification(NO_NOTIFICATION_MS)).as("workload notification").isNull();
    }

    @Then("the error message says that {string} is not assigned to {string}")
    public void notAssignedMessage(String trainerAlias, String traineeAlias) throws Exception {
        assertThat(context.lastBody().path("message").asText()).isEqualTo("Trainer "
                + context.user(trainerAlias).username + " is not assigned to trainee "
                + context.user(traineeAlias).username);
    }

    // ------------------------------------------------------------------ helpers

    private void createTraining(String callerAlias, String name, String trainerAlias, String traineeAlias,
                                LocalDate date, int minutes) throws Exception {
        context.perform(post("/api/trainings").contentType(MediaType.APPLICATION_JSON).content(context.json(
                        training(name, context.user(trainerAlias).username, context.user(traineeAlias).username, date,
                                minutes))),
                context.user(callerAlias).token);
    }

    private static Map<String, Object> training(String name, String trainer, String trainee, LocalDate date,
                                                int minutes) {
        Map<String, Object> training = new LinkedHashMap<>();
        training.put("traineeUsername", trainee);
        training.put("trainerUsername", trainer);
        training.put("trainingName", name);
        training.put("trainingDate", date.toString());
        training.put("trainingDuration", minutes);
        return training;
    }

    private MainComponentContext.Notification lastNotification() {
        List<MainComponentContext.Notification> notifications = context.notifications();
        assertThat(notifications).as("notifications read so far").isNotEmpty();
        return notifications.get(notifications.size() - 1);
    }
}
