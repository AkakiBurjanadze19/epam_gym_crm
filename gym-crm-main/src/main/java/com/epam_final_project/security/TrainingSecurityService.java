package com.epam_final_project.security;

import com.epam_final_project.dao.TrainingDao;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service("trainingSecurityService")
public class TrainingSecurityService {

    private final TrainingDao trainingDao;

    public TrainingSecurityService(TrainingDao trainingDao) {
        this.trainingDao = trainingDao;
    }

    public boolean canAccessTraining(Authentication authentication, Integer trainingId) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }

        String username = authentication.getName();

        // Efficient check without loading full entity
        boolean hasAccess = trainingDao.existsByIdAndUsername(trainingId, username);
        if (!hasAccess) {
            throw new EntityNotFoundException("Training not found with id: " + trainingId + " or access denied");
        }
        return true;
    }
}