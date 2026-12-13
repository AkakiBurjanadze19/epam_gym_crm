package com.epam_final_project.integration;

import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.service.JwtAuthService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Refresh-token rotation and account deletion against a real (H2) database, through the real
 * security filter chain. Nothing here is mocked: transactions, rollbacks and row locks are real.
 */
@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        // own in-memory database, so this context can't disturb the schema of other test contexts
        "spring.datasource.url=jdbc:h2:mem:token_revocation_it;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TokenRevocationIntegrationTest {

    private static final String REUSE_MESSAGE =
            "Invalid refresh token: Refresh token revoked or reused - please login again";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtAuthService jwtAuthService;

    @Test
    void reuseOfRotatedToken_shouldRevokeNewestToken_evenThoughTheRequestFails() throws Exception {
        String[] credentials = register("Reuse", uniqueLastName());
        String r1 = jsonString(login(credentials), "$.refreshToken");

        String r2 = jsonString(refresh(r1, 200), "$.refreshToken");

        // Replaying the rotated token fails with 400 ...
        assertEquals(REUSE_MESSAGE, jsonString(refresh(r1, 400), "$.message"));
        // ... and the revocation it triggered was committed although that request failed
        MvcResult afterReuse = refresh(r2, 400);
        assertEquals(REUSE_MESSAGE, jsonString(afterReuse, "$.message"));
    }

    @Test
    void concurrentRefreshesWithSameToken_shouldLetOnlyOneSucceed() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 5; round++) {
                String[] credentials = register("Race", uniqueLastName());
                String r1 = jsonString(login(credentials), "$.refreshToken");

                CountDownLatch start = new CountDownLatch(1);
                Callable<LoginResponseDto> attempt = () -> {
                    start.await();
                    return jwtAuthService.refreshToken(new RefreshTokenRequestDto(r1));
                };
                List<Future<LoginResponseDto>> futures = List.of(pool.submit(attempt), pool.submit(attempt));
                start.countDown();

                List<LoginResponseDto> successes = new ArrayList<>();
                List<Throwable> failures = new ArrayList<>();
                for (Future<LoginResponseDto> future : futures) {
                    try {
                        successes.add(future.get(30, TimeUnit.SECONDS));
                    } catch (java.util.concurrent.ExecutionException e) {
                        failures.add(e.getCause());
                    }
                }

                assertEquals(1, successes.size(), "exactly one refresh may succeed (round " + round + ")");
                assertEquals(1, failures.size());
                assertInstanceOf(IllegalArgumentException.class, failures.get(0), "the loser gets a 400");
                assertEquals(REUSE_MESSAGE, failures.get(0).getMessage());
                // The loser's reuse detection also revoked the pair the winner minted
                refresh(successes.get(0).refreshToken(), 400);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void deletedAccount_tokensShouldNotCarryOverToNewAccountWithSameUsername() throws Exception {
        String lastName = uniqueLastName();
        String[] oldAccount = register("Jane", lastName);
        String username = oldAccount[0];
        MvcResult oldLogin = login(oldAccount);
        String oldAccess = jsonString(oldLogin, "$.token");
        String oldRefresh = jsonString(oldLogin, "$.refreshToken");

        getProfile(username, oldAccess).andExpect(status().isOk());
        mockMvc.perform(delete("/api/trainees/" + username).header("Authorization", "Bearer " + oldAccess))
                .andExpect(status().isOk());

        // Right after deletion (and in the same second): old tokens are dead
        getProfile(username, oldAccess).andExpect(status().isUnauthorized());
        refresh(oldRefresh, 400);

        // Tokens issued in the deletion second are revoked as well, so the new account logs in after it
        sleepUntilNextSecond();
        String[] newAccount = register("Jane", lastName);
        assertEquals(username, newAccount[0], "the freed username is handed out again");
        MvcResult newLogin = login(newAccount);
        String newAccess = jsonString(newLogin, "$.token");
        String newRefresh = jsonString(newLogin, "$.refreshToken");

        // The old tokens don't work for the new account ...
        getProfile(username, oldAccess).andExpect(status().isUnauthorized());
        assertEquals(REUSE_MESSAGE, jsonString(refresh(oldRefresh, 400), "$.message"));

        // ... and replaying them did not revoke the new account's tokens
        getProfile(username, newAccess).andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Jane"));
        String rotatedAccess = jsonString(refresh(newRefresh, 200), "$.token");
        getProfile(username, rotatedAccess).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- helpers

    private static String uniqueLastName() {
        // letters only: the username is First.Last
        StringBuilder name = new StringBuilder("Doe");
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            name.append((char) ('a' + random.nextInt(26)));
        }
        return name.toString();
    }

    /** @return {username, password} */
    private String[] register(String firstName, String lastName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/trainees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"" + firstName + "\",\"lastName\":\"" + lastName + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return new String[]{jsonString(result, "$.username"), jsonString(result, "$.password")};
    }

    private MvcResult login(String[] credentials) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + credentials[0] + "\",\"password\":\"" + credentials[1] + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
    }

    private MvcResult refresh(String refreshToken, int expectedStatus) throws Exception {
        return mockMvc.perform(post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    private org.springframework.test.web.servlet.ResultActions getProfile(String username, String accessToken)
            throws Exception {
        return mockMvc.perform(get("/api/trainees/" + username).header("Authorization", "Bearer " + accessToken));
    }

    private static String jsonString(MvcResult result, String path) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), path);
    }

    private static void sleepUntilNextSecond() throws InterruptedException {
        Thread.sleep(1000 - System.currentTimeMillis() % 1000 + 50);
    }
}
