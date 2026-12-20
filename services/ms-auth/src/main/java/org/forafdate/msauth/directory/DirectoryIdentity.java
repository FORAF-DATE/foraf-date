package org.forafdate.msauth.directory;

import java.util.Set;

/**
 * A staff member that the directory accepted, with the names of the groups they belong to.
 */
public record DirectoryIdentity(String username, Set<String> groups) {
}
