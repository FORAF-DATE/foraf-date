package org.forafdate.msauth.directory;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Talks to the staff directory: it checks a staff member's credentials and, for an administrator,
 * reads and changes the enabled state of the staff accounts.
 */
public interface DirectoryClient {

    /**
     * Binds to the directory as the given user.
     *
     * @throws DirectoryAuthenticationException when the directory rejects the credentials or is unreachable
     */
    DirectoryIdentity authenticate(String username, String password);

    /**
     * Lists the members of the given groups, binding as the administrator who asks for it.
     *
     * @throws DirectoryAuthenticationException when the directory rejects the administrator's credentials or
     *                                          is unreachable
     */
    List<StaffAccount> listStaff(String administrator, String password, Collection<String> groups);

    /**
     * Enables or disables an account, binding as the administrator who asks for it.
     *
     * @throws DirectoryAuthenticationException when the directory rejects the administrator's credentials, does
     *                                          not let them change the account or is unreachable
     */
    void setEnabled(String administrator, String password, String username, boolean enabled);

    /**
     * Reads an account with its groups and whether it is enabled, binding as the read-only service account.
     *
     * @return empty when the directory no longer has the account
     * @throws DirectoryAuthenticationException when the service account is not configured, is rejected or the
     *                                          directory is unreachable
     */
    Optional<StaffAccount> findStaff(String username);

    /**
     * Resolves the distinguished name of a group member to its username, binding as the read-only service account.
     *
     * @return empty when the directory no longer has the entry or it is not an account
     * @throws DirectoryAuthenticationException when the service account is not configured, is rejected or the
     *                                          directory is unreachable
     */
    Optional<String> usernameOfMember(String memberDn);
}
