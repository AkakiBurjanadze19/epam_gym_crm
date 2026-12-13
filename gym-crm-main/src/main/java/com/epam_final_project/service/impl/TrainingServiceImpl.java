package com.epam_final_project.service.impl;

import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.dao.TrainingDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Training;
import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.outbox.WorkloadOutbox;
import com.epam_final_project.service.TrainingService;
import com.epam_final_project.validation.TrainingLimits;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;

@Service
public class TrainingServiceImpl implements TrainingService {
    private static final Logger log = LoggerFactory.getLogger(TrainingServiceImpl.class);
    private TrainingDao trainingDao;
    private TraineeDao traineeDao;
    private TrainerDao trainerDao;
    private TrainingMapper trainingMapper;
    private BusinessMetrics businessMetrics;
    private WorkloadOutbox workloadOutbox;
    private TrainingLimits trainingLimits;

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

    @Autowired
    public void setWorkloadOutbox(WorkloadOutbox workloadOutbox) {
        this.workloadOutbox = workloadOutbox;
    }

    @Autowired
    public void setTrainingLimits(TrainingLimits trainingLimits) {
        this.trainingLimits = trainingLimits;
    }

    @Override
    @Transactional
    public void createTraining(CreateTrainingRequestDto request, String authUsername) {
        log.info("creating training for trainee: {}, trainer: {} by user: {}",
                request.traineeUsername(), request.trainerUsername(), authUsername);

        Trainee trainee = getTrainee(request);
        Trainer trainer = getTrainer(request);

        // Authorization check: only the trainee or trainer can create training for themselves
        if (!authUsername.equals(trainee.getUsername()) && !authUsername.equals(trainer.getUsername())) {
            throw new SecurityException("Unauthorized: can only create training for yourself");
        }

        requireAssigned(trainer, trainee);

        Training training = trainingMapper.toEntity(request);
        training.setTrainee(trainee);
        training.setTrainer(trainer);

        handleUnassignedSpecialization(trainer);
        training.setType(trainer.getSpecialization());

        validateTraining(training);

        trainingDao.create(training);

        // Written in this transaction, delivered to the workload service after commit
        workloadOutbox.enqueue(training, TrainerWorkloadRequestDto.ActionType.ADD);

        if (businessMetrics != null) {
            businessMetrics.incrementTrainingCreations();
        }
    }

    @Override
    @Transactional
    public void deleteTraining(Integer trainingId, String authUsername) {
        log.info("deleting training with id: {} by user: {}", trainingId, authUsername);

        Training training = trainingDao.findById(trainingId)
                .orElseThrow(() -> new EntityNotFoundException("Training not found with id: " + trainingId));

        // Authorization check: only the trainee or trainer can delete their training
        if (!authUsername.equals(training.getTrainee().getUsername()) &&
            !authUsername.equals(training.getTrainer().getUsername())) {
            throw new SecurityException("Unauthorized: can only delete your own training");
        }

        deleteAndNotify(training);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAllTrainingsOf(Trainee trainee) {
        for (Training training : new ArrayList<>(trainee.getTrainings())) {
            trainee.getTrainings().remove(training);
            deleteAndNotify(training);
        }
    }

    /** The one path that deletes a training: queues the workload DELETE in the same transaction. */
    private void deleteAndNotify(Training training) {
        workloadOutbox.enqueue(training, TrainerWorkloadRequestDto.ActionType.DELETE);
        trainingDao.delete(training.getId());
    }

    private Trainee getTrainee(CreateTrainingRequestDto request) {
        Trainee trainee = traineeDao
                .findByUsername(request.traineeUsername())
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found"));
        return trainee;
    }

    private Trainer getTrainer(CreateTrainingRequestDto request) {
        Trainer trainer = trainerDao
                .findByUsername(request.trainerUsername())
                .orElseThrow(() -> new EntityNotFoundException("Trainer not found"));
        return trainer;
    }

    /**
     * Only a trainer assigned to the trainee (trainer_trainee) may be booked, so nobody can attach trainings,
     * and workload minutes, to a stranger. Checked at creation only: unassigning a trainer later keeps the
     * existing trainings (and their workload), and they stay deletable by either side.
     */
    private void requireAssigned(Trainer trainer, Trainee trainee) {
        boolean assigned = trainer.getTrainees().stream()
                .anyMatch(assignedTrainee -> trainee.getUsername().equals(assignedTrainee.getUsername()));
        if (!assigned) {
            throw new IllegalArgumentException(
                    "Trainer " + trainer.getUsername() + " is not assigned to trainee " + trainee.getUsername());
        }
    }

    private void handleUnassignedSpecialization(Trainer trainer) {
        if (trainer.getSpecialization() == null) {
            throw new IllegalArgumentException("Trainer must have a specialization assigned");
        }
    }

    private void validateTraining(Training training) {
        if (training.getName() == null || training.getName().isBlank()) {
            throw new IllegalArgumentException("training name must not be null or empty");
        }

        if (training.getName().length() > TrainingLimits.MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "Training name must be at most " + TrainingLimits.MAX_NAME_LENGTH + " characters");
        }

        if (training.getDate() == null) {
            throw new IllegalArgumentException("training date must be provided. it cannot be null");
        }

        if (!trainingLimits.isDateAllowed(training.getDate())) {
            throw new IllegalArgumentException(trainingLimits.dateMessage());
        }

        if (!trainingLimits.isDurationAllowed(training.getDuration())) {
            throw new IllegalArgumentException(trainingLimits.durationMessage());
        }
    }
}