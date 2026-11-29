package com.epam_final_project.health;

import com.epam_final_project.dao.TrainingTypeDao;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
public class TrainingTypeHealthIndicatorTest {

    @Autowired
    private TrainingTypeHealthIndicator trainingTypeHealthIndicator;

    @Autowired
    private TrainingTypeDao trainingTypeDao;

    @PersistenceContext
    private EntityManager em;

    @BeforeEach
    public void setUp() {
        em.createQuery("DELETE FROM TrainingType").executeUpdate();
    }

    @Test
    public void health_shouldReturnDown_whenNoTrainingTypes() {
        // Act
        Health health = trainingTypeHealthIndicator.health();

        // Assert
        assertEquals(Health.down().build().getStatus(), health.getStatus());
        assertEquals("No training types found", health.getDetails().get("trainingTypes"));
        assertEquals(6, health.getDetails().get("expectedCount"));
        assertEquals(0, health.getDetails().get("actualCount"));
    }

    @Test
    public void health_shouldReturnDown_whenIncompleteTrainingTypes() {
        // Arrange - add only 3 training types
        com.epam_final_project.domain.TrainingType type1 = new com.epam_final_project.domain.TrainingType("Type 1");
        com.epam_final_project.domain.TrainingType type2 = new com.epam_final_project.domain.TrainingType("Type 2");
        com.epam_final_project.domain.TrainingType type3 = new com.epam_final_project.domain.TrainingType("Type 3");
        em.persist(type1);
        em.persist(type2);
        em.persist(type3);
        em.flush();

        // Act
        Health health = trainingTypeHealthIndicator.health();

        // Assert
        assertEquals(Health.down().build().getStatus(), health.getStatus());
        assertEquals("Incomplete training types", health.getDetails().get("trainingTypes"));
        assertEquals(6, health.getDetails().get("expectedCount"));
        assertEquals(3, health.getDetails().get("actualCount"));
        assertEquals(3, health.getDetails().get("missing"));
    }

    @Test
    public void health_shouldReturnUp_whenTrainingTypesSeededCorrectly() {
        // Arrange - add 6 training types (the expected count)
        String[] types = {"Functional Training", "Mobility Training", "Strength Training",
                          "Balance Training", "Stretching", "Agility Training"};
        for (String typeName : types) {
            com.epam_final_project.domain.TrainingType type = new com.epam_final_project.domain.TrainingType(typeName);
            em.persist(type);
        }
        em.flush();

        // Act
        Health health = trainingTypeHealthIndicator.health();

        // Assert
        assertEquals(Health.up().build().getStatus(), health.getStatus());
        assertEquals("Seeded correctly", health.getDetails().get("trainingTypes"));
        assertEquals(6, health.getDetails().get("count"));
        assertNotNull(health.getDetails().get("types"));
        @SuppressWarnings("unchecked")
        java.util.List<String> typeNames = (java.util.List<String>) health.getDetails().get("types");
        assertEquals(6, typeNames.size());
    }

    @Test
    public void health_shouldReturnUp_whenMoreThanExpectedTrainingTypes() {
        // Arrange - add 7 training types (more than expected 6)
        String[] types = {"Functional Training", "Mobility Training", "Strength Training",
                          "Balance Training", "Stretching", "Agility Training", "Extra Type"};
        for (String typeName : types) {
            com.epam_final_project.domain.TrainingType type = new com.epam_final_project.domain.TrainingType(typeName);
            em.persist(type);
        }
        em.flush();

        // Act
        Health health = trainingTypeHealthIndicator.health();

        // Assert - should still be UP since count >= expected
        assertEquals(Health.up().build().getStatus(), health.getStatus());
        assertEquals("Seeded correctly", health.getDetails().get("trainingTypes"));
        assertEquals(7, health.getDetails().get("count"));
    }
}