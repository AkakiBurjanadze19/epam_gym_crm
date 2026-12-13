package com.epam_final_project.health;

import com.epam_final_project.dao.TrainingTypeDao;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@TestPropertySource(locations = "classpath:application.properties")
@Sql(scripts = {"/schema.sql", "/data.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Import(DatabaseHealthIndicator.class)
@Transactional
public class DatabaseHealthIndicatorTest {

    @Autowired
    private DatabaseHealthIndicator databaseHealthIndicator;

    @PersistenceContext
    private EntityManager em;

    @Test
    public void health_shouldReturnUp_whenDatabaseConnected() {
        // Act
        Health health = databaseHealthIndicator.health();

        // Assert
        assertEquals(Health.up().build().getStatus(), health.getStatus());
        assertEquals("H2/PostgreSQL", health.getDetails().get("database"));
        assertEquals("OK", health.getDetails().get("connection"));
        assertNotNull(health.getDetails().get("trainees"));
        assertNotNull(health.getDetails().get("trainers"));
        assertNotNull(health.getDetails().get("trainings"));
        assertNotNull(health.getDetails().get("trainingTypes"));
        assertNotNull(health.getDetails().get("users"));
    }

    @Test
    public void health_shouldReturnUpWithCounts_whenDataExists() {
        // Act
        Health health = databaseHealthIndicator.health();

        // Assert
        assertEquals(Health.up().build().getStatus(), health.getStatus());
        // Counts should be non-negative numbers
        assertTrue((Long) health.getDetails().get("trainees") >= 0);
        assertTrue((Long) health.getDetails().get("trainers") >= 0);
        assertTrue((Long) health.getDetails().get("trainings") >= 0);
        assertTrue((Long) health.getDetails().get("trainingTypes") >= 0);
        assertTrue((Long) health.getDetails().get("users") >= 0);
    }
}