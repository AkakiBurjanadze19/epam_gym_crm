package com.epam_final_project.security;

import com.epam_final_project.common.security.GymUserDetails;
import com.epam_final_project.common.security.UserType;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class GymUserDetailsService implements UserDetailsService {

    private final TraineeDao traineeDao;
    private final TrainerDao trainerDao;
    private final PasswordMigrationService passwordMigrationService;

    public GymUserDetailsService(TraineeDao traineeDao, TrainerDao trainerDao, PasswordMigrationService passwordMigrationService) {
        this.traineeDao = traineeDao;
        this.trainerDao = trainerDao;
        this.passwordMigrationService = passwordMigrationService;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Optional<Trainee> trainee = traineeDao.findByUsername(username);
        if (trainee.isPresent()) {
            Trainee t = trainee.get();
            return new GymUserDetails(t.getUsername(), t.getPassword(), UserType.TRAINEE, t.isActive());
        }

        Optional<Trainer> trainer = trainerDao.findByUsername(username);
        if (trainer.isPresent()) {
            Trainer tr = trainer.get();
            return new GymUserDetails(tr.getUsername(), tr.getPassword(), UserType.TRAINER, tr.isActive());
        }

        throw new UsernameNotFoundException("User not found: " + username);
    }

    /**
     * Verifies password and migrates from plain text to BCrypt if needed.
     * Returns true if password is valid (either BCrypt match or plain text match with migration).
     */
    public boolean verifyAndMigratePassword(String username, String rawPassword) {
        Optional<Trainee> trainee = traineeDao.findByUsername(username);
        Optional<Trainer> trainer = trainerDao.findByUsername(username);

        if (trainee.isPresent()) {
            return passwordMigrationService.verifyAndMigrate(trainee.get(), rawPassword);
        }

        if (trainer.isPresent()) {
            return passwordMigrationService.verifyAndMigrate(trainer.get(), rawPassword);
        }

        return false;
    }
}