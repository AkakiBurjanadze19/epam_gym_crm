package com.epam_final_project.dao;

import com.epam_final_project.domain.Training;

import java.util.Optional;

public interface TrainingDao {
    void create(Training training);
    void delete(Integer trainingId);
    Optional<Training> findById(Integer trainingId);
    boolean existsByIdAndUsername(Integer trainingId, String username);
}