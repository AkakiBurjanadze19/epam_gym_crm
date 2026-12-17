package com.epam_final_project.trainerworkload.component;

import com.epam_final_project.trainerworkload.messaging.DeadLetterPublisher;
import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import com.epam_final_project.trainerworkload.model.TrainingAction;
import com.epam_final_project.trainerworkload.repository.TrainerTrainingSummaryRepository;
import io.cucumber.datatable.DataTable;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.TextMessage;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.epam_final_project.trainerworkload.component.WorkloadComponentContext.TYPE;
import static com.epam_final_project.trainerworkload.component.WorkloadComponentContext.notification;
import static org.assertj.core.api.Assertions.assertThat;

/** Steps that feed notifications to the workload queue and check the trainer documents in MongoDB. */
public class WorkloadNotificationSteps {

    private final WorkloadComponentContext context;
    private final TrainerTrainingSummaryRepository repository;

    public WorkloadNotificationSteps(WorkloadComponentContext context, TrainerTrainingSummaryRepository repository) {
        this.context = context;
        this.repository = repository;
    }

    @Before
    public void startClean() {
        context.reset();
    }

    @After
    public void letTheListenerFinish() {
        // nothing of this scenario may still be in flight when the next one clears the collection
        context.awaitProcessed();
    }

    // ------------------------------------------------------------------ Given / When: notifications

    @Given("the main app reports/reported that training {long} of trainer {string} was {action} on {date} for {int} minutes")
    public void notificationArrives(long trainingId, String username, String action, LocalDate date, int minutes) {
        String[] names = namesOf(username);
        sendNotification(trainingId, username, names[0], names[1], true, date, minutes, action);
    }

    @When("the main app reports/reported that training {long} of trainer {string} was {action} on {date} for {int} minutes, "
            + "with the trainer named {string} {string} and {status}")
    public void notificationWithTrainerDetailsArrives(long trainingId, String username, String action, LocalDate date,
                                                      int minutes, String firstName, String lastName, Boolean active) {
        sendNotification(trainingId, username, firstName, lastName, active, date, minutes, action);
    }

    @Given("the main app reports/reported these trainings of trainer {string}:")
    public void notificationsArrive(String username, DataTable trainings) {
        String[] names = namesOf(username);
        for (Map<String, String> row : trainings.asMaps()) {
            sendNotification(Long.parseLong(row.get("training")), username, names[0], names[1], true,
                    LocalDate.parse(row.get("date")), Integer.parseInt(row.get("minutes")), row.get("action"));
        }
    }

    @When("the same notification is delivered again")
    public void sameNotificationAgain() {
        context.resendLast();
    }

    @When("a notification with {string} arrives on the workload queue")
    public void invalidNotificationArrives(String problem) {
        Map<String, Object> valid = notification(901, "Bad.Message", "Bad", "Message", true,
                LocalDate.of(2024, 1, 15), 60, "ADD");
        switch (problem) {
            case "malformed JSON" -> context.sendInvalid("{\"trainingId\": 901, \"trainerUsername\": \"Bad.Message\",", TYPE);
            case "an unknown action" -> sendModified(valid, "actionType", "UPSERT");
            case "a blank trainer username" -> sendModified(valid, "trainerUsername", " ");
            case "a negative duration" -> sendModified(valid, "trainingDuration", -5);
            case "a missing training date" -> sendModified(valid, "trainingDate", null);
            case "the message type of another producer" -> context.sendInvalid(context.toJson(valid), "invoiceCreated");
            default -> throw new IllegalArgumentException("Unknown problem: " + problem);
        }
    }

    // ------------------------------------------------------------------ Then: the trainer document

    @Then("trainer {string} has a summary document for {string} {string} with status {status}")
    public void documentHasTrainerDetails(String username, String firstName, String lastName, Boolean active) {
        TrainerTrainingSummary document = document(username);
        assertThat(document.getTrainerFirstName()).isEqualTo(firstName);
        assertThat(document.getTrainerLastName()).isEqualTo(lastName);
        assertThat(document.getTrainerStatus()).isEqualTo(active);
    }

    @Then("the workload of trainer {string} is:")
    public void workloadIs(String username, DataTable expected) {
        List<String> actual = document(username).getYears().stream()
                .flatMap(year -> year.getMonths().stream()
                        .map(month -> year.getYear() + "/" + month.getMonth() + " = " + month.getTrainingsSummaryDuration()))
                .toList();
        assertThat(actual).as("minutes per year/month, in order").containsExactlyElementsOf(expected.asMaps().stream()
                .map(row -> row.get("year") + "/" + row.get("month") + " = " + row.get("minutes"))
                .toList());
    }

    @Then("trainer {string} has no training minutes")
    public void noTrainingMinutes(String username) {
        assertThat(document(username).getYears()).isEmpty();
    }

    @Then("training {long} is recorded as {string} for trainer {string}")
    public void trainingRecordedAs(long trainingId, String action, String username) {
        assertThat(document(username).getTrainings())
                .containsEntry(String.valueOf(trainingId), TrainingAction.valueOf(action));
    }

    @Then("there is no summary document for trainer {string}")
    public void noDocument(String username) {
        context.awaitProcessed();
        assertThat(repository.existsByTrainerUsername(username)).isFalse();
    }

    // ------------------------------------------------------------------ Then: the dead letter queue

    @Then("the notification is moved to the dead letter queue with reason {string} and its original body")
    public void movedToDeadLetterQueue(String reason) throws JMSException {
        Message deadLetter = context.receiveDeadLetter();
        assertThat(deadLetter).as("a message on the dead letter queue").isInstanceOf(TextMessage.class);
        assertThat(deadLetter.getStringProperty(DeadLetterPublisher.DLQ_REASON)).isEqualTo(reason);
        assertThat(deadLetter.getStringProperty(DeadLetterPublisher.DLQ_ORIGINAL_DESTINATION))
                .contains(WorkloadComponentContext.QUEUE);
        assertThat(((TextMessage) deadLetter).getText()).isEqualTo(context.invalidBody());
    }

    // ------------------------------------------------------------------ helpers

    private void sendNotification(long trainingId, String username, String firstName, String lastName,
                                  boolean active, LocalDate date, int minutes, String action) {
        context.send(context.toJson(notification(trainingId, username, firstName, lastName, active, date, minutes,
                action)), TYPE);
    }

    private void sendModified(Map<String, Object> body, String field, Object value) {
        body.put(field, value);
        context.sendInvalid(context.toJson(body), TYPE);
    }

    private TrainerTrainingSummary document(String username) {
        context.awaitProcessed();
        return repository.findByTrainerUsername(username)
                .orElseThrow(() -> new AssertionError("No summary document for trainer " + username));
    }

    /** "Jane.Smith" → first name "Jane", last name "Smith", as the main app derives usernames. */
    private static String[] namesOf(String username) {
        String[] parts = username.split("\\.", 2);
        return parts.length == 2 ? parts : new String[]{username, username};
    }
}
