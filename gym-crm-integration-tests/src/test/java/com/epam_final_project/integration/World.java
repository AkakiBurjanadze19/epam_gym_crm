package com.epam_final_project.integration;

import com.epam_final_project.integration.support.ApiClient.ApiResponse;
import com.epam_final_project.integration.support.MicroservicesEnvironment;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * State of one scenario, shared by the step classes (PicoContainer creates one per scenario): the users it
 * registered and the last HTTP response.
 */
public class World {

    /** A user of the scenario: the name used in the feature file and the generated credentials. */
    public static final class User {
        final String firstName;
        final String lastName;
        String username;
        String password;
        String token;

        User(String firstName, String lastName) {
            this.firstName = firstName;
            this.lastName = lastName;
        }
    }

    final MicroservicesEnvironment environment = MicroservicesEnvironment.start();
    private final Map<String, User> users = new HashMap<>();
    /** Appended to last names: users of earlier scenarios stay in the database. */
    private final String nameSuffix = randomLetters(6);
    private ApiResponse lastResponse;

    User newUser(String alias) {
        String[] parts = alias.split(" ", 2);
        User user = new User(parts[0], (parts.length > 1 ? parts[1] : "") + nameSuffix);
        users.put(alias, user);
        return user;
    }

    User user(String alias) {
        User user = users.get(alias);
        if (user == null) {
            throw new IllegalStateException("No user \"" + alias + "\" in this scenario");
        }
        return user;
    }

    String mainApp() {
        return environment.mainApp().baseUrl();
    }

    ApiResponse remember(ApiResponse response) {
        lastResponse = response;
        return response;
    }

    ApiResponse lastResponse() {
        if (lastResponse == null) {
            throw new IllegalStateException("No request was sent in this scenario");
        }
        return lastResponse;
    }

    private static String randomLetters(int length) {
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < length; i++) {
            letters.append((char) ('a' + ThreadLocalRandom.current().nextInt(26)));
        }
        return letters.toString();
    }
}
