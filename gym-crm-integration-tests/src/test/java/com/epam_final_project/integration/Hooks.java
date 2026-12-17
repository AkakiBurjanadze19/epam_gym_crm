package com.epam_final_project.integration;

import com.epam_final_project.integration.support.MicroservicesEnvironment;
import com.epam_final_project.integration.support.ServiceProcess;
import io.cucumber.java.After;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import io.cucumber.java.BeforeAll;
import io.cucumber.java.Scenario;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** Starts the system once for the run, keeps every service up between scenarios, attaches logs on failure. */
public class Hooks {

    private static final int LOG_LINES_ON_FAILURE = 80;

    private final World world;

    public Hooks(World world) {
        this.world = world;
    }

    @BeforeAll
    public static void startMicroservices() {
        MicroservicesEnvironment.start();
    }

    @AfterAll
    public static void stopMicroservices() {
        MicroservicesEnvironment.stop();
    }

    /** A scenario that stopped the workload service and failed before restarting it must not break the next. */
    @Before
    public void workloadServiceIsRunning() {
        ServiceProcess workloadService = world.environment.workloadService();
        if (!workloadService.isRunning()) {
            workloadService.start();
            workloadService.awaitHealthy();
        }
    }

    @After
    public void attachLogsOnFailure(Scenario scenario) throws IOException {
        if (!scenario.isFailed()) {
            return;
        }
        for (ServiceProcess service : List.of(world.environment.mainApp(), world.environment.workloadService())) {
            if (service.logFile().exists()) {
                List<String> lines = new String(Files.readAllBytes(service.logFile().toPath()), StandardCharsets.UTF_8)
                        .lines().toList();
                String tail = String.join("\n", lines.subList(Math.max(0, lines.size() - LOG_LINES_ON_FAILURE),
                        lines.size()));
                scenario.attach(tail, "text/plain", service.name() + " (last " + LOG_LINES_ON_FAILURE + " lines)");
            }
        }
    }
}
