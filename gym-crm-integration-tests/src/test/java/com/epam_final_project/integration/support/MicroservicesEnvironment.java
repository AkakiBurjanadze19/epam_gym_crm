package com.epam_final_project.integration.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The system under test, started once per test run: PostgreSQL, MongoDB and an authenticated ActiveMQ broker in
 * Docker (Testcontainers, the images of docker-compose.yml), then the Eureka server, the trainer workload service
 * and the main app as separate JVMs from their executable jars. The services are configured like the Compose
 * stack (the main app runs with the {@code dev} profile on PostgreSQL); only the ports are random and the
 * discovery intervals short, so a restarted service is found again within seconds.
 */
public final class MicroservicesEnvironment {

    public static final String JWT_SECRET = "integration-test-jwt-secret-at-least-32-characters";
    public static final String EUREKA_USERNAME = "eureka";
    public static final String EUREKA_PASSWORD = "eurekaItPassword";
    public static final String BROKER_USERNAME = "gymcrm";
    public static final String BROKER_PASSWORD = "brokerItPassword1";
    public static final String WORKLOAD_QUEUE = "trainer.workload.queue";
    public static final String DEAD_LETTER_QUEUE = "trainer.workload.dlq";
    public static final String MONGO_DATABASE = "trainer_workload";

    private static MicroservicesEnvironment instance;

    private final PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("gymcrm").withUsername("gymcrm_user").withPassword("gymcrm_pass");
    private final MongoDBContainer mongo = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));
    private final GenericContainer<?> activemq = new GenericContainer<>(DockerImageName.parse("apache/activemq-classic:6.1.3"))
            .withEnv("ACTIVEMQ_CONNECTION_USER", BROKER_USERNAME)
            .withEnv("ACTIVEMQ_CONNECTION_PASSWORD", BROKER_PASSWORD)
            .withExposedPorts(61616)
            .waitingFor(Wait.forLogMessage(".*Apache ActiveMQ .* started.*", 1)
                    .withStartupTimeout(Duration.ofMinutes(2)));

    private final Path servicesDir = Path.of(System.getProperty("services.dir", "target/services"));
    private final Path logsDir = Path.of(System.getProperty("services.logs.dir", "target/service-logs"));

    private ServiceProcess eurekaServer;
    private ServiceProcess workloadService;
    private ServiceProcess mainApp;

    private MicroservicesEnvironment() {
    }

    /** Starts everything on the first call; later calls return the running environment. */
    public static synchronized MicroservicesEnvironment start() {
        if (instance == null) {
            MicroservicesEnvironment environment = new MicroservicesEnvironment();
            Runtime.getRuntime().addShutdownHook(new Thread(environment::kill, "stop-microservices"));
            environment.startAll();
            instance = environment;
        }
        return instance;
    }

    public static synchronized void stop() {
        if (instance != null) {
            instance.stopAll();
            instance = null;
        }
    }

    private void startAll() {
        CompletableFuture.allOf(
                CompletableFuture.runAsync(postgres::start),
                CompletableFuture.runAsync(mongo::start),
                CompletableFuture.runAsync(activemq::start)).join();

        int eurekaPort = freePort();
        String eurekaUrl = "http://%s:%s@localhost:%d/eureka/".formatted(EUREKA_USERNAME, EUREKA_PASSWORD, eurekaPort);
        // Eureka: the read-write response cache only, so registrations and cancellations are visible at once
        eurekaServer = new ServiceProcess("gym-crm-eureka-server", servicesDir.resolve("gym-crm-eureka-server.jar"),
                eurekaPort, "256m",
                Map.of("EUREKA_USERNAME", EUREKA_USERNAME, "EUREKA_PASSWORD", EUREKA_PASSWORD),
                List.of("--eureka.server.use-read-only-response-cache=false",
                        "--logging.level.com.netflix=INFO"),
                logsDir);
        eurekaServer.start();
        eurekaServer.awaitHealthy();

        List<String> discovery = List.of(
                "--eureka.instance.ip-address=127.0.0.1",
                "--eureka.instance.prefer-ip-address=true",
                "--eureka.instance.lease-renewal-interval-in-seconds=2",
                "--eureka.instance.lease-expiration-duration-in-seconds=6",
                "--eureka.client.registry-fetch-interval-seconds=2",
                "--eureka.client.initial-instance-info-replication-interval-seconds=1",
                "--spring.cloud.loadbalancer.cache.ttl=2s");
        String brokerUrl = "tcp://%s:%d".formatted(activemq.getHost(), activemq.getMappedPort(61616));

        workloadService = new ServiceProcess("trainer-workload-service",
                servicesDir.resolve("trainer-workload-service.jar"), freePort(), "384m",
                Map.of("MONGODB_URI", mongo.getReplicaSetUrl(MONGO_DATABASE),
                        "ACTIVEMQ_BROKER_URL", brokerUrl,
                        "ACTIVEMQ_USERNAME", BROKER_USERNAME,
                        "ACTIVEMQ_PASSWORD", BROKER_PASSWORD,
                        "EUREKA_URL", eurekaUrl,
                        "JWT_SECRET", JWT_SECRET,
                        "APP_JWT_SERVICE_PASSWORD", "integration-test-service-password"),
                discovery, logsDir);

        mainApp = new ServiceProcess("gym-crm-main", servicesDir.resolve("gym-crm-main.jar"), freePort(), "512m",
                Map.of("SPRING_PROFILES_ACTIVE", "dev",
                        "DB_URL", postgres.getJdbcUrl(),
                        "DB_USERNAME", postgres.getUsername(),
                        "DB_PASSWORD", postgres.getPassword(),
                        "ACTIVEMQ_BROKER_URL", brokerUrl + "?connectionTimeout=3000",
                        "ACTIVEMQ_USERNAME", BROKER_USERNAME,
                        "ACTIVEMQ_PASSWORD", BROKER_PASSWORD,
                        "EUREKA_URL", eurekaUrl,
                        "JWT_SECRET", JWT_SECRET),
                discovery, logsDir);

        workloadService.start();
        mainApp.start();
        workloadService.awaitHealthy();
        mainApp.awaitHealthy();
    }

    private void stopAll() {
        for (ServiceProcess service : new ServiceProcess[]{mainApp, workloadService, eurekaServer}) {
            if (service != null) {
                service.stop();
            }
        }
        activemq.stop();
        mongo.stop();
        postgres.stop();
    }

    private void kill() {
        for (ServiceProcess service : new ServiceProcess[]{mainApp, workloadService, eurekaServer}) {
            if (service != null) {
                service.kill();
            }
        }
    }

    public ServiceProcess eurekaServer() {
        return eurekaServer;
    }

    public ServiceProcess workloadService() {
        return workloadService;
    }

    public ServiceProcess mainApp() {
        return mainApp;
    }

    public ServiceProcess service(String name) {
        return switch (name) {
            case "gym-crm-eureka-server" -> eurekaServer;
            case "trainer-workload-service" -> workloadService;
            case "gym-crm-main" -> mainApp;
            default -> throw new IllegalArgumentException("Unknown service: " + name);
        };
    }

    public String eurekaUrl() {
        return eurekaServer.baseUrl();
    }

    public String brokerUrl() {
        return "tcp://%s:%d".formatted(activemq.getHost(), activemq.getMappedPort(61616));
    }

    public String postgresJdbcUrl() {
        return postgres.getJdbcUrl();
    }

    public String postgresUsername() {
        return postgres.getUsername();
    }

    public String postgresPassword() {
        return postgres.getPassword();
    }

    public String mongoUri() {
        return mongo.getReplicaSetUrl(MONGO_DATABASE);
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
