package com.epam_final_project.service.impl;

import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.dao.TrainingTypeDao;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.TrainingType;
import com.epam_final_project.dto.common.TraineeSummaryDto;
import com.epam_final_project.dto.trainer.request.CreateTrainerRequest;
import com.epam_final_project.dto.trainer.request.UpdateTrainerProfileRequestDto;
import com.epam_final_project.dto.trainer.response.TrainerProfileDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.trainer.response.TrainerRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.UpdateTrainerProfileResponseDto;
import com.epam_final_project.dto.training.response.TrainerTrainingResponseDto;
import com.epam_final_project.mapper.TraineeMapper;
import com.epam_final_project.mapper.TrainerMapper;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.service.TrainerService;
import com.epam_final_project.util.UsernameAndPasswordGenerator;
import com.epam_final_project.util.UsernameConflictChecker;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
public class TrainerServiceImpl implements TrainerService {
    private static final Logger log = LoggerFactory.getLogger(TrainerServiceImpl.class);
    private TrainerDao trainerDao;
    private TraineeDao traineeDao;
    private TrainingTypeDao trainingTypeDao;
    private TrainerMapper trainerMapper;
    private TrainingMapper trainingMapper;
    private TraineeMapper traineeMapper;
    private UsernameConflictChecker usernameConflictChecker;
    private BusinessMetrics businessMetrics;
    private PasswordEncoder passwordEncoder;

    @Autowired
    public void setTrainerDao(TrainerDao trainerDao) {
        this.trainerDao = trainerDao;
    }

    @Autowired
    public void setTraineeDao(TraineeDao traineeDao) {
        this.traineeDao = traineeDao;
    }

    @Autowired
    public void setTrainerMapper(TrainerMapper trainerMapper) {
        this.trainerMapper = trainerMapper;
    }

    @Autowired
    public void setTraineeMapper(TraineeMapper traineeMapper) {
        this.traineeMapper = traineeMapper;
    }

    @Autowired
    public void setTrainingMapper(TrainingMapper trainingMapper) {
        this.trainingMapper = trainingMapper;
    }

    @Autowired
    public void setTrainingTypeDao(TrainingTypeDao trainingTypeDao) {
        this.trainingTypeDao = trainingTypeDao;
    }

    @Autowired
    public void setUsernameConflictChecker(UsernameConflictChecker usernameConflictChecker) {
        this.usernameConflictChecker = usernameConflictChecker;
    }

    @Autowired
    public void setBusinessMetrics(BusinessMetrics businessMetrics) {
        this.businessMetrics = businessMetrics;
    }

