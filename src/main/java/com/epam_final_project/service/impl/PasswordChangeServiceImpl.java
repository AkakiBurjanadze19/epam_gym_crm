package com.epam_final_project.service.impl;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.security.PasswordMigrationService;
import com.epam_final_project.service.PasswordChangeService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class PasswordChangeServiceImpl implements PasswordChangeService {
    private final TraineeDao traineeDao;
    private final TrainerDao trainerDao;
    private final PasswordEncoder passwordEncoder;
    private final PasswordMigrationService passwordMigrationService;

    public PasswordChangeServiceImpl(
            TraineeDao traineeDao,
            TrainerDao trainerDao,
            PasswordEncoder passwordEncoder,
            PasswordMigrationService passwordMigrationService
    ) {
        this.traineeDao = traineeDao;
        this.trainerDao = trainerDao;
        this.passwordEncoder = passwordEncoder;
        this.passwordMigrationService = passwordMigrationService;
    }

    @Override
    @Transactional
    public void changeLogin(String username, String oldPassword, String newPassword) {
        Optional<Trainee> trainee = traineeDao.findByUsername(username);
        Optional<Trainer> trainer = trainerDao.findByUsername(username);

        handleDataCorruption(username, trainee, trainer);

        if (handleTraineePasswordChange(oldPassword, newPassword, trainee)) return;

        if (handleTrainerPasswordChange(oldPassword, newPassword, trainer)) return;

        throw new IllegalArgumentException("User not found: " + username);
    }

    // ==================== Private Helper Methods ====================

    private void handleDataCorruption(String username, Optional<Trainee> trainee, Optional<Trainer> trainer) {
        if (trainee.isPresent() && trainer.isPresent()) {
            throw new IllegalStateException("Data corruption: username exists in both trainee and trainer tables: " + username);
        }
    }

    private boolean handleTraineePasswordChange(String oldPassword, String newPassword, Optional<Trainee> trainee) {
        if (trainee.isPresent()) {
            if (!passwordMigrationService.verifyPassword(trainee.get().getPassword(), oldPassword)) {
                throw new IllegalArgumentException("Invalid old password");
            }
            trainee.get().setPassword(passwordEncoder.encode(newPassword));
            return true;
        }
        return false;
    }

    private boolean handleTrainerPasswordChange(String oldPassword, String newPassword, Optional<Trainer> trainer) {
        if (trainer.isPresent()) {
            if (!passwordMigrationService.verifyPassword(trainer.get().getPassword(), oldPassword)) {
                throw new IllegalArgumentException("Invalid old password");
            }
            trainer.get().setPassword(passwordEncoder.encode(newPassword));
            return true;
        }
        return false;
    }
}