package com.epam_final_project.trainerworkload.repository;

import com.epam_final_project.trainerworkload.model.TrainerTrainingSummary;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Trainer training summaries in MongoDB, searched and updated by trainer username (unique). Writes go through
 * {@link TrainerTrainingSummaryRepositoryCustom#create} and
 * {@link TrainerTrainingSummaryRepositoryCustom#updateByUsername}, which validate the document and protect
 * concurrent updates; don't use {@code save()} for them.
 */
@Repository
public interface TrainerTrainingSummaryRepository
        extends MongoRepository<TrainerTrainingSummary, String>, TrainerTrainingSummaryRepositoryCustom {

    /** The trainer's document; uses the unique {@code trainerUsername} index. */
    Optional<TrainerTrainingSummary> findByTrainerUsername(String trainerUsername);

    boolean existsByTrainerUsername(String trainerUsername);

    /** Trainers with this first and last name; uses the compound {@code (trainerFirstName, trainerLastName)} index. */
    List<TrainerTrainingSummary> findByTrainerFirstNameAndTrainerLastName(String trainerFirstName,
                                                                          String trainerLastName);
}
