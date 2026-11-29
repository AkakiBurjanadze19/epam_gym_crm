package com.epam_final_project.service.impl;

import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.dao.TrainingDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Training;
import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.service.TrainingService;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TrainingServiceImpl implements TrainingService {
    private static final Logger log = LoggerFactory.getLogger(TrainingServiceImpl.class);
    private TrainingDao trainingDao;
    private TraineeDao traineeDao;
    private TrainerDao trainerDao;
    private TrainingMapper trainingMapper;
    private BusinessMetrics businessMetrics;

    @Autowired
    public void setTrainingDao(TrainingDao trainingDao) {
        this.trainingDao = trainingDao;
    }

    @Autowired
    public void setTraineeDao(TraineeDao traineeDao) {
        this.traineeDao = traineeDao;
    }

    @Autowired
    public void setTrainerDao(TrainerDao trainerDao) {
        this.trainerDao = trainerDao;
    }

    @Autowired
    public void setTrainingMapper(TrainingMapper trainingMapper) {
        this.trainingMapper = trainingMapper;
    }

    @Autowired
    public void setBusinessMetrics(BusinessMetrics businessMetrics) {
        this.businessMetrics = businessMetrics;
    }

    @Override
    @Transactional
    public void createTraining(CreateTrainingRequestDto request, String authUsername) {
        log.info("creating training for trainee: {}, trainer: {} by user: {}",
                request.getTraineeUsername(), request.getTrainerUsername(), authUsername);

        Trainee trainee = getTrainee(request);
        Trainer trainer = getTrainer(request);

        // Authorization check: only the trainee or trainer can create training for themselves
        if (!authUsername.equals(trainee.getUsername()) && !authUsername.equals(trainer.getUsername())) {
            throw new SecurityException("Unauthorized: can only create training for yourself");
        }

        Training training = trainingMapper.toEntity(request);
        training.setTrainee(trainee);
        training.setTrainer(trainer);

        handleUnassignedSpecialization(trainer);
        training.setType(trainer.getSpecialization());

        validateTraining(training);

        trainingDao.create(training);

        if (businessMetrics != null) {
            businessMetrics.incrementTrainingCreations();
        }
    }

    private Trainee getTrainee(CreateTrainingRequestDto request) {
        Trainee trainee = traineeDao
                .findByUsername(request.getTraineeUsername())
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found"));
        return trainee;
    }

    private Trainer getTrainer(CreateTrainingRequestDto request) {
        Trainer trainer = trainerDao
                .findByUsername(request.getTrainerUsername())
                .orElseThrow(() -> new EntityNotFoundException("Trainer not found"));
        return trainer;
    }

    private void handleUnassignedSpecialization(Trainer trainer) {
        if (trainer.getSpecialization() == null) {
            throw new IllegalArgumentException("Trainer must have a specialization assigned");
        }
    }

    private void validateTraining(Training training) {
        if (training.getName() == null || training.getName().isEmpty()) {
            throw new IllegalArgumentException("training name must not be null or empty");
        }

        if (training.getDate() == null) {
            throw new IllegalArgumentException("training date must be provided. it cannot be null");
        }

        if (training.getDuration() <= 0) {
            throw new IllegalArgumentException("training duration must be a positive number");
        }
    }
}