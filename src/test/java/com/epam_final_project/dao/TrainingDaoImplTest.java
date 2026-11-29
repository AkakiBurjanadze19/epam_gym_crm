package com.epam_final_project.dao;

import com.epam_final_project.dao.impl.TrainingDaoImpl;
import com.epam_final_project.dao.impl.TrainingTypeDaoImpl;
import com.epam_final_project.domain.Training;
import com.epam_final_project.domain.TrainingType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@TestPropertySource(locations = "classpath:application.properties")
@Sql(scripts = {"/schema.sql", "/data.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Import({TrainingDaoImpl.class, TrainingTypeDaoImpl.class})
@Transactional
public class TrainingDaoImplTest {
    @PersistenceContext
    private EntityManager em;

    @Autowired
    private TrainingDao trainingDao;

    @Autowired
    private TrainingTypeDao trainingTypeDao;

    @Test
    public void create_shouldCreateTrainingSuccessfully() {
        // Arrange
        Training training = new Training();
        training.setName("Morning Cardio Blast");
        training.setType(new TrainingType("Strength Training"));
        training.setDate(LocalDate.of(2026, 9, 15));
        training.setDuration(1);

        // Act
        trainingDao.create(training);

        // Assert
        assertEquals("Morning Cardio Blast", training.getName());
        assertEquals("Strength Training", training.getType().getTrainingTypeName());
        assertEquals(LocalDate.of(2026, 9, 15), training.getDate());
        assertEquals(1, training.getDuration());
    }

    @Test
    public void create_shouldCreateTrainingWithDifferentTypes() {
        // Arrange
        Training training1 = new Training();
        training1.setName("Training 1");
        training1.setType(trainingTypeDao.findById(1).get());
        training1.setDate(LocalDate.of(2026, 1, 1));
        training1.setDuration(60);

        Training training2 = new Training();
        training2.setName("Training 2");
        training2.setType(trainingTypeDao.findById(2).get());
        training2.setDate(LocalDate.of(2026, 2, 1));
        training2.setDuration(45);

        // Act
        trainingDao.create(training1);
        trainingDao.create(training2);

        // Assert
        assertNotNull(training1.getId());
        assertNotNull(training2.getId());
    }
}