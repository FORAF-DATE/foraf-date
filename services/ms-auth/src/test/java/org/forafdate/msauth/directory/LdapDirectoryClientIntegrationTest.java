package org.forafdate.msauth.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** The client against the OpenLDAP test directory that the local environment and the CI use. */
@Testcontainers
class LdapDirectoryClientIntegrationTest {

    private static final String ADMIN_PASSWORD = "Admin password 42";
    private static final String RECEPTIONIST_PASSWORD = "Receptionist password 42";
    private static final String SPECIALIST_PASSWORD = "Specialist password 42";
    private static final List<String> MANAGED_GROUPS = List.of("FORAF-Receptionists", "FORAF-Specialists");

    @Container
    private static final GenericContainer<?> DIRECTORY = new GenericContainer<>(
            new ImageFromDockerfile("foraf-ms-auth-ldap-test", false)
                    .withFileFromPath(".", Path.of("ldap").toAbsolutePath()))
            .withEnv(Map.of(
                    "LDAP_ADMIN_USERNAME", "admin.test",
                    "LDAP_ADMIN_USER_PASSWORD", ADMIN_PASSWORD,
                    "LDAP_RECEPTIONIST_USERNAME", "receptionist.test",
                    "LDAP_RECEPTIONIST_PASSWORD", RECEPTIONIST_PASSWORD,
                    "LDAP_OPHTHALMOLOGIST_USERNAME", "specialist.test",
                    "LDAP_OPHTHALMOLOGIST_PASSWORD", SPECIALIST_PASSWORD))
            .withExposedPorts(389);

    private static LdapDirectoryClient client;

    @BeforeAll
    static void createClient() {
        client = new LdapDirectoryClient(
                List.of("ldap://" + DIRECTORY.getHost() + ":" + DIRECTORY.getMappedPort(389)),
                "uid={0},ou=Users,dc=foraf,dc=local", "dc=foraf,dc=local", "(uid={0})", "(member={0})", "uid",
                "admin.test", ADMIN_PASSWORD);
    }

    @AfterEach
    void enableEveryone() {
        client.setEnabled("admin.test", ADMIN_PASSWORD, "receptionist.test", true);
        client.setEnabled("admin.test", ADMIN_PASSWORD, "specialist.test", true);
    }

    @Test
    void listsTheMembersOfTheManagedGroupsWithTheirState() {
        List<StaffAccount> staff = client.listStaff("admin.test", ADMIN_PASSWORD, MANAGED_GROUPS);

        assertEquals(List.of("receptionist.test", "specialist.test"),
                staff.stream().map(StaffAccount::username).sorted().toList());
        assertTrue(staff.stream().allMatch(StaffAccount::enabled));
        assertEquals(java.util.Set.of("FORAF-Receptionists"), staff.stream()
                .filter(account -> account.username().equals("receptionist.test")).findFirst().orElseThrow().groups());
    }

    @Test
    void theServiceAccountReadsAnAccountWithItsGroupsAndStateOrFindsItGone() {
        StaffAccount account = client.findStaff("receptionist.test").orElseThrow();
        assertEquals("receptionist.test", account.username());
        assertTrue(account.enabled());
        assertEquals(java.util.Set.of("FORAF-Receptionists"), account.groups());

        client.setEnabled("admin.test", ADMIN_PASSWORD, "receptionist.test", false);

        assertEquals(false, client.findStaff("receptionist.test").orElseThrow().enabled());
        assertEquals(Optional.empty(), client.findStaff("nobody.test"));
    }

    @Test
    void resolvesAGroupMemberToItsUsernameAndIgnoresWhatIsNotAnAccount() {
        assertEquals(Optional.of("receptionist.test"),
                client.usernameOfMember("uid=receptionist.test,ou=Users,dc=foraf,dc=local"));
        assertEquals(Optional.empty(), client.usernameOfMember("uid=nobody.test,ou=Users,dc=foraf,dc=local"));
        assertEquals(Optional.empty(), client.usernameOfMember("not a distinguished name"));
    }

    @Test
    void aDisabledAccountIsReportedAndCannotSignInUntilItIsEnabledAgain() {
        client.setEnabled("admin.test", ADMIN_PASSWORD, "receptionist.test", false);

        StaffAccount disabled = client.listStaff("admin.test", ADMIN_PASSWORD, MANAGED_GROUPS).stream()
                .filter(account -> account.username().equals("receptionist.test")).findFirst().orElseThrow();
        assertEquals(false, disabled.enabled());
        assertEquals(Reason.ACCOUNT_DISABLED, assertThrows(DirectoryAuthenticationException.class,
                () -> client.authenticate("receptionist.test", RECEPTIONIST_PASSWORD)).reason());

        client.setEnabled("admin.test", ADMIN_PASSWORD, "receptionist.test", true);

        assertEquals(java.util.Set.of("FORAF-Receptionists"),
                client.authenticate("receptionist.test", RECEPTIONIST_PASSWORD).groups());
    }

    @Test
    void anotherStaffMemberCannotChangeAnAccount() {
        assertEquals(Reason.PERMISSION_DENIED, assertThrows(DirectoryAuthenticationException.class,
                () -> client.setEnabled("receptionist.test", RECEPTIONIST_PASSWORD, "specialist.test", false)).reason());
    }

    @Test
    void aWrongAdministratorPasswordIsRejected() {
        assertEquals(Reason.INVALID_CREDENTIALS, assertThrows(DirectoryAuthenticationException.class,
                () -> client.listStaff("admin.test", "wrong password", MANAGED_GROUPS)).reason());
    }
}
