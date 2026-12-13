package com.epam_final_project.service.impl;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.User;
import com.epam_final_project.security.AccessTokenRevocationService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.security.PasswordMigrationService;
import com.epam_final_project.service.PasswordChangeService;
import com.epam_final_project.service.RefreshTokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class PasswordChangeServiceImpl implements PasswordChangeService {
    private static final Logger log = LoggerFactory.getLogger(PasswordChangeServiceImpl.class);

    private final TraineeDao traineeDao;
    private final TrainerDao trainerDao;
    private final PasswordEncoder passwordEncoder;
    private final PasswordMigrationService passwordMigrationService;
    private final LoginAttemptService loginAttemptService;
    private final RefreshTokenService refreshTokenService;
    private final AccessTokenRevocationService accessTokenRevocationService;

    public PasswordChangeServiceImpl(
            TraineeDao traineeDao,
            TrainerDao trainerDao,
            PasswordEncoder passwordEncoder,
            PasswordMigrationService passwordMigrationService,
            LoginAttemptService loginAttemptService,
            RefreshTokenService refreshTokenService,
            AccessTokenRevocationService accessTokenRevocationService
    ) {
        this.traineeDao = traineeDao;
        this.trainerDao = trainerDao;
        this.passwordEncoder = passwordEncoder;
        this.passwordMigrationService = passwordMigrationService;
        this.loginAttemptService = loginAttemptService;
        this.refreshTokenService = refreshTokenService;
        this.accessTokenRevocationService = accessTokenRevocationService;
    }

    @Override
    @Transactional
    public void changeLogin(String username, String oldPassword, String newPassword, String clientIp) {
        // Same lockout as login: a stolen access token must not allow unlimited guesses
        loginAttemptService.checkNotLocked(username, clientIp);

        User user = findUser(username);

        if (!passwordMigrationService.verifyPassword(user.getPassword(), oldPassword)) {
            // Own transaction: this request fails, and its rollback must not undo the count
            loginAttemptService.recordFailure(username, clientIp);
            throw new IllegalArgumentException("Invalid old password");
        }

        user.setPassword(passwordEncoder.encode(newPassword));

        // Sign out every session, the caller's included, in the same transaction as the change.
        // Inclusive cutoff (this second and the next): a token minted by a login that verified the old
        // password concurrently must not survive either. Login answers 429 until the cutoff has passed.
        refreshTokenService.revokeAllForUser(username);
        accessTokenRevocationService.revokeAllForPasswordChange(username);
        loginAttemptService.recordSuccess(username, clientIp);
        log.info("Password changed for user {}; all sessions revoked", username);
    }

    private User findUser(String username) {
        Optional<Trainee> trainee = traineeDao.findByUsername(username);
        Optional<Trainer> trainer = trainerDao.findByUsername(username);

        if (trainee.isPresent() && trainer.isPresent()) {
            // A bug, not a client error: 500 with a generic message (the detail stays in the log)
            throw new IllegalStateException("Data corruption: username exists in both trainee and trainer tables: " + username);
        }
        if (trainee.isPresent()) {
            return trainee.get();
        }
        return trainer.orElseThrow(() -> new IllegalArgumentException("User not found: " + username));
    }
}
