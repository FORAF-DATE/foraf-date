package org.forafdate.msauth.directory;

import java.util.Set;

/**
 * A staff account as the directory holds it: who it is, the groups it belongs to and whether it is
 * enabled.
 */
public record StaffAccount(String username, String displayName, Set<String> groups, boolean enabled) {
}
