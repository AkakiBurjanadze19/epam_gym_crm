package com.epam_final_project.integration;

import com.epam_final_project.service.TrainingTypeService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Password change, brute-force protection and error mapping through the real filter chain and an H2
 * database. Each test uses its own client IPs, so the per-IP counters don't interfere.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        // own in-memory database, so this context can't disturb the schema of other test contexts
        "spring.datasource.url=jdbc:h2:mem:auth_hardening_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthHardeningIntegrationTest {

    private static final String LOCKED = "Too many failed attempts. Try again later.";

    @Autowired
    private MockMvc mockMvc;

    /** Only used to provoke an unexpected IllegalStateException; unstubbed it returns an empty list. */
    @MockBean
    private TrainingTypeService trainingTypeService;

    @Test
    void passwordChange_shouldRevokeEverySession_andOnlyTheNewPasswordWorks() throws Exception {
        String ip = "10.0.1.1";
        String[] user = registerTrainee("Pw");
        MvcResult login = login(user[0], user[1], ip).andExpect(status().isOk()).andReturn();
        String access = json(login, "$.token");
        String refresh = json(login, "$.refreshToken");

        changePassword(access, user[1], "BrandNewPass1", ip)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reloginRequired").value(true));

        // The token used for the change and the refresh token are dead
        mockMvc.perform(get("/api/trainees/" + user[0]).header("Authorization", "Bearer " + access))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh + "\"}"))
                .andExpect(status().isBadRequest());

        // Right after the change, login is refused rather than issuing a token the cutoff would reject
        login(user[0], "BrandNewPass1", ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("[12]")));

        // The cutoff covers the change second and the next one; after it the new password works
        sleepUntilCutoffPassed();
        String newAccess = json(login(user[0], "BrandNewPass1", ip).andExpect(status().isOk()).andReturn(), "$.token");
        mockMvc.perform(get("/api/trainees/" + user[0]).header("Authorization", "Bearer " + newAccess))
                .andExpect(status().isOk());
        login(user[0], user[1], ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid username or password"));
    }

    @Test
    void passwordChange_shouldEnforceThePolicy() throws Exception {
        String ip = "10.0.2.1";
        String[] user = registerTrainee("Policy");
        String access = json(login(user[0], user[1], ip).andExpect(status().isOk()).andReturn(), "$.token");

        changePassword(access, user[1], "short", ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.newPassword").value("New password must be at least 8 characters"));
        changePassword(access, user[1], user[1], ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.newPassword").value("New password must differ from the old password"));
        changePassword(access, user[1], "x".repeat(73), ip)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.newPassword").value("New password must be at most 72 bytes (UTF-8)"));

        // Nothing changed: the session still works
        mockMvc.perform(get("/api/trainees/" + user[0]).header("Authorization", "Bearer " + access))
                .andExpect(status().isOk());
    }

    @Test
    void threeWrongLogins_shouldLockThatIpOnly() throws Exception {
        String attacker = "10.0.3.1";
        String owner = "10.0.3.2";
        String[] user = registerTrainee("Lock");

        for (int i = 0; i < 3; i++) {
            login(user[0], "wrong-password", attacker).andExpect(status().isBadRequest());
        }

        // Even the right password is refused from that IP, without saying whether the account exists ...
        login(user[0], user[1], attacker)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("29[5-9]|300")))
                .andExpect(jsonPath("$.message").value(LOCKED));
        // ... and an unknown username looks exactly the same
        for (int i = 0; i < 3; i++) {
            login("No.Such" + user[0], "wrong-password", attacker).andExpect(status().isBadRequest());
        }
        login("No.Such" + user[0], "wrong-password", attacker)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value(LOCKED));

        // The owner, from another address, is not locked out
        login(user[0], user[1], owner).andExpect(status().isOk());
    }

    @Test
    void twentyFailuresFromOneIp_shouldBlockThatIpForEveryUsername() throws Exception {
        String sprayer = "10.0.4.1";
        String[] user = registerTrainee("Spray");

        // Password spraying: one guess per username, so no single (username, IP) pair gets locked
        for (int i = 0; i < 20; i++) {
            login("Sprayed.User" + i, "Password1", sprayer).andExpect(status().isBadRequest());
        }

        login(user[0], user[1], sprayer)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        login(user[0], user[1], "10.0.4.2").andExpect(status().isOk());
    }

    @Test
    void wrongOldPassword_countsAsFailedLogin_andLocks() throws Exception {
        String ip = "10.0.5.1";
        String[] user = registerTrainee("Guess");
        String access = json(login(user[0], user[1], ip).andExpect(status().isOk()).andReturn(), "$.token");

        for (int i = 0; i < 3; i++) {
            changePassword(access, "wrong-old-" + i, "BrandNewPass1", ip)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Invalid old password"));
        }

        // Locked: even the correct old password is no longer checked, and login from that IP is locked too
        changePassword(access, user[1], "BrandNewPass1", ip)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        login(user[0], user[1], ip).andExpect(status().isTooManyRequests());
        // The password did not change
        login(user[0], user[1], "10.0.5.2").andExpect(status().isOk());
    }

    @Test
    void unexpectedIllegalStateException_shouldBeGeneric500() throws Exception {
        when(trainingTypeService.getAllTrainingTypes())
                .thenThrow(new IllegalStateException("connection pool state: internal detail"));

        mockMvc.perform(get("/api/training_types"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(content().string(not(containsString("internal detail"))));
    }

    @Test
    void duplicateName_shouldStillBe409() throws Exception {
        String body = "{\"firstName\":\"Dup\",\"lastName\":\"" + uniqueLastName() + "\"}";
        mockMvc.perform(post("/api/trainees").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/trainees").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("User with this name already exists as a trainee"));
    }

    // ---------------------------------------------------------------- helpers

    /** @return {username, password} */
    private String[] registerTrainee(String firstName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/trainees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"" + firstName + "\",\"lastName\":\"" + uniqueLastName() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return new String[]{json(result, "$.username"), json(result, "$.password")};
    }

    private ResultActions login(String username, String password, String ip) throws Exception {
        return mockMvc.perform(from(ip, post("/api/auth/login"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }

    private ResultActions changePassword(String accessToken, String oldPassword, String newPassword, String ip)
            throws Exception {
        return mockMvc.perform(from(ip, put("/api/auth/password"))
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"oldPassword\":\"" + oldPassword + "\",\"newPassword\":\"" + newPassword + "\"}"));
    }

    private static MockHttpServletRequestBuilder from(String ip, MockHttpServletRequestBuilder builder) {
        return builder.with(request -> {
            request.setRemoteAddr(ip);
            return request;
        });
    }

    private static String uniqueLastName() {
        // letters only: the username is First.Last
        StringBuilder name = new StringBuilder("Doe");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            name.append((char) ('a' + random.nextInt(26)));
        }
        return name.toString();
    }

    private static String json(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), path);
    }

    /** The password-change cutoff is the change second + 2 s. */
    private static void sleepUntilCutoffPassed() throws InterruptedException {
        Thread.sleep(2000 - System.currentTimeMillis() % 1000 + 50);
    }
}
