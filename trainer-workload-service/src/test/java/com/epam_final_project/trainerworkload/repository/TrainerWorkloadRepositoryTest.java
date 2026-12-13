package com.epam_final_project.trainerworkload.repository;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.trainerworkload.config.ServiceUserDetailsService;
import com.epam_final_project.trainerworkload.model.TrainerWorkload;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(TrainerWorkloadRepositoryTestConfig.class)
class TrainerWorkloadRepositoryTest {

    @PersistenceContext
    private EntityManager em;

    @Autowired
    private TrainerWorkloadRepository trainerWorkloadRepository;

    @BeforeEach
    void setUp() {
        em.createQuery("DELETE FROM TrainerWorkload").executeUpdate();
    }

    private TrainerWorkload persist(Long trainingId, int duration, boolean deleted) {
        TrainerWorkload workload = TrainerWorkload.builder()
                .trainingId(trainingId)
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(duration)
                .deleted(deleted)
                .build();
        em.persist(workload);
        em.flush();
        return workload;
    }

    @Test
    void severalTrainingsOnSameDay_shouldAllCountInSummary() {
        persist(1L, 60, false);
        persist(2L, 45, false);
        persist(null, 15, false);

        List<MonthlySummaryProjection> result = trainerWorkloadRepository.findMonthlySummaryByUsernameAndYear(
                "jane.trainer", 2024);

        assertEquals(1, result.size());
        assertEquals(120, result.get(0).getTrainingSummaryDuration().intValue());
    }

    @Test
    void deletedRows_shouldNotCountInAnySummary() {
        persist(1L, 60, false);
        persist(2L, 45, true);

        assertEquals(60, trainerWorkloadRepository.findMonthlySummaryByUsernameAndYear("jane.trainer", 2024)
                .get(0).getTrainingSummaryDuration());
        assertEquals(60, trainerWorkloadRepository.findAllMonthlySummariesByUsername("jane.trainer")
                .get(0).getTrainingSummaryDuration());
    }

    @Test
    void findByTrainingId_shouldReturnTheTrainingsRow_deletedOrNot() {
        persist(1L, 60, false);
        persist(2L, 45, true);

        assertFalse(trainerWorkloadRepository.findByTrainingId(1L).orElseThrow().isDeleted());
        assertTrue(trainerWorkloadRepository.findByTrainingId(2L).orElseThrow().isDeleted());
        assertTrue(trainerWorkloadRepository.findByTrainingId(3L).isEmpty());
    }

    @Test
    void findOldestLegacyMatch_shouldMatchByDuration() {
        persist(null, 60, false);
        TrainerWorkload match = persist(null, 45, false);

        Optional<TrainerWorkload> result = trainerWorkloadRepository
                .findOldestLegacyMatch("jane.trainer", LocalDate.of(2024, 1, 15), 45);

        assertTrue(result.isPresent());
        assertEquals(match.getId(), result.get().getId());
    }

    @Test
    void findOldestLegacyMatch_shouldReturnTheOldest() {
        TrainerWorkload oldest = persist(null, 60, false);
        persist(null, 60, false);

        assertEquals(oldest.getId(), trainerWorkloadRepository
                .findOldestLegacyMatch("jane.trainer", LocalDate.of(2024, 1, 15), 60).orElseThrow().getId());
    }

    @Test
    void findOldestLegacyMatch_shouldIgnoreTrainingsWithIdAndDeletedRows() {
        persist(1L, 60, false);
        persist(null, 60, true);

        assertTrue(trainerWorkloadRepository
                .findOldestLegacyMatch("jane.trainer", LocalDate.of(2024, 1, 15), 60).isEmpty());
    }

    @Test
    void uniqueKey_shouldRejectSecondRowForSameTraining_evenIfDeleted() {
        persist(1L, 60, false);

        assertThrows(Exception.class, () -> persist(1L, 60, true));
    }

    @Test
    void uniqueKey_shouldAllowSeveralRowsWithoutTrainingId() {
        persist(null, 60, false);
        persist(null, 60, false);

        assertEquals(2, trainerWorkloadRepository.findByTrainerUsername("jane.trainer").size());
    }

    @Test
    void findLatestByTrainerUsername_shouldReturnTheMostRecentlyChangedRow() throws InterruptedException {
        TrainerWorkload first = persist(1L, 60, false);
        persist(2L, 45, false);
        Thread.sleep(5);
        first.setDeleted(true);
        first.setTrainerLastName("Renamed");
        em.flush();

        TrainerWorkload latest = trainerWorkloadRepository.findLatestByTrainerUsername("jane.trainer").orElseThrow();

        assertEquals(first.getId(), latest.getId());
        assertEquals("Renamed", latest.getTrainerLastName());
    }

