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
import jakarta.persistence.EntityNotFoundException;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@TestPropertySource(locations = "classpath:application.properties")
@Sql(scripts = {"/schema.sql", "/data.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Import({TraineeDaoImpl.class, TrainerDaoImpl.class, TrainingDaoImpl.class, TrainingTypeDaoImpl.class})
@Transactional
public class TraineeDaoImplTest {
    @PersistenceContext
    private EntityManager em;

    @Autowired
    private TraineeDao traineeDao;

    @Autowired
    private TrainerDao trainerDao;

    @Autowired
    private TrainingDao trainingDao;

    @Autowired
    private TrainingTypeDao trainingTypeDao;

    @BeforeEach
    public void setUp() {
        em.createQuery("DELETE FROM Trainee").executeUpdate();
    }

    @Test
    public void create_shouldCreateTraineeSuccessfully() {
        Trainee trainee = getTrainee();

        assertEquals("John", trainee.getFirstName());
        assertEquals("Smith", trainee.getLastName());
        assertEquals("john.smith", trainee.getUsername());
        assertTrue(trainee.isActive());
        assertEquals(LocalDate.of(2005, 12, 3), trainee.getDateOfBirth());
        assertEquals("Rustaveli N12", trainee.getAddress());
        assertEquals("password123", trainee.getPassword());
    }

    @Test
    public void update_shouldUpdateTraineeFields() {
        Result result = getUpdatedResult();

        traineeDao.update(result.updatedTrainee(), result.existing().getId());

        assertEquals("Nikoloz", result.existing().getFirstName());
        assertEquals("Burduli", result.existing().getLastName());
        assertEquals("john.smith", result.existing().getUsername());
        assertEquals("currentPassword", result.existing().getPassword());
        assertFalse(result.existing().isActive());
        assertEquals(LocalDate.of(2002, 10, 12), result.existing().getDateOfBirth());
        assertEquals("Axalgazrdoba N5", result.existing().getAddress());
    }

    private Result getUpdatedResult() {
        Trainee existing = new Trainee();
        existing.setFirstName("John");
        existing.setLastName("Smith");
        existing.setUsername("john.smith");
        existing.setPassword("currentPassword");
        existing.setActive(true);
        existing.setDateOfBirth(LocalDate.of(2005, 12, 3));
        existing.setAddress("Rustaveli N12");
        traineeDao.create(existing);

        Trainee updatedTrainee = new Trainee();
        updatedTrainee.setFirstName("Nikoloz");
        updatedTrainee.setLastName("Burduli");
        updatedTrainee.setUsername("Nikoloz.Burduli");
        updatedTrainee.setPassword("newPassword");
        updatedTrainee.setActive(false);
        updatedTrainee.setDateOfBirth(LocalDate.of(2002, 10, 12));
        updatedTrainee.setAddress("Axalgazrdoba N5");
        Result result = new Result(existing, updatedTrainee);
        return result;
    }

    private record Result(Trainee existing, Trainee updatedTrainee) {
    }

    @Test
    public void update_shouldNotThrowExceptionWhenTraineeEmpty() {
        // Arrange
        Integer traineeId = 299;
        Trainee updated = new Trainee();

        // Assert
        assertDoesNotThrow(() -> {
            traineeDao.update(updated, traineeId);
        });
    }

    @Test
    public void delete_shouldDeleteTraineeSuccessfully() {
        // Arrange
        Trainee trainee = getTrainee();

        // Act
        traineeDao.delete(trainee.getId());

        // Assert - verify by username since findById was removed
        Optional<Trainee> result = traineeDao.findByUsername(trainee.getUsername());
        assertTrue(result.isEmpty());
    }

    @Test
    public void findByUsername_shouldReturnExistingTrainee() {
        // Arrange
        Trainee trainee = getTrainee();

        // Act
        Optional<Trainee> foundTrainee = traineeDao.findByUsername(trainee.getUsername());

        // Assert
        assertFalse(foundTrainee.isEmpty());
        assertEquals("john.smith", foundTrainee.get().getUsername());
        assertEquals("password123", foundTrainee.get().getPassword());
    }

    @Test
    public void findByUsername_shouldReturnEmptyWhenTraineeNotFound() {
        // Arrange
        String traineeUsername = "Dustin Morno";

        // Act
        Optional<Trainee> foundTrainee = traineeDao.findByUsername(traineeUsername);

        // Assert
        assertTrue(foundTrainee.isEmpty());
    }

    @Test
    public void deleteByUsername_shouldSuccessfullyDeleteExistingTrainee() {
        // Arrange
        Trainee trainee = getTrainee();

        // Act
        traineeDao.deleteByUsername(trainee.getUsername());

        Optional<Trainee> foundTrainee = traineeDao.findByUsername(trainee.getUsername());

        // Assert
        assertTrue(foundTrainee.isEmpty());
    }

    @Test
    public void deleteByUsername_shouldThrowExceptionWhenTraineeNotFound() {
        // Arrange
        String nonExistentUsername = "nonexistent.user";

        // Act & Assert
        assertThrows(EntityNotFoundException.class, () -> {
            traineeDao.deleteByUsername(nonExistentUsername);
        });
    }

    @Test
    public void deleteByUsername_shouldCascadeDeleteTrainings() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer = getTrainer();
        Training training = getTraining();

        // Set up the training-trainee relationship (cascade is on Trainee side)
        trainee.addTraining(training);
        training.setTrainee(trainee);
        training.setTrainer(trainer);

        // Verify training exists before delete
        List<Training> trainingsBefore = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(), null, null, null, null);
        assertEquals(1, trainingsBefore.size());

        // Act
        traineeDao.deleteByUsername(trainee.getUsername());

        // Assert - trainee should be deleted
        Optional<Trainee> foundTrainee = traineeDao.findByUsername(trainee.getUsername());
        assertTrue(foundTrainee.isEmpty());

        // Assert - training should be cascade deleted
        List<Training> trainingsAfter = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(), null, null, null, null);
        assertEquals(0, trainingsAfter.size());
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_returnListOfTrainings() {
        // Arrange
        Trainee trainee = getTrainee();

        Trainer trainer = getTrainer();

        Training training = getTraining();

        trainer.addTrainee(trainee);
        trainer.addTraining(training);

        // Act
        List<Training> result = traineeDao.findTrainingsByUsernameAndCriteria(
                "Joel.Miller",
                null,
                null,
                null,
                null
        );

        // Assert
        assertNotNull(result);
    }

    private Training getTraining() {
        Training training = new Training();
        training.setName("Morning Cardio Blast");
        training.setType(trainingTypeDao.findById(3).get());
        training.setDate(LocalDate.of(2026, 9, 15));
        training.setDuration(1);
        trainingDao.create(training);
        return training;
    }

    private Trainer getTrainer() {
        Trainer trainer = new Trainer();
        trainer.setFirstName("Joel");
        trainer.setLastName("Miller");
        trainer.setUsername("Joel.Miller");
        trainer.setPassword("newPassword");
        trainer.setActive(true);
        trainer.setSpecialization(trainingTypeDao.findById(3).get());
        trainerDao.create(trainer);
        return trainer;
    }

    private Trainer createTrainer(String firstName, String lastName, String username) {
        Trainer trainer = new Trainer();
        trainer.setFirstName(firstName);
        trainer.setLastName(lastName);
        trainer.setUsername(username);
        trainer.setPassword("password");
        trainer.setActive(true);
        trainer.setSpecialization(trainingTypeDao.findById(3).get());
        trainerDao.create(trainer);
        return trainer;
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
        traineeDao.create(trainee);
        return trainee;
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldFilterByFromDate() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer = createTrainer("Test", "Trainer", "test.trainer.fromdate");
        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));
        Training training3 = getTraining(LocalDate.of(2026, 12, 31));

        trainee.addTraining(training1);
        trainee.addTraining(training2);
        trainee.addTraining(training3);
        training1.setTrainee(trainee);
        training1.setTrainer(trainer);
        training2.setTrainee(trainee);
        training2.setTrainer(trainer);
        training3.setTrainee(trainee);
        training3.setTrainer(trainer);

        // Act - filter from June 1, 2026
        List<Training> result = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(),
                LocalDate.of(2026, 6, 1),
                null,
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
        Trainee trainee = getTrainee();
        Trainer trainer = createTrainer("Test", "Trainer", "test.trainer.todate");
        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));
        Training training3 = getTraining(LocalDate.of(2026, 12, 31));

        trainee.addTraining(training1);
        trainee.addTraining(training2);
        trainee.addTraining(training3);
        training1.setTrainee(trainee);
        training1.setTrainer(trainer);
        training2.setTrainee(trainee);
        training2.setTrainer(trainer);
        training3.setTrainee(trainee);
        training3.setTrainer(trainer);

        // Act - filter to June 30, 2026
        List<Training> result = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(),
                null,
                LocalDate.of(2026, 6, 30),
                null,
                null
        );

        // Assert - should only return training1 and training2
        assertEquals(2, result.size());
        assertTrue(result.stream().allMatch(t -> t.getDate().isBefore(LocalDate.of(2026, 7, 1)) || t.getDate().isEqual(LocalDate.of(2026, 6, 30))));
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldFilterByTrainerName() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer1 = createTrainer("Jane", "Doe", "jane.doe.trainee");
        Trainer trainer2 = createTrainer("Bob", "Smith", "bob.smith.trainee");

        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));

        trainee.addTraining(training1);
        trainee.addTraining(training2);
        training1.setTrainee(trainee);
        training1.setTrainer(trainer1);
        training2.setTrainee(trainee);
        training2.setTrainer(trainer2);

        // Act - filter by trainer name "Jane Doe"
        List<Training> result = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(),
                null,
                null,
                "Jane Doe",
                null
        );

        // Assert - should only return training1 (with Jane Doe)
        assertEquals(1, result.size());
        assertEquals("jane.doe.trainee", result.get(0).getTrainer().getUsername());
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldFilterByTrainingTypeName() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer = createTrainer("Test", "Trainer", "test.trainer.typename");

        TrainingType type1 = trainingTypeDao.findById(1).get(); // Functional Training
        TrainingType type2 = trainingTypeDao.findById(2).get(); // Mobility Training

        Training training1 = getTraining(LocalDate.of(2026, 1, 1));
        training1.setType(type1);
        Training training2 = getTraining(LocalDate.of(2026, 6, 15));
        training2.setType(type2);

        trainee.addTraining(training1);
        trainee.addTraining(training2);
        training1.setTrainee(trainee);
        training1.setTrainer(trainer);
        training2.setTrainee(trainee);
        training2.setTrainer(trainer);

        // Act - filter by training type "Functional Training"
        List<Training> result = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(),
                null,
                null,
                null,
                "Functional Training"
        );

        // Assert - should only return training1
        assertEquals(1, result.size());
        assertEquals("Functional Training", result.get(0).getType().getTrainingTypeName());
    }

    @Test
    public void findTrainingsByUsernameAndCriteria_shouldReturnEmpty_whenNoMatch() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer = createTrainer("Test", "Trainer", "test.trainer.nomatch");
        Training training = getTraining(LocalDate.of(2026, 1, 1));

        trainee.addTraining(training);
        training.setTrainee(trainee);
        training.setTrainer(trainer);

        // Act - filter by future date that won't match
        List<Training> result = traineeDao.findTrainingsByUsernameAndCriteria(
                trainee.getUsername(),
                LocalDate.of(2030, 1, 1),
                null,
                null,
                null
        );

        // Assert
        assertTrue(result.isEmpty());
    }

    @Test
    public void updateTrainers_shouldUpdateTraineeTrainers() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer1 = createTrainer("Trainer", "One", "trainer.one.update");
        Trainer trainer2 = createTrainer("Trainer", "Two", "trainer.two.update");
        Trainer trainer3 = createTrainer("Trainer", "Three", "trainer.three.update");

        // Initially assign trainer1
        trainee.addTrainer(trainer1);

        // Act - update to trainer2 and trainer3
        traineeDao.updateTrainers(trainee.getUsername(), List.of("trainer.two.update", "trainer.three.update"));

        // Assert - trainee should now have trainer2 and trainer3
        Optional<Trainee> updated = traineeDao.findByUsername(trainee.getUsername());
        assertTrue(updated.isPresent());
        assertEquals(2, updated.get().getTrainers().size());
        assertTrue(updated.get().getTrainers().stream().anyMatch(t -> t.getUsername().equals("trainer.two.update")));
        assertTrue(updated.get().getTrainers().stream().anyMatch(t -> t.getUsername().equals("trainer.three.update")));
        assertFalse(updated.get().getTrainers().stream().anyMatch(t -> t.getUsername().equals("trainer.one.update")));
    }

    @Test
    public void updateTrainers_shouldThrowException_whenTraineeNotFound() {
        // Act & Assert
        assertThrows(EntityNotFoundException.class, () -> {
            traineeDao.updateTrainers("nonexistent", List.of("trainer.one"));
        });
    }

    @Test
    public void updateTrainers_shouldThrowException_whenTrainerNotFound() {
        // Arrange
        Trainee trainee = getTrainee();

        // Act & Assert
        assertThrows(EntityNotFoundException.class, () -> {
            traineeDao.updateTrainers(trainee.getUsername(), List.of("nonexistent.trainer"));
        });
    }

    @Test
    public void existsByUsername_shouldReturnTrue_whenTraineeExists() {
        // Arrange
        Trainee trainee = getTrainee();

        // Act
        boolean exists = traineeDao.existsByUsername(trainee.getUsername());

        // Assert
        assertTrue(exists);
    }

    @Test
    public void existsByUsername_shouldReturnFalse_whenTraineeNotExists() {
        // Act
        boolean exists = traineeDao.existsByUsername("nonexistent");

        // Assert
        assertFalse(exists);
    }

    @Test
    public void findUsernamesStartingWith_shouldReturnMatchingUsernames() {
        // Arrange
        Trainee trainee1 = getTrainee(); // john.smith
        Trainee trainee2 = new Trainee();
        trainee2.setFirstName("Jane");
        trainee2.setLastName("Smith");
        trainee2.setUsername("jane.smith");
        trainee2.setPassword("password");
        trainee2.setActive(true);
        trainee2.setDateOfBirth(LocalDate.of(1990, 1, 1));
        trainee2.setAddress("Address");
        traineeDao.create(trainee2);

        Trainee trainee3 = new Trainee();
        trainee3.setFirstName("Bob");
        trainee3.setLastName("Jones");
        trainee3.setUsername("bob.jones");
        trainee3.setPassword("password");
        trainee3.setActive(true);
        trainee3.setDateOfBirth(LocalDate.of(1990, 1, 1));
        trainee3.setAddress("Address");
        traineeDao.create(trainee3);

        // Act
        List<String> result = traineeDao.findUsernamesStartingWith("j");

        // Assert
        assertEquals(2, result.size());
        assertTrue(result.contains("john.smith"));
        assertTrue(result.contains("jane.smith"));
    }

    @Test
    public void findUsernamesStartingWith_shouldReturnEmpty_whenNoMatch() {
        // Act
        List<String> result = traineeDao.findUsernamesStartingWith("xyz");

        // Assert
        assertTrue(result.isEmpty());
    }

    private Training getTraining(LocalDate date) {
        Training training = new Training();
        training.setName("Training " + date);
        training.setType(trainingTypeDao.findById(3).get());
        training.setDate(date);
        training.setDuration(60);
        trainingDao.create(training);
        return training;
    }
}