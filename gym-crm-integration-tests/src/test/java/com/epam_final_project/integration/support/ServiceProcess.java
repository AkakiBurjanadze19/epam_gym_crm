package com.epam_final_project.integration.support;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;

/**
 * One microservice running as its own JVM, started from its executable jar exactly as in production
 * ({@code java -jar}), with its configuration passed as environment variables and command-line properties.
 * Its output goes to {@code target/service-logs/<name>.log} (appended on a restart).
 */
public final class ServiceProcess {

    private static final Duration STARTUP_TIMEOUT = Duration.ofMinutes(3);
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    private final String name;
    private final Path jar;
    private final int port;
    private final Map<String, String> environment;
    private final List<String> arguments;
    private final String jvmMemory;
    private final Path logFile;
    private Process process;

    public ServiceProcess(String name, Path jar, int port, String jvmMemory, Map<String, String> environment,
                          List<String> arguments, Path logDirectory) {
        this.name = name;
        this.jar = jar;
        this.port = port;
        this.jvmMemory = jvmMemory;
        this.environment = environment;
        this.arguments = arguments;
        this.logFile = logDirectory.resolve(name + ".log");
    }

    public synchronized void start() {
        if (isRunning()) {
            return;
        }
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException(jar + " is missing: build with 'mvn verify' from the repository root "
                    + "(or -pl gym-crm-integration-tests -am), which packages the services first");
        }
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx" + jvmMemory, "-XX:TieredStopAtLevel=1", "-jar", jar.toString(),
                "--server.port=" + port));
        command.addAll(arguments);
        ProcessBuilder builder = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile.toFile()));
        builder.environment().putAll(environment);
        try {
            Files.createDirectories(logFile.getParent());
            process = builder.start();
        } catch (IOException e) {
            throw new UncheckedIOException("Can't start " + name, e);
        }
    }

    /** Blocks until {@code /actuator/health} answers UP (fails early if the JVM exits). */
    public void awaitHealthy() {
        await(name + " to become healthy (log: " + logFile + ")")
                .atMost(STARTUP_TIMEOUT)
                .pollInterval(Duration.ofSeconds(1))
                .until(() -> {
                    if (!isRunning()) {
                        throw new IllegalStateException(name + " exited with code " + process.exitValue()
                                + ", see " + logFile);
                    }
                    return "UP".equals(healthStatus());
                });
    }

    /** The status of {@code /actuator/health}, or "DOWN" if the service doesn't answer. */
    public String healthStatus() {
        try {
            HttpResponse<String> response = HTTP.send(HttpRequest.newBuilder(URI.create(baseUrl() + "/actuator/health"))
                    .timeout(Duration.ofSeconds(3)).GET().build(), HttpResponse.BodyHandlers.ofString());
            return response.body().contains("\"status\":\"UP\"") ? "UP" : "DOWN";
        } catch (IOException e) {
            return "DOWN";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "DOWN";
        }
    }

    /** Graceful stop (SIGTERM: the service deregisters from Eureka and finishes its work), forced after 30 s. */
    public synchronized void stop() {
        if (process == null) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
        process = null;
    }

    /** For the JVM shutdown hook: no waiting. */
    public synchronized void kill() {
        if (process != null) {
            process.destroyForcibly();
        }
    }

    public synchronized boolean isRunning() {
        return process != null && process.isAlive();
    }

    public String baseUrl() {
        return "http://localhost:" + port;
    }

    public String name() {
        return name;
    }

    /** The lines of the service's log that contain every one of the given fragments. */
    public List<String> logLinesContaining(String... fragments) {
        try {
            if (!Files.exists(logFile)) {
                return List.of();
            }
            // decoded leniently: a log may end in the middle of a line that is still being written
            return new String(Files.readAllBytes(logFile), StandardCharsets.UTF_8).lines()
                    .filter(line -> {
                        for (String fragment : fragments) {
                            if (!line.contains(fragment)) {
                                return false;
                            }
                        }
                        return true;
                    })
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public File logFile() {
        return logFile.toFile();
    }
}
