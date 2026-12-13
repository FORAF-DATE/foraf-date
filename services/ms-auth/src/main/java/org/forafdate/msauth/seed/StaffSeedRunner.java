package org.forafdate.msauth.seed;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class StaffSeedRunner implements ApplicationRunner {

    private final StaffAccountSeeder seeder;
    private final boolean enabled;
    private final StaffAccountSeeder.Credentials credentials;

    public StaffSeedRunner(
            StaffAccountSeeder seeder,
            @Value("${auth.seed.enabled:false}") boolean enabled,
            @Value("${auth.seed.admin-username:admin.test}") String adminUsername,
            @Value("${auth.seed.admin-password:}") String adminPassword,
            @Value("${auth.seed.receptionist-username:receptionist.test}") String receptionistUsername,
            @Value("${auth.seed.receptionist-password:}") String receptionistPassword,
            @Value("${auth.seed.ophthalmologist-username:ophthalmologist.test}") String ophthalmologistUsername,
            @Value("${auth.seed.ophthalmologist-password:}") String ophthalmologistPassword,
            @Value("${auth.seed.ophthalmologist-2-username:ophthalmologist2.test}") String secondOphthalmologistUsername,
            @Value("${auth.seed.ophthalmologist-2-password:}") String secondOphthalmologistPassword
    ) {
        this.seeder = seeder;
        this.enabled = enabled;
        this.credentials = new StaffAccountSeeder.Credentials(
                new StaffAccountSeeder.Account(adminUsername, adminPassword),
                new StaffAccountSeeder.Account(receptionistUsername, receptionistPassword),
                new StaffAccountSeeder.Account(ophthalmologistUsername, ophthalmologistPassword),
                new StaffAccountSeeder.Account(secondOphthalmologistUsername, secondOphthalmologistPassword)
        );
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        seeder.seed(credentials);
    }
}
