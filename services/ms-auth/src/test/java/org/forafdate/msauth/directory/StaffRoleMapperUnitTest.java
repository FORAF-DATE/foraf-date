package org.forafdate.msauth.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import org.forafdate.msauth.account.Role;
import org.junit.jupiter.api.Test;

class StaffRoleMapperUnitTest {

    private final StaffRoleMapper mapper = new StaffRoleMapper(
            "FORAF-Administrators", "FORAF-Receptionists", "FORAF-Specialists");

    @Test
    void mapsEachStaffGroupToItsRole() {
        assertEquals(Optional.of(Role.ADMINISTRATOR), mapper.roleFor(Set.of("FORAF-Administrators")));
        assertEquals(Optional.of(Role.RECEPTIONIST), mapper.roleFor(Set.of("FORAF-Receptionists")));
        assertEquals(Optional.of(Role.OPHTHALMOLOGIST), mapper.roleFor(Set.of("FORAF-Specialists")));
    }

    @Test
    void ignoresTheCaseOfTheGroupName() {
        assertEquals(Optional.of(Role.RECEPTIONIST), mapper.roleFor(Set.of("foraf-receptionists")));
    }

    @Test
    void picksTheMostPrivilegedRoleWhenSeveralGroupsMatch() {
        assertEquals(Optional.of(Role.ADMINISTRATOR),
                mapper.roleFor(Set.of("FORAF-Specialists", "FORAF-Administrators")));
        assertEquals(Optional.of(Role.RECEPTIONIST),
                mapper.roleFor(Set.of("FORAF-Specialists", "FORAF-Receptionists")));
    }

    @Test
    void returnsNothingWhenNoGroupMatches() {
        assertTrue(mapper.roleFor(Set.of("Domain Users")).isEmpty());
        assertTrue(mapper.roleFor(Set.of()).isEmpty());
    }
}
