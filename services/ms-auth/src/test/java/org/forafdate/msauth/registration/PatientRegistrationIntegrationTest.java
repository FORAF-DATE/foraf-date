package org.forafdate.msauth.registration;

import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class PatientRegistrationIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        TestJwtKeys.register(registry);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void registersPatient() throws Exception {
        String password = "Example password 42";
        MvcResult result = postRegistration("ana.vera", password, password)
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals("ana.vera", body.get("username").asText());

        UserEntity user = userRepository.findByUsername("ana.vera").orElseThrow();
        assertEquals(Role.PATIENT, user.getRole());
        assertEquals(AccountStatus.ACTIVE, user.getStatus());
        assertNotEquals(password, user.getPasswordHash());
        assertTrue(passwordEncoder.matches(password, user.getPasswordHash()));
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void rejectsInvalidInput(String username, String password, String confirmation,
                             String expectedCode, String expectedField) throws Exception {
        MvcResult result = postRegistration(username, password, confirmation)
                .andExpect(status().isBadRequest())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(expectedCode, body.get("code").asText());
        assertEquals(expectedField, body.get("field").asText());
    }

    @Test
    void rejectsDuplicateUsername() throws Exception {
        String password = "Example password 42";
        postRegistration("duplicate.user", password, password)
                .andExpect(status().isCreated());

        MvcResult result = postRegistration("duplicate.user", password, password)
                .andExpect(status().isConflict())
                .andReturn();

        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals("USERNAME_TAKEN", body.get("code").asText());
        assertEquals("username", body.get("field").asText());
        assertEquals(1L, userRepository.countByUsername("duplicate.user"));
    }

    @Test
    void rejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/auth/patients/registration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.field").doesNotExist());
    }

    @Test
    void createsSingleAccountForConcurrentRequests() throws Exception {
        int attempts = 8;
        String username = "concurrent.user";
        String password = "Example password 42";
        ExecutorService executor = Executors.newFixedThreadPool(attempts);
        CountDownLatch ready = new CountDownLatch(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < attempts; i++) {
                futures.add(executor.submit(() -> {
                    try {
                        ready.countDown();
                        start.await();
                        MvcResult result = mockMvc.perform(post("/api/auth/patients/registration")
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(registrationJson(username, password, password)))
                                .andReturn();
                        return result.getResponse().getStatus();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }));
            }
            ready.await(10, TimeUnit.SECONDS);
            start.countDown();

            int created = 0;
            int conflicts = 0;
            for (Future<Integer> future : futures) {
                int status = future.get(20, TimeUnit.SECONDS);
                if (status == 201) {
                    created++;
                } else if (status == 409) {
                    conflicts++;
                }
            }
            assertEquals(1, created);
            assertEquals(attempts - 1, conflicts);
            assertEquals(1L, userRepository.countByUsername(username));
        } finally {
            executor.shutdownNow();
        }
    }

    private org.springframework.test.web.servlet.ResultActions postRegistration(String username, String password, String confirmation) throws Exception {
        return mockMvc.perform(post("/api/auth/patients/registration")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson(username, password, confirmation)));
    }

    private static String registrationJson(String username, String password, String confirmation) {
        Map<String, String> payload = new LinkedHashMap<>();
        if (username != null) {
            payload.put("username", username);
        }
        if (password != null) {
            payload.put("password", password);
        }
        if (confirmation != null) {
            payload.put("passwordConfirmation", confirmation);
        }
        try {
            return new ObjectMapper().writeValueAsString(payload);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Stream<Arguments> invalidRequests() {
        String password = "Example password 42";
        return Stream.of(
                Arguments.of(null, password, password, "REQUIRED", "username"),
                Arguments.of("ana", password, password, "USERNAME_LENGTH", "username"),
                Arguments.of("a".repeat(31), password, password, "USERNAME_LENGTH", "username"),
                Arguments.of("ana.vera", "short", "short", "PASSWORD_LENGTH", "password"),
                Arguments.of("ana.vera", "a".repeat(129), "a".repeat(129), "PASSWORD_LENGTH", "password"),
                Arguments.of("ana.vera", password, "Different password 42", "PASSWORD_MISMATCH", "passwordConfirmation"),
                Arguments.of("ana.vera", password, null, "REQUIRED", "passwordConfirmation")
        );
    }
}