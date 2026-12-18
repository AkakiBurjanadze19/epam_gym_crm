package com.epam_final_project.trainerworkload.controller;

import com.epam_final_project.common.security.GymUserDetails;
import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.common.security.UserType;
import com.epam_final_project.trainerworkload.support.WithMongoContainer;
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
@WithMongoContainer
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
    void trainerSearch_shouldReturn401_withoutToken_and200_withServiceToken() throws Exception {
        String search = "/api/trainer-workload/trainers?firstName=Jane&lastName=Trainer";
        mockMvc.perform(get(search)).andExpect(status().isUnauthorized());

        String serviceToken = jwtService.generateServiceToken("trainer-workload-service");
        mockMvc.perform(get(search).header("Authorization", bearer(serviceToken)))
                .andExpect(status().isOk());
    }

    @Test
    void yearlyAndYearSummaries_shouldReturn401_withoutToken() throws Exception {
        mockMvc.perform(get(SUMMARY + "/yearly")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(SUMMARY + "/2024")).andExpect(status().isUnauthorized());
    }

    // ---- enforced by the security chain, before Spring MVC reads the request -------------------------------

    private static final String ISO_LOCAL_DATE_TIME = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?";

    @Test
    void post_withoutToken_shouldReturnJson401_withoutRevealingAnything() throws Exception {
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

    // ---- updates arrive over ActiveMQ only (WorkloadMessageListenerIntegrationTest) -------------------------

    @Test
    void post_withServiceToken_shouldBe404_updatesAreNotAcceptedOverHttp() throws Exception {
        mockMvc.perform(post("/api/trainer-workload")
                        .header("Authorization", bearer(jwtService.generateServiceToken("trainer-workload-service")))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"trainingId":1,"trainerUsername":"jane.trainer","trainerFirstName":"Jane",
                                 "trainerLastName":"Trainer","isActive":true,"trainingDate":"2024-01-15",
                                 "trainingDuration":60,"actionType":"ADD"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                // Spring Boot's ObjectMapper: ISO timestamp string, not an array or epoch number
                .andExpect(jsonPath("$.timestamp", matchesPattern(ISO_LOCAL_DATE_TIME)));
    }
}
