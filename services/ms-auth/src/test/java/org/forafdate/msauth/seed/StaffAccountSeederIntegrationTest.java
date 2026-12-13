package org.forafdate.msauth.seed;

import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.forafdate.msauth.testsupport.TestJwtKeys;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest
@Transactional
class StaffAccountSeederIntegrationTest {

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
    private StaffAccountSeeder seeder;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void createsTheFourActiveStaffAccounts() {
        seeder.seed(credentials("Admin password 42", "Reception password 42",
                "Ophthalmologist password 42", "Second ophthalmologist password 42"));

        assertAccount("admin.test", Role.ADMINISTRATOR, "Admin password 42");
        assertAccount("receptionist.test", Role.RECEPTIONIST, "Reception password 42");
        assertAccount("ophthalmologist.test", Role.OPHTHALMOLOGIST, "Ophthalmologist password 42");
        assertAccount("ophthalmologist2.test", Role.OPHTHALMOLOGIST, "Second ophthalmologist password 42");
    }

    @Test
    void rerunKeepsSingleAccountPerUsernameAndRotatesPassword() {
        seeder.seed(credentials("Old admin password 42", "Old reception password 42",
                "Old ophthalmologist password 42", "Old second password 42"));
        UUID adminId = userRepository.findByUsername("admin.test").orElseThrow().getId();

        seeder.seed(credentials("New admin password 42", "New reception password 42",
                "New ophthalmologist password 42", "New second password 42"));

        assertEquals(1, userRepository.countByUsername("admin.test"));
        assertEquals(1, userRepository.countByUsername("receptionist.test"));
        assertEquals(1, userRepository.countByUsername("ophthalmologist.test"));
        assertEquals(1, userRepository.countByUsername("ophthalmologist2.test"));
        assertEquals(adminId, userRepository.findByUsername("admin.test").orElseThrow().getId());

        UserEntity admin = userRepository.findByUsername("admin.test").orElseThrow();
        assertFalse(passwordEncoder.matches("Old admin password 42", admin.getPasswordHash()));
        assertTrue(passwordEncoder.matches("New admin password 42", admin.getPasswordHash()));
    }

    @Test
    void configuredUsernamesTakeOverTheDefaultAccounts() {
        seeder.seed(credentials("Admin password 42", "Reception password 42",
                "Ophthalmologist password 42", "Second ophthalmologist password 42"));
        UUID adminId = userRepository.findByUsername("admin.test").orElseThrow().getId();

        seeder.seed(new StaffAccountSeeder.Credentials(
                account("admin.qa", "Admin password 42"),
                account("reception.qa", "Reception password 42"),
                account("ophthalmologist1.qa", "Ophthalmologist password 42"),
                account("ophthalmologist2.qa", "Second ophthalmologist password 42")
        ));

        assertEquals(4, userRepository.count());
        assertEquals(adminId, userRepository.findByUsername("admin.qa").orElseThrow().getId());
        assertEquals(0, userRepository.countByUsername("admin.test"));
    }

    @Test
    void rejectsBlankPasswordBeforeSavingAccounts() {
        StaffAccountSeeder.Credentials credentials = credentials(" ", "Reception password 42",
                "Ophthalmologist password 42", "Second ophthalmologist password 42");

        assertThrows(IllegalStateException.class, () -> seeder.seed(credentials));
        assertEquals(0, userRepository.count());
    }

    private void assertAccount(String username, Role role, String password) {
        assertEquals(1, userRepository.countByUsername(username));
        UserEntity user = userRepository.findByUsername(username).orElseThrow();
        assertEquals(role, user.getRole());
        assertEquals(AccountStatus.ACTIVE, user.getStatus());
        assertNotEquals(password, user.getPasswordHash());
        assertTrue(user.getPasswordHash().startsWith("$2"));
        assertTrue(passwordEncoder.matches(password, user.getPasswordHash()));
    }

    private StaffAccountSeeder.Credentials credentials(String admin, String receptionist, String ophthalmologist,
                                                       String secondOphthalmologist) {
        return new StaffAccountSeeder.Credentials(
                account("admin.test", admin),
                account("receptionist.test", receptionist),
                account("ophthalmologist.test", ophthalmologist),
                account("ophthalmologist2.test", secondOphthalmologist));
    }

    private StaffAccountSeeder.Account account(String username, String password) {
        return new StaffAccountSeeder.Account(username, password);
    }
}
