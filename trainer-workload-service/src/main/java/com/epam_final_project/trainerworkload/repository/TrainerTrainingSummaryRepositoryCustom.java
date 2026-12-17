package com.epam_final_project.trainerworkload.repository;

import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;

/** Validated writes of trainer training summaries, keyed by trainer username. */
public interface TrainerTrainingSummaryRepositoryCustom {

    /**
     * Inserts a new trainer document with version 0.
     *
     * @throws jakarta.validation.ConstraintViolationException     if the document is invalid
     * @throws org.springframework.dao.DuplicateKeyException       if the trainer already has a document (a
     *                                                             concurrent consumer created it first)
     */
    TrainerTrainingSummary create(TrainerTrainingSummary summary);

    /**
     * Replaces the name, status, years and trainings of the trainer's document, found by
     * {@code summary.trainerUsername}, if its version is still {@code summary.version}, and increments the version
     * (also in {@code summary}).
     *
     * @return {@code false} if no such document exists or another consumer changed it since it was read
     * @throws jakarta.validation.ConstraintViolationException if the document is invalid
     */
    boolean updateByUsername(TrainerTrainingSummary summary);
}
