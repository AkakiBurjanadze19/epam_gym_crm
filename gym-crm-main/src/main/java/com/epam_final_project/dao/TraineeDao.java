package com.epam_final_project.dao;

import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Training;
import jakarta.persistence.EntityNotFoundException;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TraineeDao {
    void create(Trainee trainee);
    void update(Trainee updatedTrainee, Integer traineeId);
    void delete(Integer traineeId);
    Optional<Trainee> findByUsername(String username);
    void deleteByUsername(String username) throws EntityNotFoundException;
    List<Training> findTrainingsByUsernameAndCriteria(
            String username,
            LocalDate fromDate,
            LocalDate toDate,
            String trainerName,
            String trainingTypeName
    );
    /** Replaces the trainee's trainers with the given (already loaded) ones. */
    void updateTrainers(Trainee trainee, List<Trainer> trainers);
    boolean existsByUsername(String username);
    List<String> findUsernamesStartingWith(String prefix);
}