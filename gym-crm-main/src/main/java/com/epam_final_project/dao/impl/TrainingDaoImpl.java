package com.epam_final_project.dao.impl;

import com.epam_final_project.dao.TrainingDao;
import com.epam_final_project.domain.Training;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public class TrainingDaoImpl implements TrainingDao {
    private static final Logger log = LoggerFactory.getLogger(TrainingDaoImpl.class);

    @PersistenceContext
    private EntityManager em;

    @Override
    public void create(Training training) {
        em.persist(training);
    }

    @Override
    public void delete(Integer trainingId) {
        Training training = em.find(Training.class, trainingId);
        if (training != null) {
            em.remove(training);
            log.info("Deleted training with id: {}", trainingId);
        } else {
            log.warn("Training not found with id: {}", trainingId);
        }
    }

    @Override
    public Optional<Training> findById(Integer trainingId) {
        Training training = em.find(Training.class, trainingId);
        return Optional.ofNullable(training);
    }

    @Override
    public boolean existsByIdAndUsername(Integer trainingId, String username) {
        String query = """
            SELECT COUNT(1) FROM Training t
            WHERE t.id = :trainingId
            AND (t.trainee.username = :username OR t.trainer.username = :username)
            """;
        Long count = em.createQuery(query, Long.class)
                .setParameter("trainingId", trainingId)
                .setParameter("username", username)
                .getSingleResult();
        return count > 0;
    }
}