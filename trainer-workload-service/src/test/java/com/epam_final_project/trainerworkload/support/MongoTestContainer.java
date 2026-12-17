package com.epam_final_project.trainerworkload.support;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

/**
 * One real MongoDB (Docker, same major version as Compose) for the whole test JVM, started on first use and removed
 * by Testcontainers when the JVM exits. Each Spring context gets a database of its own, so cached contexts never
 * see each other's documents.
 */
public final class MongoTestContainer {

    public static final String IMAGE = "mongo:8.0";

    private static final MongoDBContainer CONTAINER = new MongoDBContainer(DockerImageName.parse(IMAGE));

    private MongoTestContainer() {
    }

    /** Connection string to {@code database} on the shared container. */
    public static synchronized String uri(String database) {
        if (!CONTAINER.isRunning()) {
            CONTAINER.start();
        }
        return CONTAINER.getReplicaSetUrl(database);
    }

    public static String uniqueDatabase() {
        return "workload_" + UUID.randomUUID().toString().replace("-", "");
    }

    /** Points a Spring context at the shared container, in a new database. Use via {@link WithMongoContainer}. */
    public static class Initializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            TestPropertyValues.of("spring.data.mongodb.uri=" + uri(uniqueDatabase())).applyTo(context);
        }
    }
}