    @Test
    void findMonthlySummaryByUsernameAndYear_shouldReturnAggregatedData() {
        TrainerWorkload workload1 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 10))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(workload1);

        TrainerWorkload workload2 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 20))
                .trainingDuration(45)
                .deleted(false)
                .build();
        em.persist(workload2);

        TrainerWorkload workload3 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 2, 5))
                .trainingDuration(90)
                .deleted(false)
                .build();
        em.persist(workload3);
        em.flush();

        List<MonthlySummaryProjection> result = trainerWorkloadRepository.findMonthlySummaryByUsernameAndYear("jane.trainer", 2024);

        assertEquals(2, result.size());
        assertEquals(1, result.get(0).getMonth());
        assertEquals(105, result.get(0).getTrainingSummaryDuration());
        assertEquals(2, result.get(1).getMonth());
        assertEquals(90, result.get(1).getTrainingSummaryDuration());
    }

    @Test
    void findMonthlySummaryByUsernameAndYear_shouldSkipDeletedRows() {
        TrainerWorkload addWorkload = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(addWorkload);

        TrainerWorkload deleteWorkload = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(true)
                .build();
        em.persist(deleteWorkload);
        em.flush();

        List<MonthlySummaryProjection> result = trainerWorkloadRepository.findMonthlySummaryByUsernameAndYear("jane.trainer", 2024);

        assertEquals(1, result.size());
        assertEquals(1, result.get(0).getMonth());
        assertEquals(60, result.get(0).getTrainingSummaryDuration());
    }

    @Test
    void findYearsByUsername_shouldReturnDistinctYears() {
        TrainerWorkload workload1 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2023, 6, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(workload1);

        TrainerWorkload workload2 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(workload2);

        TrainerWorkload workload3 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 3, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(workload3);
        em.flush();

        List<Integer> years = trainerWorkloadRepository.findYearsByUsername("jane.trainer");

        assertEquals(2, years.size());
        assertEquals(2023, years.get(0));
        assertEquals(2024, years.get(1));
    }

    @Test
    void findYearsByUsername_shouldSkipDeletedRows() {
        TrainerWorkload addWorkload = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(addWorkload);

        TrainerWorkload deleteWorkload = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 2, 15))
                .trainingDuration(60)
                .deleted(true)
                .build();
        em.persist(deleteWorkload);
        em.flush();

        List<Integer> years = trainerWorkloadRepository.findYearsByUsername("jane.trainer");

        assertEquals(1, years.size());
        assertEquals(2024, years.get(0));
    }

    @Test
    void findByTrainerUsername_shouldReturnAllRecordsForTrainer() {
        TrainerWorkload workload1 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();
        em.persist(workload1);

        TrainerWorkload workload2 = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 2, 15))
                .trainingDuration(60)
                .deleted(true)
                .build();
        em.persist(workload2);
        em.flush();

        List<TrainerWorkload> result = trainerWorkloadRepository.findByTrainerUsername("jane.trainer");

        assertEquals(2, result.size());
    }

    @Test
    void findByTrainerUsername_shouldReturnEmpty_whenNoRecords() {
        List<TrainerWorkload> result = trainerWorkloadRepository.findByTrainerUsername("nonexistent.trainer");

        assertTrue(result.isEmpty());
    }

    @Test
    void save_shouldSetCreatedAtAutomatically() {
        TrainerWorkload workload = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();

        em.persist(workload);
        em.flush();

        assertNotNull(workload.getCreatedAt());
        assertEquals(workload.getCreatedAt(), workload.getUpdatedAt());
        assertTrue(workload.getCreatedAt().isAfter(LocalDateTime.now().minusSeconds(10)));
    }

    @Test
    void save_shouldPersistAllFields() {
        TrainerWorkload workload = TrainerWorkload.builder()
                .trainerUsername("jane.trainer")
                .trainerFirstName("Jane")
                .trainerLastName("Trainer")
                .isActive(true)
                .trainingDate(LocalDate.of(2024, 1, 15))
                .trainingDuration(60)
                .deleted(false)
                .build();

        em.persist(workload);
        em.flush();

        TrainerWorkload found = em.find(TrainerWorkload.class, workload.getId());
        assertNotNull(found);
        assertEquals("jane.trainer", found.getTrainerUsername());
        assertEquals("Jane", found.getTrainerFirstName());
        assertEquals("Trainer", found.getTrainerLastName());
        assertTrue(found.getIsActive());
        assertEquals(LocalDate.of(2024, 1, 15), found.getTrainingDate());
        assertEquals(60, found.getTrainingDuration());
        assertFalse(found.isDeleted());
    }
}

@org.springframework.boot.test.context.TestConfiguration
class TrainerWorkloadRepositoryTestConfig {

    @org.springframework.context.annotation.Bean
    public JwtService jwtService() {
        return new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L,
                604800000L
        );
    }

    @org.springframework.context.annotation.Bean
    public org.springframework.security.crypto.password.PasswordEncoder passwordEncoder() {
        return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
    }

    @org.springframework.context.annotation.Bean
    public org.springframework.security.core.userdetails.UserDetailsService userDetailsService(
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {
        return new ServiceUserDetailsService(passwordEncoder);
    }
}