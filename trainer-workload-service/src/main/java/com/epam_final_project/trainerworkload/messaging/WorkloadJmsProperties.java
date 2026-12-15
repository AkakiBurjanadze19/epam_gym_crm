package com.epam_final_project.trainerworkload.messaging;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * {@code app.jms.*}: queue names, how often a message may be delivered before it is dead-lettered, and the
 * redelivery backoff of the ActiveMQ client. Validated at startup, so a bad value fails fast.
 *
 * @param queues               the workload queue and its dead letter queue
 * @param maxDeliveryAttempts  deliveries (first one included) before a message that keeps failing is moved to
 *                             the DLQ with reason {@code RETRIES_EXHAUSTED}
 * @param redelivery           backoff between deliveries of a message whose processing failed
 * @param queuePrefetch        messages the broker pushes to one consumer ahead of time. Kept small so that
 *                             competing consumers (threads and instances) share the load: with ActiveMQ's default
 *                             of 1000, the first consumer would take a whole backlog while the others idle
 */
@Validated
@ConfigurationProperties(prefix = "app.jms")
public record WorkloadJmsProperties(
        @Valid @NotNull Queues queues,
        @Min(1) int maxDeliveryAttempts,
        @Valid @NotNull Redelivery redelivery,
        @Min(1) int queuePrefetch) {

    public record Queues(@NotBlank String workload, @NotBlank String dlq) {
    }

    /**
     * Exponential backoff: {@code initialDelay}, then x{@code multiplier} per delivery, at most {@code maxDelay}.
     */
    public record Redelivery(@NotNull Duration initialDelay,
                             @DecimalMin("1.0") double multiplier,
                             @NotNull Duration maxDelay) {
    }
}
