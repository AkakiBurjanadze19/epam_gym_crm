package com.epam_final_project.service;

public interface PasswordChangeService {
    void changeLogin(String username, String oldPassword, String newPassword);
}