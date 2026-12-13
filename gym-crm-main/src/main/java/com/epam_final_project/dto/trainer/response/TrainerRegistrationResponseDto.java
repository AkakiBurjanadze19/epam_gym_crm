package com.epam_final_project.dto.trainer.response;

public record TrainerRegistrationResponseDto(String username, String password) {

    /** Masks the generated password, so an accidental log line never contains it. */
    @Override
    public String toString() {
        return "TrainerRegistrationResponseDto[username=" + username + ", password=***]";
    }
}
