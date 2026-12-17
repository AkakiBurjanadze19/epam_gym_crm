package com.epam_final_project.component;

import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The Spring context shared by every scenario: the complete main app (test profile, own H2 database, embedded
 * broker). Eureka is off; the load-balanced REST client finds "trainer-workload-service" through Spring Cloud's
 * simple discovery client, which points at the {@link WorkloadServiceStub}. The outbox processor is slowed
 * down so that only the immediate after-commit publish sends notifications.
 */
@CucumberContextConfiguration
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:cucumber_component;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.defer-datasource-initialization=true",
        "app.outbox.processor.interval=3600000"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(MainComponentContext.class)
public class CucumberSpringConfiguration {

    static final WorkloadServiceStub WORKLOAD_SERVICE = WorkloadServiceStub.start();

    @DynamicPropertySource
    static void workloadServiceInstance(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.discovery.client.simple.instances.trainer-workload-service[0].uri",
                WORKLOAD_SERVICE::baseUrl);
    }
}
