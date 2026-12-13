package com.epam_final_project.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BusinessMetricsTest {

    private MeterRegistry meterRegistry;
    private BusinessMetrics businessMetrics;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        businessMetrics = new BusinessMetrics(meterRegistry);
    }

    @Test
    void constructor_shouldInitializeMetrics() {
        // Assert - verify gauges are registered
        assertNotNull(meterRegistry.get("gym.active.trainees").gauge());
        assertNotNull(meterRegistry.get("gym.active.trainers").gauge());
    }

    @Test
    void incrementTraineeRegistrations_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementTraineeRegistrations();

        // Assert
        assertEquals(1, meterRegistry.get("gym.trainee.registrations").counter().count());
    }

    @Test
    void incrementTrainerRegistrations_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementTrainerRegistrations();

        // Assert
        assertEquals(1, meterRegistry.get("gym.trainer.registrations").counter().count());
    }

    @Test
    void incrementTrainingCreations_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementTrainingCreations();

        // Assert
        assertEquals(1, meterRegistry.get("gym.training.creations").counter().count());
    }

    @Test
    void incrementAuthSuccess_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementAuthSuccess();

        // Assert
        assertEquals(1, meterRegistry.get("gym.auth.success").counter().count());
    }

    @Test
    void incrementAuthFailure_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementAuthFailure();

        // Assert
        assertEquals(1, meterRegistry.get("gym.auth.failure").counter().count());
    }

    @Test
    void setActiveTrainees_shouldUpdateGauge() {
        // Act
        businessMetrics.setActiveTrainees(10);

        // Assert
        assertEquals(10, meterRegistry.get("gym.active.trainees").gauge().value());
    }

    @Test
    void setActiveTrainers_shouldUpdateGauge() {
        // Act
        businessMetrics.setActiveTrainers(5);

        // Assert
        assertEquals(5, meterRegistry.get("gym.active.trainers").gauge().value());
    }

    @Test
    void incrementWorkloadOutboxSent_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementWorkloadOutboxSent();

        // Assert
        assertEquals(1, meterRegistry.get("gym.workload.outbox.sent").counter().count());
    }

    @Test
    void incrementWorkloadOutboxFailed_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementWorkloadOutboxFailed();

        // Assert
        assertEquals(1, meterRegistry.get("gym.workload.outbox.failed").counter().count());
    }

    @Test
    void incrementWorkloadOutboxFallback_shouldIncrementCounter() {
        // Act
        businessMetrics.incrementWorkloadOutboxFallback();

        // Assert
        assertEquals(1, meterRegistry.get("gym.workload.outbox.fallback").counter().count());
    }

    @Test
    void updateOutboxPendingCount_shouldUpdateGauge() {
        // Act
        businessMetrics.updateOutboxPendingCount(42);

        // Assert
        assertEquals(42, meterRegistry.get("gym.workload.outbox.pending").gauge().value());
    }

    @Test
    void apiRequestLatency_shouldReturnTimer() {
        // Act
        var timer = businessMetrics.apiRequestLatency("test-endpoint");

        // Assert
        assertNotNull(timer);
    }

    @Test
    void dbQueryLatency_shouldReturnTimer() {
        // Act
        var timer = businessMetrics.dbQueryLatency("test-query");

        // Assert
        assertNotNull(timer);
    }
}