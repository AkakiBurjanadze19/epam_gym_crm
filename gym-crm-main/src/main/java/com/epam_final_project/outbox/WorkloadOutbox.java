package com.epam_final_project.outbox;

import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Training;
import com.epam_final_project.domain.WorkloadOutboxEvent;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.repository.WorkloadOutboxRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Write side of the transactional outbox. Every workload notification is stored as a PENDING
 * {@link WorkloadOutboxEvent} in the same transaction as the training change it describes, so it
 * exists if and only if that change commits. Nothing is sent from inside the transaction:
 * {@link WorkloadOutboxDispatcher} delivers the row after commit, and the outbox processor retries
 * whatever that could not deliver.
 */
@Component
public class WorkloadOutbox {

    private static final Logger log = LoggerFactory.getLogger(WorkloadOutbox.class);

    private final WorkloadOutboxRepository outboxRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;
    private final Duration processorDelay;

    public WorkloadOutbox(
            WorkloadOutboxRepository outboxRepository,
            ApplicationEventPublisher eventPublisher,
            ObjectMapper objectMapper,
            @Value("${app.outbox.processor.interval:30000}") long processorDelayMs) {
        this.outboxRepository = outboxRepository;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
        this.processorDelay = Duration.ofMillis(processorDelayMs);
    }

    /**
     * Stores an ADD/DELETE notification for the training. Must run inside the caller's transaction.
     * The row is only due for the processor one interval from now, so the processor doesn't race the
     * immediate delivery after commit.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(Training training, TrainerWorkloadRequestDto.ActionType actionType) {
        Trainer trainer = training.getTrainer();
        TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
                training.getId() == null ? null : training.getId().longValue(),
                trainer.getUsername(),
                trainer.getFirstName(),
                trainer.getLastName(),
                trainer.isActive(),
                training.getDate(),
                training.getDuration(),
                actionType);

        WorkloadOutboxEvent event = WorkloadOutboxEvent.builder()
                .trainingId(request.trainingId())
                .trainerUsername(request.trainerUsername())
                .trainerFirstName(request.trainerFirstName())
                .trainerLastName(request.trainerLastName())
                .isActive(request.isActive())
                .trainingDate(request.trainingDate().atStartOfDay())
                .trainingDuration(request.trainingDuration())
                .actionType(actionType == TrainerWorkloadRequestDto.ActionType.ADD
                        ? WorkloadOutboxEvent.ActionType.ADD
                        : WorkloadOutboxEvent.ActionType.DELETE)
                .payload(toJson(request))
                .status(WorkloadOutboxEvent.OutboxStatus.PENDING)
                .nextAttemptAt(LocalDateTime.now().plus(processorDelay))
                .build();

        outboxRepository.save(event);
        eventPublisher.publishEvent(new WorkloadOutboxEventCreated(event.getId()));
        log.info("Queued workload {} for training {} (trainer {}) as outbox event {}",
                actionType, request.trainingId(), request.trainerUsername(), event.getId());
    }

    /** The request an outbox row stands for. */
    public static TrainerWorkloadRequestDto toRequest(WorkloadOutboxEvent event) {
        return new TrainerWorkloadRequestDto(
                event.getTrainingId(),
                event.getTrainerUsername(),
                event.getTrainerFirstName(),
                event.getTrainerLastName(),
                event.isActive(),
                event.getTrainingDate().toLocalDate(),
                event.getTrainingDuration(),
                event.getActionType() == WorkloadOutboxEvent.ActionType.ADD
                        ? TrainerWorkloadRequestDto.ActionType.ADD
                        : TrainerWorkloadRequestDto.ActionType.DELETE);
    }

    private String toJson(TrainerWorkloadRequestDto request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException e) {
            // The payload column is informational only; the processor rebuilds the request from the columns
            log.warn("Could not serialize workload request for training {}: {}", request.trainingId(), e.getMessage());
            return null;
        }
    }
}