    @Autowired
    public void setPasswordEncoder(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public TrainerRegistrationResponseDto createTrainer(CreateTrainerRequest request) {
        log.info("creating trainer: {}", request);

        checkIfUsernameExistsAsTrainee(request);

        Trainer trainer = trainerMapper.toEntity(request);

        TrainingType specialization = getTrainingType(request);
        trainer.setSpecialization(specialization);

        validateTrainer(trainer);

        generateUsernameAndPassword(trainer);

        // Store plain password for response
        String plainPassword = trainer.getPassword();

        // Encode password with BCrypt before saving
        trainer.setPassword(passwordEncoder.encode(plainPassword));

        trainerDao.create(trainer);

        if (businessMetrics != null) {
            businessMetrics.incrementTrainerRegistrations();
        }

        // Return the plain password for the registration response
        return new TrainerRegistrationResponseDto(trainer.getUsername(), plainPassword);
    }



    private TrainingType getTrainingType(CreateTrainerRequest request) {
        String specializationName = request.getSpecialization();
        if (specializationName == null || specializationName.isBlank()) {
            throw new IllegalArgumentException("Specialization must not be null or empty");
        }

        TrainingType specialization = trainingTypeDao
                .findByTrainingTypeName(specializationName)
                .orElseThrow(() -> new IllegalArgumentException("Invalid specialization: " +
                        specializationName));
        return specialization;
    }

    private void checkIfUsernameExistsAsTrainee(CreateTrainerRequest request) {
        usernameConflictChecker.checkUsernameConflict(
                request.getFirstName(),
                request.getLastName(),
                true
        );
    }

    private void generateUsernameAndPassword(Trainer trainer) {
        if (trainer.getUsername() == null || trainer.getUsername().isEmpty()) {
            trainer.setUsername(UsernameAndPasswordGenerator.generateUsername(
                    trainer.getFirstName(),
                    trainer.getLastName(),
                    traineeDao,
                    trainerDao
            ));
        }

        if (trainer.getPassword() == null || trainer.getPassword().isEmpty()) {
            trainer.setPassword(UsernameAndPasswordGenerator.generatePassword());
        }
    }

    private static void validateTrainer(Trainer trainer) {
        if (trainer.getFirstName() == null || trainer.getFirstName().isEmpty()) {
            throw new IllegalArgumentException("first name must not be null or empty");
        }

        if (trainer.getLastName() == null || trainer.getLastName().isEmpty()) {
            throw new IllegalArgumentException("last name must not be null or empty");
        }
    }

    @Override
    @Transactional
    public UpdateTrainerProfileResponseDto updateTrainer(
            UpdateTrainerProfileRequestDto request,
            String username
    ) {
        log.info("updating trainer with username {} with updated trainer: {}", username, request);

        Optional<Trainer> foundTrainer = trainerDao.findByUsername(username);
        if (foundTrainer.isEmpty()) {
            throw new EntityNotFoundException("Trainer not found: " + username);
        }

        Trainer trainer = foundTrainer.get();
        trainer.setFirstName(request.getFirstName());
        trainer.setLastName(request.getLastName());
        trainer.setActive(request.getIsActive());

        trainerDao.update(trainer, trainer.getId());

        List<TraineeSummaryDto> trainees = getTraineeSummaryDtos(trainer);

        return getUpdateTrainerProfileResponseDto(trainer, trainees);
    }

    private UpdateTrainerProfileResponseDto getUpdateTrainerProfileResponseDto(
            Trainer updatedTrainer,
            List<TraineeSummaryDto> trainees
    ) {
        return new UpdateTrainerProfileResponseDto(
                updatedTrainer.getUsername(),
                updatedTrainer.getFirstName(),
                updatedTrainer.getLastName(),
                updatedTrainer.getSpecialization() != null ? updatedTrainer.getSpecialization().getTrainingTypeName() : null,
                updatedTrainer.isActive(),
                trainees
        );
    }

    private List<TraineeSummaryDto> getTraineeSummaryDtos(Trainer updatedTrainer) {
        List<TraineeSummaryDto> trainees = updatedTrainer
                .getTrainees()
                .stream()
                .map(traineeMapper::toSummaryDto)
                .toList();
        return trainees;
    }

    @Override
    public Optional<TrainerProfileDto> selectTrainerByUsername(String username) {
        return trainerDao
                .findByUsername(username)
                .map(trainerMapper::toTrainerProfileDto);
    }

    @Override
    @Transactional
    public void activateDeactivateTrainer(String username, boolean isActive) {
        Optional<Trainer> foundTrainer = trainerDao.findByUsername(username);
        if (foundTrainer.isEmpty()) {
            throw new EntityNotFoundException("Trainer not found: " + username);
        }

        Trainer trainer = foundTrainer.get();
        trainer.setActive(isActive);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrainerTrainingResponseDto> getTrainingsByUsernameAndCriteria(
            String trainerUsername,
            LocalDate fromDate,
            LocalDate toDate,
            String traineeName
    ) {
        return trainerDao.findTrainingsByUsernameAndCriteria(
                trainerUsername, fromDate, toDate, traineeName)
                .stream()
                .map(trainingMapper::toTrainerTrainingResponseDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TrainerSummaryDto> getTrainersNotAssignedOnTraineeByTraineeUsername(String username) {
        return trainerDao
                .findTrainersNotAssignedOnTraineeByTraineeUsername(username)
                .stream()
                .map(trainerMapper::toDto)
                .toList();
    }
}