package com.epam_final_project.dto.trainee.response;

public record TraineeRegistrationResponseDto(String username, String password) {

    /** Masks the generated password, so an accidental log line never contains it. */
    @Override
    public String toString() {
        return "TraineeRegistrationResponseDto[username=" + username + ", password=***]";
    }
}
