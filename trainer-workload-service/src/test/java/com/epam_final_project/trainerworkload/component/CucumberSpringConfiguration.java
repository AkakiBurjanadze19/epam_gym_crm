package com.epam_final_project.trainerworkload.component;

import com.epam_final_project.trainerworkload.support.WithMongoContainer;
import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * The Spring context shared by every scenario: the complete workload service, Eureka off. The broker is the
 * embedded one of the test overlay ({@code src/test/resources/application.properties}: one listener thread,
 * so notifications are applied in the order they were sent) and MongoDB the shared test container.
 */
@CucumberContextConfiguration
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=" + CucumberSpringConfiguration.JWT_SECRET,
        "app.jwt.service-password=unused",
        "logging.level.com.epam_final_project.trainerworkload=INFO"
})
@AutoConfigureMockMvc
@WithMongoContainer
@Import(WorkloadComponentContext.class)
public class CucumberSpringConfiguration {

    static final String JWT_SECRET = "component-test-secret-key-at-least-32-characters";
}
