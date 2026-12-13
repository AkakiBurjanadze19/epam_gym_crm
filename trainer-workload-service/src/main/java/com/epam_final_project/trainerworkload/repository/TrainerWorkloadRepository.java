package com.epam_final_project.trainerworkload.repository;

import com.epam_final_project.trainerworkload.model.TrainerWorkload;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface TrainerWorkloadRepository extends JpaRepository<TrainerWorkload, Long> {

    List<TrainerWorkload> findByTrainerUsername(String trainerUsername);

    /** The row of a training (deleted or not); there is at most one per training ID. */
    Optional<TrainerWorkload> findByTrainingId(Long trainingId);

    /**
     * Legacy DELETE without a training ID: the oldest counted row of that trainer, day and duration that has no
     * training ID either, so it can never remove a training that is tracked by ID.
     */
    @Query("""
        SELECT tw FROM TrainerWorkload tw
        WHERE tw.trainingId IS NULL
          AND tw.deleted = false
          AND tw.trainerUsername = :username
          AND tw.trainingDate = :trainingDate
          AND tw.trainingDuration = :trainingDuration
        ORDER BY tw.createdAt ASC, tw.id ASC
        LIMIT 1
    """)
    Optional<TrainerWorkload> findOldestLegacyMatch(@Param("username") String username,
                                                    @Param("trainingDate") LocalDate trainingDate,
                                                    @Param("trainingDuration") Integer trainingDuration);

    @Query("""
        SELECT MONTH(tw.trainingDate) as month, SUM(tw.trainingDuration) as trainingSummaryDuration
        FROM TrainerWorkload tw
        WHERE tw.trainerUsername = :username
          AND YEAR(tw.trainingDate) = :year
          AND tw.deleted = false
        GROUP BY MONTH(tw.trainingDate)
        ORDER BY MONTH(tw.trainingDate)
    """)
    List<MonthlySummaryProjection> findMonthlySummaryByUsernameAndYear(@Param("username") String username, @Param("year") Integer year);

    @Query("""
        SELECT DISTINCT YEAR(tw.trainingDate)
        FROM TrainerWorkload tw
        WHERE tw.trainerUsername = :username
          AND tw.deleted = false
        ORDER BY YEAR(tw.trainingDate)
    """)
    List<Integer> findYearsByUsername(@Param("username") String username);

    @Query("""
        SELECT YEAR(tw.trainingDate) as year, MONTH(tw.trainingDate) as month, SUM(tw.trainingDuration) as trainingSummaryDuration
        FROM TrainerWorkload tw
        WHERE tw.trainerUsername = :username
          AND tw.deleted = false
        GROUP BY YEAR(tw.trainingDate), MONTH(tw.trainingDate)
        ORDER BY YEAR(tw.trainingDate), MONTH(tw.trainingDate)
    """)
    List<YearMonthSummaryProjection> findAllMonthlySummariesByUsername(@Param("username") String username);

    /** The trainer's most recently changed row, deleted or not: its names and status are the latest known. */
    @Query("SELECT tw FROM TrainerWorkload tw WHERE tw.trainerUsername = :username ORDER BY tw.updatedAt DESC, tw.id DESC LIMIT 1")
    Optional<TrainerWorkload> findLatestByTrainerUsername(@Param("username") String username);
}
