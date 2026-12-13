package com.epam_final_project.trainerworkload.controller;

import com.epam_final_project.common.security.GymUserDetails;
import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.common.security.UserType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full security chain: every /api/trainer-workload endpoint is internal and needs a service token.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "app.jwt.secret=test-secret-key-for-testing-purposes-only-32-chars-min",
        "app.jwt.service-password=unused"
})
@AutoConfigureMockMvc
class WorkloadApiSecurityTest {

    private static final String SUMMARY = "/api/trainer-workload/summary/jane.trainer";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void summary_shouldReturn401_withoutToken() throws Exception {
        mockMvc.perform(get(SUMMARY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("A valid service token is required"));
    }

    @Test
    void summary_shouldReturn401_withUserAccessToken() throws Exception {
        String userToken = jwtService.generateToken(
                new GymUserDetails("jane.trainer", "x", UserType.TRAINER, true));

        mockMvc.perform(get(SUMMARY).header("Authorization", bearer(userToken)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void summary_shouldReturn200_withServiceToken() throws Exception {
        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");

        mockMvc.perform(get(SUMMARY).header("Authorization", bearer(serviceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainerUsername").value("jane.trainer"));
        mockMvc.perform(get(SUMMARY + "/yearly").header("Authorization", bearer(serviceToken)))
                .andExpect(status().isOk());
        mockMvc.perform(get(SUMMARY + "/2024").header("Authorization", bearer(serviceToken)))
                .andExpect(status().isOk());
    }

    @Test
    void summary_shouldReturn401_withServiceTokenForAnotherService() throws Exception {
        String otherAudience = jwtService.generateServiceToken("gym-crm-main");

        mockMvc.perform(get(SUMMARY).header("Authorization", bearer(otherAudience)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void summary_shouldReturn401_withExpiredServiceToken() throws Exception {
        JwtService expiredMinter = new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min", 3_600_000L, 604_800_000L, -1_000L);

        mockMvc.perform(get(SUMMARY).header("Authorization",
                        bearer(expiredMinter.generateServiceToken("trainer-workload-service"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void yearlyAndYearSummaries_shouldReturn401_withoutToken() throws Exception {
        mockMvc.perform(get(SUMMARY + "/yearly")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(SUMMARY + "/2024")).andExpect(status().isUnauthorized());
    }

    @Test
    void processWorkload_shouldReturn401_withoutToken() throws Exception {
        mockMvc.perform(post("/api/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"trainingId":1,"trainerUsername":"jane.trainer","trainerFirstName":"Jane",
                                 "trainerLastName":"Trainer","isActive":true,"trainingDate":"2024-01-15",
                                 "trainingDuration":60,"actionType":"ADD"}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void processWorkload_shouldAcceptServiceToken_andCountTwoTrainingsOnSameDay() throws Exception {
        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");
        for (int id = 1; id <= 2; id++) {
            mockMvc.perform(post("/api/trainer-workload")
                            .header("Authorization", bearer(serviceToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"trainingId":%d,"trainerUsername":"sec.trainer","trainerFirstName":"Sec",
                                     "trainerLastName":"Trainer","isActive":true,"trainingDate":"2024-05-10",
                                     "trainingDuration":30,"actionType":"ADD"}
                                    """.formatted(id)))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/trainer-workload/summary/sec.trainer/2024").header("Authorization", bearer(serviceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].month").value(5))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].trainingSummaryDuration").value(60));
    }

    // ---- enforced by the security chain, before Spring MVC reads the request -------------------------------

    private static final String ISO_LOCAL_DATE_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?";

    @Test
    void processWorkload_withoutToken_shouldReturnJson401_withoutRevealingTheRequestFormat() throws Exception {
        mockMvc.perform(post("/api/trainer-workload").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("A valid service token is required"))
                .andExpect(jsonPath("$.path").value("/api/trainer-workload"))
                .andExpect(jsonPath("$.timestamp", matchesPattern(ISO_LOCAL_DATE_TIME)))
                .andExpect(jsonPath("$.validationErrors").doesNotExist());
    }

    @Test
    void unmappedApiPaths_withoutToken_shouldReturn401_notRoutingErrors() throws Exception {
        mockMvc.perform(get("/api/trainer-workload/summary/x/12345"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"));
        mockMvc.perform(get("/api/trainer-workload/nope")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/trainer-workload")).andExpect(status().isUnauthorized());
    }

    @Test
    void unmappedApiPath_withServiceToken_shouldStillBe404() throws Exception {
        mockMvc.perform(get("/api/trainer-workload/summary/x/12345")
                        .header("Authorization", bearer(jwtService.generateServiceToken("trainer-workload-service"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void pathOutsideTheApi_shouldBe401Anonymously_and403WithServiceToken() throws Exception {
        mockMvc.perform(get("/does-not-exist"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.path").value("/does-not-exist"));
        mockMvc.perform(get("/does-not-exist")
                        .header("Authorization", bearer(jwtService.generateServiceToken("trainer-workload-service"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Access denied"));
    }

    @Test
    void swaggerAndApiDocs_shouldBePublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mockMvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mockMvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }

    // ---- Spring Boot's ObjectMapper: tolerant reader, ISO timestamps ---------------------------------------

    @Test
    void processWorkload_shouldIgnoreUnknownFields() throws Exception {
        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");
        mockMvc.perform(post("/api/trainer-workload")
                        .header("Authorization", bearer(serviceToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"trainingId":501,"trainerUsername":"tolerant.trainer","trainerFirstName":"Tol",
                                 "trainerLastName":"Erant","isActive":true,"trainingDate":"2024-07-01",
                                 "trainingDuration":45,"actionType":"ADD",
                                 "fieldAddedLater":"x","nested":{"a":1}}
                                """))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/trainer-workload/summary/tolerant.trainer/2024").header("Authorization", bearer(serviceToken)))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].trainingSummaryDuration").value(45));
    }

    @Test
    void validationError_shouldCarryAnIsoTimestampString() throws Exception {
        mockMvc.perform(post("/api/trainer-workload")
                        .header("Authorization", bearer(jwtService.generateServiceToken("trainer-workload-service")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp", matchesPattern(ISO_LOCAL_DATE_TIME)))
                .andExpect(jsonPath("$.validationErrors.trainerUsername").exists());
    }

    @Test
    void duplicateAndLateNotifications_shouldAllReturn200() throws Exception {
        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");
        String add = """
                {"trainingId":601,"trainerUsername":"dup.trainer","trainerFirstName":"Dup","trainerLastName":"Trainer",
                 "isActive":true,"trainingDate":"2024-08-01","trainingDuration":30,"actionType":"ADD"}""";
        String deleteBody = add.replace("\"ADD\"", "\"DELETE\"");
        for (String body : new String[]{add, add, deleteBody, deleteBody, add}) {
            mockMvc.perform(post("/api/trainer-workload").header("Authorization", bearer(serviceToken))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/trainer-workload/summary/dup.trainer/2024").header("Authorization", bearer(serviceToken)))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries").isEmpty());
    }
}
