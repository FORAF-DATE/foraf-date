package org.forafdate.msauth.directory;

/**
 * Checks a staff member's credentials against the staff directory.
 */
public interface DirectoryClient {

    /**
     * Binds to the directory as the given user.
     *
     * @throws DirectoryAuthenticationException when the directory rejects the credentials or is unreachable
     */
    DirectoryIdentity authenticate(String username, String password);
}
