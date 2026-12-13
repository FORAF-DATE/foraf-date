package org.forafdate.msauth.seed;

import java.util.UUID;
import org.forafdate.msauth.account.AccountStatus;
import org.forafdate.msauth.account.Role;
import org.forafdate.msauth.model.UserEntity;
import org.forafdate.msauth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class StaffAccountSeeder {

    private static final Logger LOGGER = LoggerFactory.getLogger(StaffAccountSeeder.class);

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public StaffAccountSeeder(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public void seed(Credentials credentials) {
        requirePassword(credentials.admin().password(), "AUTH_SEED_ADMIN_PASSWORD");
        requirePassword(credentials.receptionist().password(), "AUTH_SEED_RECEPTIONIST_PASSWORD");
        requirePassword(credentials.ophthalmologist().password(), "AUTH_SEED_OPHTHALMOLOGIST_PASSWORD");
        requirePassword(credentials.secondOphthalmologist().password(), "AUTH_SEED_OPHTHALMOLOGIST_2_PASSWORD");

        upsert(credentials.admin(), "admin.test", Role.ADMINISTRATOR);
        upsert(credentials.receptionist(), "receptionist.test", Role.RECEPTIONIST);
        upsert(credentials.ophthalmologist(), "ophthalmologist.test", Role.OPHTHALMOLOGIST);
        upsert(credentials.secondOphthalmologist(), "ophthalmologist2.test", Role.OPHTHALMOLOGIST);

        LOGGER.info("Seeded 4 staff accounts from environment variables");
    }

    /** An environment that renames an account takes over the default one, so its id and linked records survive. */
    private void upsert(Account account, String defaultUsername, Role role) {
        UUID id = userRepository.findByUsername(account.username())
                .or(() -> userRepository.findByUsername(defaultUsername).filter(user -> user.getRole() == role))
                .map(UserEntity::getId)
                .orElseGet(UUID::randomUUID);
        userRepository.saveAndFlush(new UserEntity(
                id,
                account.username(),
                passwordEncoder.encode(account.password()),
                role,
                AccountStatus.ACTIVE
        ));
    }

    private void requirePassword(String password, String variableName) {
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("Missing required seed password: " + variableName);
        }
    }

    public record Credentials(
            Account admin,
            Account receptionist,
            Account ophthalmologist,
            Account secondOphthalmologist
    ) {
    }

    public record Account(String username, String password) {
    }
}
