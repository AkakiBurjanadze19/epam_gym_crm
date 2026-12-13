package com.epam_final_project.service.impl;

import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.dto.trainee.request.CreateTraineeRequest;
import com.epam_final_project.dto.trainee.request.UpdateTraineeProfileRequestDto;
import com.epam_final_project.dto.trainee.response.TraineeProfileDto;
import com.epam_final_project.dto.trainee.response.UpdateTraineeProfileResponseDto;
import com.epam_final_project.dto.trainee.response.TraineeRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.training.response.TraineeTrainingResponseDto;
import com.epam_final_project.mapper.TraineeMapper;
import com.epam_final_project.mapper.TrainerMapper;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.security.AccessTokenRevocationService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.service.RefreshTokenService;
import com.epam_final_project.service.TraineeService;
import com.epam_final_project.service.TrainingService;
import com.epam_final_project.util.UsernameAndPasswordGenerator;
import com.epam_final_project.util.UsernameConflictChecker;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class TraineeServiceImpl implements TraineeService {
    private static final Logger log = LoggerFactory.getLogger(TraineeServiceImpl.class);
    private TraineeDao traineeDao;
    private TrainerDao trainerDao;
    private TraineeMapper traineeMapper;
    private TrainerMapper trainerMapper;
    private TrainingMapper trainingMapper;
    private UsernameConflictChecker usernameConflictChecker;
    private EntityManager em;
    private BusinessMetrics businessMetrics;
    private RefreshTokenService refreshTokenService;
    private AccessTokenRevocationService accessTokenRevocationService;
    private LoginAttemptService loginAttemptService;
    private TrainingService trainingService;

    @Autowired
    public void setTraineeDao(TraineeDao traineeDao) {
        this.traineeDao = traineeDao;
    }

    @Autowired
    public void setTrainerDao(TrainerDao trainerDao) {
        this.trainerDao = trainerDao;
    }

    @Autowired
    public void setTraineeMapper(TraineeMapper traineeMapper) {
        this.traineeMapper = traineeMapper;
    }

    @Autowired
    public void setTrainerMapper(TrainerMapper trainerMapper) {
        this.trainerMapper = trainerMapper;
    }

    @Autowired
    public void setTrainingMapper(TrainingMapper trainingMapper) {
        this.trainingMapper = trainingMapper;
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
    public void setRefreshTokenService(RefreshTokenService refreshTokenService) {
        this.refreshTokenService = refreshTokenService;
    }

    @Autowired
    public void setAccessTokenRevocationService(AccessTokenRevocationService accessTokenRevocationService) {
        this.accessTokenRevocationService = accessTokenRevocationService;
    }

    @Autowired
    public void setLoginAttemptService(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
    }

    @Autowired
    public void setTrainingService(TrainingService trainingService) {
        this.trainingService = trainingService;
    }

    @Autowired
    public void setEntityManager(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional
    public TraineeRegistrationResponseDto createTrainee(CreateTraineeRequest request) {
        log.info("creating trainee: {}", request);

        checkIfUsernameExistsAsTrainer(request);

        Trainee trainee = traineeMapper.toEntity(request);

        validateTrainee(trainee);

        generateUsernameAndPassword(trainee);

        // Store plain password for response
        String plainPassword = trainee.getPassword();

        // Encode password with BCrypt before saving
        trainee.setPassword(passwordEncoder().encode(plainPassword));

        traineeDao.create(trainee);

        if (businessMetrics != null) {
            businessMetrics.incrementTraineeRegistrations();
        }

        // Return the plain password for the registration response
        return new TraineeRegistrationResponseDto(trainee.getUsername(), plainPassword);
    }

    // Use the Spring-managed PasswordEncoder bean
    private PasswordEncoder passwordEncoder() {
        return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12);
    }

    private void checkIfUsernameExistsAsTrainer(CreateTraineeRequest request) {
        usernameConflictChecker.checkUsernameConflict(
                request.firstName(),
                request.lastName(),
                false
        );
    }

    private void generateUsernameAndPassword(Trainee trainee) {
        if (trainee.getUsername() == null || trainee.getUsername().isEmpty()) {
                trainee.setUsername(UsernameAndPasswordGenerator.generateUsername(
                        trainee.getFirstName(),
                        trainee.getLastName(),
                        traineeDao,
                        trainerDao
                ));
        }

        if (trainee.getPassword() == null || trainee.getPassword().isEmpty()) {
            trainee.setPassword(UsernameAndPasswordGenerator.generatePassword());
        }
    }

    private void validateTrainee(Trainee trainee) {
        if (trainee.getFirstName() == null || trainee.getFirstName().isEmpty()) {
            throw new IllegalArgumentException("first name must not be null or empty");
        }

        if (trainee.getLastName() == null || trainee.getLastName().isEmpty()) {
            throw new IllegalArgumentException("last name must not be null or empty");
        }
    }

    @Override
    @Transactional
    public UpdateTraineeProfileResponseDto updateTrainee(
            UpdateTraineeProfileRequestDto request,
            String username
    ) {
        log.info("updating trainee with username {} with updated trainee: {}", username, request);

        Optional<Trainee> foundTrainee = traineeDao.findByUsername(username);
        if (foundTrainee.isEmpty()) {
            throw new EntityNotFoundException("Trainee not found: " + username);
        }

        Trainee trainee = getUpdatedTrainee(request, foundTrainee);

        traineeDao.update(trainee, trainee.getId());

        List<TrainerSummaryDto> trainerSummaryDtos = getTrainerSummaryDtos(trainee);

        return getUpdateTraineeProfileResponseDto(trainee, trainerSummaryDtos);
    }

    private UpdateTraineeProfileResponseDto getUpdateTraineeProfileResponseDto(
            Trainee trainee,
            List<TrainerSummaryDto> trainerSummaryDtos
    ) {
        return new UpdateTraineeProfileResponseDto(
                trainee.getUsername(),
                trainee.getFirstName(),
                trainee.getLastName(),
                trainee.getDateOfBirth(),
                trainee.getAddress(),
                trainee.isActive(),
                trainerSummaryDtos
        );
    }

    private List<TrainerSummaryDto> getTrainerSummaryDtos(Trainee trainee) {
        List<TrainerSummaryDto> trainerSummaryDtos = trainee
                .getTrainers()
                .stream()
                .map(trainerMapper::toDto)
                .toList();
        return trainerSummaryDtos;
    }

    private Trainee getUpdatedTrainee(
            UpdateTraineeProfileRequestDto request,
            Optional<Trainee> foundTrainee
    ) {
        Trainee trainee = foundTrainee.get();
        trainee.setFirstName(request.firstName());
        trainee.setLastName(request.lastName());
        trainee.setDateOfBirth(request.dateOfBirth());
        trainee.setAddress(request.address());
        trainee.setActive(request.isActive());
        return trainee;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TraineeProfileDto> selectTraineeByUsername(String username) {
        return traineeDao
                .findByUsername(username)
                .map(traineeMapper::toDto);
    }

    @Override
    @Transactional
    public void activateDeactivateTrainee(String username, boolean isActive) {
        Optional<Trainee> foundTrainee = traineeDao.findByUsername(username);
        if (foundTrainee.isEmpty()) {
            throw new EntityNotFoundException("Trainee not found: " + username);
        }

        Trainee trainee = foundTrainee.get();
        trainee.setActive(isActive);
    }

    @Override
    @Transactional
    public void deleteTraineeByUsername(String traineeUsername) {
        Trainee trainee = traineeDao.findByUsername(traineeUsername)
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found: " + traineeUsername));

        // trainer_trainee is owned by Trainer: unlink explicitly, or its FK blocks the delete
        for (Trainer trainer : new ArrayList<>(trainee.getTrainers())) {
            trainer.removeTrainee(trainee);
        }
        // Not via the cascade: each training must queue a workload DELETE, or the trainers'
        // totals would keep counting it (notifications are delivered after commit)
        trainingService.deleteAllTrainingsOf(trainee);
        traineeDao.delete(trainee.getId());

        // Usernames are reused (First.Last), and tokens name the user only by username: without this,
        // the deleted account's tokens would work for the next account registered with the same name.
        // Same transaction as the delete, so the account is never gone while its tokens stay valid.
        refreshTokenService.revokeAllForUser(traineeUsername);
        accessTokenRevocationService.revokeAllIncludingCurrentSecond(traineeUsername);
        // Nor may its failed-login counters (and a lock) carry over to the next account with that name
        loginAttemptService.deleteAllFor(traineeUsername);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TraineeTrainingResponseDto> getTrainingsByUsernameAndCriteria(
            String username,
            LocalDate fromDate,
            LocalDate toDate,
            String trainerName,
            String trainingTypeName
    ) {
        return traineeDao
                .findTrainingsByUsernameAndCriteria(
                        username,
                        fromDate,
                        toDate,
                        trainerName,
                        trainingTypeName
                ).stream()
                .map(trainingMapper::toTraineeTrainingResponseDto)
                .toList();
    }

    @Override
    @Transactional
    public List<TrainerSummaryDto> updateTraineeTrainers(
            String traineeUsername,
            List<String> updatedTrainerUsernames
    ) {
        Trainee trainee = traineeDao.findByUsername(traineeUsername)
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found: " + traineeUsername));
        // Looked up here, not in the @Repository: exceptions thrown there are translated into
        // Spring's DataAccessException and would surface as 500 instead of 404
        List<Trainer> trainers = updatedTrainerUsernames.stream()
                .distinct()
                .map(username -> trainerDao.findByUsername(username)
                        .orElseThrow(() -> new EntityNotFoundException("Trainer not found: " + username)))
                .toList();

        traineeDao.updateTrainers(trainee, trainers);

        em.flush();
        em.refresh(trainee);

        List<TrainerSummaryDto> trainerDtos = getTrainerSummaryDtos(trainee);

        return trainerDtos;
    }
}