package com.epam_final_project.integration;

import com.epam_final_project.integration.support.MicroservicesEnvironment;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import jakarta.jms.Connection;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import org.apache.activemq.ActiveMQConnectionFactory;

import java.util.UUID;

import static com.epam_final_project.integration.support.MicroservicesEnvironment.BROKER_PASSWORD;
import static com.epam_final_project.integration.support.MicroservicesEnvironment.BROKER_USERNAME;
import static org.assertj.core.api.Assertions.assertThat;

/** Stopping and restarting the workload service, and messages put on the broker by hand. */
public class ResilienceSteps {

    private static final long DEAD_LETTER_WAIT_MS = 30_000;

    private final World world;
    private String malformedBody;
    private String malformedTransactionId;

    public ResilienceSteps(World world) {
        this.world = world;
    }

    @Given("the workload service is stopped")
    public void workloadServiceStopped() {
        world.environment.workloadService().stop();
    }

    @When("the workload service is started again")
    public void workloadServiceStartedAgain() {
        world.environment.workloadService().start();
        world.environment.workloadService().awaitHealthy();
    }

    @When("a malformed workload message is published straight to the broker")
    public void malformedMessagePublished() throws JMSException {
        malformedTransactionId = "it-malformed-" + UUID.randomUUID();
        malformedBody = "{\"trainingId\": 1, \"trainerUsername\": \"" + malformedTransactionId + "\",";
        try (Connection connection = connectionFactory().createConnection();
             Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE)) {
            TextMessage message = session.createTextMessage(malformedBody);
            message.setStringProperty("_type", "trainerWorkload");
            message.setStringProperty("transactionId", malformedTransactionId);
            session.createProducer(session.createQueue(MicroservicesEnvironment.WORKLOAD_QUEUE)).send(message);
        }
    }

    @Then("the malformed message is eventually in the dead letter queue with reason {string}")
    public void malformedMessageDeadLettered(String reason) throws JMSException {
        try (Connection connection = connectionFactory().createConnection();
             Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE)) {
            connection.start();
            MessageConsumer consumer = session.createConsumer(
                    session.createQueue(MicroservicesEnvironment.DEAD_LETTER_QUEUE),
                    "transactionId = '" + malformedTransactionId + "'");
            Message deadLetter = consumer.receive(DEAD_LETTER_WAIT_MS);
            assertThat(deadLetter).as("the malformed message on the dead letter queue").isInstanceOf(TextMessage.class);
            assertThat(((TextMessage) deadLetter).getText()).isEqualTo(malformedBody);
            assertThat(deadLetter.getStringProperty("dlqReason")).isEqualTo(reason);
        }
    }

    private ActiveMQConnectionFactory connectionFactory() {
        return new ActiveMQConnectionFactory(BROKER_USERNAME, BROKER_PASSWORD, world.environment.brokerUrl());
    }
}
