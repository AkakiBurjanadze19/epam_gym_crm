package com.epam_final_project.util;

import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UsernameAndPasswordGenerator {
    private static final Logger log = LoggerFactory.getLogger(UsernameAndPasswordGenerator.class);

    /** 10 lowercase letters (about 47 bits): meets the password policy (8 characters to 72 bytes). */
    private static final int PASSWORD_LENGTH = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static String generateUsername(
            String firstName,
            String lastName,
            TraineeDao traineeDao,
            TrainerDao trainerDao
    ) {
        String base = firstName + "." + lastName;

        Set<String> existingUsernames = new HashSet<>();
        existingUsernames.addAll(traineeDao.findUsernamesStartingWith(base));
        existingUsernames.addAll(trainerDao.findUsernamesStartingWith(base));

        String username = base;
        int suffix = 1;
        while (existingUsernames.contains(username)) {
            username = base + (suffix++);
        }

        return username;
    }

    public static String generatePassword() {
        log.debug("Generating new password");

        StringBuilder password = new StringBuilder();
        for (int i = 0; i < PASSWORD_LENGTH; i++) {
            char c = (char)(RANDOM.nextInt(26) + 'a');
            password.append(c);
        }

        return password.toString();
    }
}