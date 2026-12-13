package com.epam_final_project.trainerworkload.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
// One row per training. With a training ID the row is unique per ID, and ADD and DELETE notifications for that
// training both work on it: ADD creates it, DELETE marks it deleted (or creates it already deleted when the DELETE
// arrives first). Concurrent notifications for one training therefore collide on the same unique index entry
// instead of passing each other. Rows without a training ID (legacy callers) are not constrained.
// Summaries count the rows that are not deleted.
@Table(name = "trainer_workloads", uniqueConstraints = {
        @UniqueConstraint(name = "uk_trainer_workloads_training_id", columnNames = {"training_id"})
})
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrainerWorkload {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "training_id")
    private Long trainingId;

    @Column(name = "trainer_username", nullable = false)
    private String trainerUsername;

    @Column(name = "trainer_first_name", nullable = false)
    private String trainerFirstName;

    @Column(name = "trainer_last_name", nullable = false)
    private String trainerLastName;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive;

    @Column(name = "training_date", nullable = false)
    private LocalDate trainingDate;

    @Column(name = "training_duration", nullable = false)
    private Integer trainingDuration;

    /** The training was deleted: the row no longer counts, and later notifications for it are no-ops. */
    @Column(name = "deleted", nullable = false)
    private boolean deleted;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Last notification that changed the row; the summary takes the trainer's name and status from the latest. */
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
