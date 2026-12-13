package com.epam_final_project.dao;

import com.epam_final_project.dao.impl.TraineeDaoImpl;
import com.epam_final_project.dao.impl.TrainerDaoImpl;
import com.epam_final_project.dao.impl.TrainingDaoImpl;
import com.epam_final_project.dao.impl.TrainingTypeDaoImpl;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Training;
import com.epam_final_project.domain.TrainingType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@TestPropertySource(locations = "classpath:application.properties")
@Sql(scripts = {"/schema.sql", "/data.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Import({TrainerDaoImpl.class, TraineeDaoImpl.class, TrainingDaoImpl.class, TrainingTypeDaoImpl.class})
@Transactional
public class TrainerDaoImplTest {
    @PersistenceContext
    private EntityManager em;

    @Autowired
    private TrainerDao trainerDao;

    @Autowired
    private TraineeDao traineeDao;

    @Autowired
    private TrainingDao trainingDao;

    @Autowired
    private TrainingTypeDao trainingTypeDao;

    @BeforeEach
    public void setUp() {
        em.createQuery("DELETE FROM Trainer").executeUpdate();
    }

    @Test
    public void create_shouldCreateTrainerSuccessfully() {
        // Arrange
        Trainer trainer = getTrainer();

        // Act
        trainerDao.create(trainer);

        // Assert
        assertEquals("Maxime", trainer.getFirstName());
        assertEquals("Dvali", trainer.getLastName());
        assertEquals("maxime.dvali", trainer.getUsername());
        assertEquals("maxime200!", trainer.getPassword());
        assertTrue(trainer.isActive());
        assertEquals("Strength Training", trainer.getSpecialization().getTrainingTypeName());
    }

    @Test
    public void update_shouldUpdateTrainerFields() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);

        Trainer updatedTrainer = new Trainer();
        updatedTrainer.setFirstName("Joel");
        updatedTrainer.setLastName("Miller");
        updatedTrainer.setUsername("Joel.Miller");
        updatedTrainer.setPassword("newPassword");
        updatedTrainer.setActive(true);
        updatedTrainer.setSpecialization(new TrainingType("Mobility Training"));

        // Act
        trainerDao.update(updatedTrainer, trainer.getId());

        // Assert
        assertEquals("Joel", trainer.getFirstName());
        assertEquals("Miller", trainer.getLastName());
        assertEquals("maxime.dvali", trainer.getUsername());
        assertEquals("maxime200!", trainer.getPassword());
        assertTrue(trainer.isActive());
        assertEquals("Mobility Training", trainer.getSpecialization().getTrainingTypeName());
    }

    @Test
    public void update_shouldNotThrowExceptionTrainerEmpty() {
        // Arrange
        Integer trainerId = 200;
        Trainer updated = new Trainer();

        // Assert
        assertDoesNotThrow(() -> {
            trainerDao.update(updated, trainerId);
        });
    }

    @Test
    public void findByUsername_shouldReturnExistingTrainer() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);

        // Act
        Optional<Trainer> foundTrainer = trainerDao.findByUsername(trainer.getUsername());

        // Assert
        assertFalse(foundTrainer.isEmpty());
        assertEquals("Maxime", foundTrainer.get().getFirstName());
        assertEquals("Dvali", foundTrainer.get().getLastName());
    }

    @Test
    public void findByUsername_shouldReturnEmptyWhenInvalidUsernameIsProvided() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);

        // Act
        Optional<Trainer> foundTrainer = trainerDao.findByUsername("Invalid Username");

        // Assert
        assertTrue(foundTrainer.isEmpty());
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldReturnTrainingsList() {
        // Arrange
        Trainer trainer = getTrainer();
        Training training = getTraining();
        trainerDao.create(trainer);
        trainingDao.create(training);

        trainer.addTraining(training);

        // Act
        List<Training> trainers = trainerDao.findTrainingsByUsernameAndCriteria(
                trainer.getUsername(),
                null,
                null,
                null
        );

        // Assert
        assertNotNull(trainers);
    }

    @Test
    public void findTrainersNotAssignedOnTraineeByTraineeUsername_shouldReturnTrainersList() {
        // Arrange
        Trainer trainer = getTrainer();
        Training training = getTraining();
        trainerDao.create(trainer);
        trainingDao.create(training);

        Trainee trainee1 = getTrainee();
        Trainee trainee2 = new Trainee();
        trainee2.setFirstName("John");
        trainee2.setLastName("Carmack");
        trainee2.setUsername("John.Carmack");
        trainee2.setPassword("doom222");
        trainee2.setActive(true);
        trainee2.setDateOfBirth(LocalDate.of(1972, 3, 25));
        trainee2.setAddress("Rustaveli N12");
        traineeDao.create(trainee1);
        traineeDao.create(trainee2);

        trainee1.addTrainer(trainer);

        // Act
        List<Trainer> result = trainerDao.findTrainersNotAssignedOnTraineeByTraineeUsername("John.Carmack");

        // Assert
        assertNotNull(result);
        assertEquals(1, result.size());
    }

    private Trainer getTrainer() {
        Trainer trainer = new Trainer();
        trainer.setFirstName("Maxime");
        trainer.setLastName("Dvali");
        trainer.setUsername("maxime.dvali");
        trainer.setPassword("maxime200!");
        trainer.setActive(true);
        trainer.setSpecialization(trainingTypeDao.findById(3).get());
        return trainer;
    }

    private Training getTraining() {
        Training training = new Training();
        training.setName("Morning Cardio Blast");
        training.setType(trainingTypeDao.findById(2).get());
        training.setDate(LocalDate.of(2026, 9, 15));
        training.setDuration(1);
        return training;
    }

    private Training getTraining(LocalDate date) {
        Training training = new Training();
        training.setName("Training " + date);
        training.setType(trainingTypeDao.findById(2).get());
        training.setDate(date);
        training.setDuration(1);
        return training;
    }

    private Trainee getTrainee() {
        Trainee trainee = new Trainee();
        trainee.setFirstName("John");
        trainee.setLastName("Smith");
        trainee.setUsername("john.smith");
        trainee.setPassword("password123");
        trainee.setActive(true);
        trainee.setDateOfBirth(LocalDate.of(2005, 12, 3));
        trainee.setAddress("Rustaveli N12");
        return trainee;
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldFilterByFromDate() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);

        // Need a trainee for the trainings (query joins with trainee)
        Trainee trainee = getTrainee();
        trainee.setFirstName("Test");
        trainee.setLastName("Trainee");
        trainee.setUsername("test.trainee.fromdate");
        traineeDao.create(trainee);

        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));
        Training training3 = getTraining(LocalDate.of(2026, 12, 31));

        // Need to persist trainings first, then set both sides of the bidirectional relationship
        trainingDao.create(training1);
        trainingDao.create(training2);
        trainingDao.create(training3);

        trainer.addTraining(training1);
        trainer.addTraining(training2);
        trainer.addTraining(training3);
        training1.setTrainer(trainer);
        training1.setTrainee(trainee);
        training2.setTrainer(trainer);
        training2.setTrainee(trainee);
        training3.setTrainer(trainer);
        training3.setTrainee(trainee);

        // Act - filter from June 1, 2026
        List<Training> result = trainerDao.findTrainingsByUsernameAndCriteria(
                trainer.getUsername(),
                LocalDate.of(2026, 6, 1),
                null,
                null
        );

        // Assert - should only return training2 and training3
        assertEquals(2, result.size());
        assertTrue(result.stream().allMatch(t -> t.getDate().isAfter(LocalDate.of(2026, 5, 31)) || t.getDate().isEqual(LocalDate.of(2026, 6, 1))));
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldFilterByToDate() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);

        // Need a trainee for the trainings (query joins with trainee)
        Trainee trainee = getTrainee();
        trainee.setFirstName("Test");
        trainee.setLastName("Trainee");
        trainee.setUsername("test.trainee.todate");
        traineeDao.create(trainee);

        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));
        Training training3 = getTraining(LocalDate.of(2026, 12, 31));

        // Need to persist trainings first, then set both sides of the bidirectional relationship
        trainingDao.create(training1);
        trainingDao.create(training2);
        trainingDao.create(training3);

        trainer.addTraining(training1);
        trainer.addTraining(training2);
        trainer.addTraining(training3);
        training1.setTrainer(trainer);
        training1.setTrainee(trainee);
        training2.setTrainer(trainer);
        training2.setTrainee(trainee);
        training3.setTrainer(trainer);
        training3.setTrainee(trainee);

        // Act - filter to June 30, 2026
        List<Training> result = trainerDao.findTrainingsByUsernameAndCriteria(
                trainer.getUsername(),
                null,
                LocalDate.of(2026, 6, 30),
                null
        );

        // Assert - should only return training1 and training2
        assertEquals(2, result.size());
        assertTrue(result.stream().allMatch(t -> t.getDate().isBefore(LocalDate.of(2026, 7, 1)) || t.getDate().isEqual(LocalDate.of(2026, 6, 30))));
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldFilterByTraineeName() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);

        Trainee trainee1 = getTrainee();
        trainee1.setFirstName("Jane");
        trainee1.setLastName("Doe");
        trainee1.setUsername("jane.doe.filter");  // Unique to avoid conflicts
        traineeDao.create(trainee1);

        Trainee trainee2 = getTrainee();
        trainee2.setFirstName("Bob");
        trainee2.setLastName("Smith");
        trainee2.setUsername("bob.smith.filter");  // Unique to avoid conflicts
        traineeDao.create(trainee2);

        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));

        // Need to persist trainings first
        trainingDao.create(training1);
        trainingDao.create(training2);

        trainer.addTraining(training1);
        trainer.addTraining(training2);
        training1.setTrainer(trainer);
        training1.setTrainee(trainee1);
        training2.setTrainer(trainer);
        training2.setTrainee(trainee2);

        // Act - filter by trainee name "Jane Doe"
        List<Training> result = trainerDao.findTrainingsByUsernameAndCriteria(
                trainer.getUsername(),
                null,
                null,
                "Jane Doe"
        );

        // Assert - should only return training1 (with Jane Doe)
        assertEquals(1, result.size());
        assertEquals("jane.doe.filter", result.get(0).getTrainee().getUsername());
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldReturnEmpty_whenNoMatch() {
        // Arrange
        Trainer trainer = getTrainer();
        trainerDao.create(trainer);
        Training training = getTraining(LocalDate.of(2026, 1, 1));

        trainer.addTraining(training);
        training.setTrainer(trainer);

        // Act - filter by future date that won't match
        List<Training> result = trainerDao.findTrainingsByUsernameAndCriteria(
                trainer.getUsername(),
                LocalDate.of(2030, 1, 1),
                null,
                null
        );

        // Assert
        assertTrue(result.isEmpty());
    }

    @Test
    public void findTrainersNotAssignedOnTraineeByTraineeUsername_shouldReturnEmpty_whenTraineeNotFound() {
        // Act
        List<Trainer> result = trainerDao.findTrainersNotAssignedOnTraineeByTraineeUsername("nonexistent");

        // Assert
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    public void findTrainersNotAssignedOnTraineeByTraineeUsername_shouldReturnAllTrainers_whenTraineeHasNoTrainers() {
        // Arrange
        Trainer trainer1 = getTrainer();
        trainer1.setFirstName("Trainer");
        trainer1.setLastName("One");
        trainer1.setUsername("trainer.one");
        trainerDao.create(trainer1);

        Trainer trainer2 = getTrainer();
        trainer2.setFirstName("Trainer");
        trainer2.setLastName("Two");
        trainer2.setUsername("trainer.two");
        trainerDao.create(trainer2);

        Trainee trainee = getTrainee();
        trainee.setFirstName("New");
        trainee.setLastName("Trainee");
        trainee.setUsername("new.trainee");
        traineeDao.create(trainee);

        // Act
        List<Trainer> result = trainerDao.findTrainersNotAssignedOnTraineeByTraineeUsername("new.trainee");

        // Assert - should return all trainers since trainee has none assigned
        assertEquals(2, result.size());
    }
}