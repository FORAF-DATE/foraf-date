package org.forafdate.msauth.directory;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.forafdate.msauth.account.Role;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Turns the directory groups of a staff member into their role. When someone belongs to several
 * groups the most privileged role wins.
 */
@Component
public class StaffRoleMapper {

    private final String administratorsGroup;
    private final String receptionistsGroup;
    private final String specialistsGroup;

    public StaffRoleMapper(
            @Value("${auth.ldap.group-administrators:FORAF-Administrators}") String administratorsGroup,
            @Value("${auth.ldap.group-receptionists:FORAF-Receptionists}") String receptionistsGroup,
            @Value("${auth.ldap.group-specialists:FORAF-Specialists}") String specialistsGroup) {
        this.administratorsGroup = administratorsGroup;
        this.receptionistsGroup = receptionistsGroup;
        this.specialistsGroup = specialistsGroup;
    }

    public Optional<Role> roleFor(Set<String> groups) {
        if (containsIgnoreCase(groups, administratorsGroup)) {
            return Optional.of(Role.ADMINISTRATOR);
        }
        if (containsIgnoreCase(groups, receptionistsGroup)) {
            return Optional.of(Role.RECEPTIONIST);
        }
        if (containsIgnoreCase(groups, specialistsGroup)) {
            return Optional.of(Role.OPHTHALMOLOGIST);
        }
        return Optional.empty();
    }

    /** The groups whose accounts an administrator may enable or disable. */
    public List<String> managedGroups() {
        return List.of(receptionistsGroup, specialistsGroup);
    }

    /** Whether the group is one of the three that give a staff member their role. */
    public boolean isRoleGroup(String group) {
        return group != null && (administratorsGroup.equalsIgnoreCase(group)
                || receptionistsGroup.equalsIgnoreCase(group) || specialistsGroup.equalsIgnoreCase(group));
    }

    private static boolean containsIgnoreCase(Set<String> groups, String name) {
        return groups.stream().anyMatch(group -> group.equalsIgnoreCase(name));
    }
}
