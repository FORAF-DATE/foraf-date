package org.forafdate.msauth.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.PartialResultException;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.SearchResult;
import org.forafdate.msauth.directory.DirectoryAuthenticationException.Reason;
import org.junit.jupiter.api.Test;

class LdapDirectoryClientUnitTest {

    private static LdapDirectoryClient client(List<String> urls) {
        return new LdapDirectoryClient(urls, "{0}@foraf.local", "DC=foraf,DC=local",
                "(sAMAccountName={0})", "(member={0})", "sAMAccountName", "", "");
    }

    @Test
    void rejectsUsernamesThatCouldChangeTheLdapQueryWithoutContactingTheDirectory() {
        LdapDirectoryClient client = client(List.of("ldap://127.0.0.1:1"));

        for (String username : new String[] {"*)(uid=*", "a b", "user@evil", "", "x".repeat(65)}) {
            var exception = assertThrows(DirectoryAuthenticationException.class,
                    () -> client.authenticate(username, "Correct Horse 27"));
            assertEquals(Reason.INVALID_CREDENTIALS, exception.reason());
        }
    }

    @Test
    void rejectsAnEmptyPasswordBecauseTheDirectoryWouldTreatItAsAnAnonymousBind() {
        var exception = assertThrows(DirectoryAuthenticationException.class,
                () -> client(List.of("ldap://127.0.0.1:1")).authenticate("staff.user", ""));

        assertEquals(Reason.INVALID_CREDENTIALS, exception.reason());
    }

    @Test
    void reportsTheDirectoryAsUnavailableWhenNoUrlIsConfigured() {
        var exception = assertThrows(DirectoryAuthenticationException.class,
                () -> client(List.of()).authenticate("staff.user", "Correct Horse 27"));

        assertEquals(Reason.UNAVAILABLE, exception.reason());
    }

    @Test
    void keepsTheGroupsReadWhenActiveDirectoryEndsTheResultsWithContinuationReferences() throws Exception {
        SearchResult group = new SearchResult("CN=FORAF-Administrators", null,
                new BasicAttributes("cn", "FORAF-Administrators"));
        NamingEnumeration<SearchResult> results = new NamingEnumeration<>() {
            private boolean delivered;

            @Override
            public boolean hasMore() throws NamingException {
                if (delivered) {
                    throw new PartialResultException("Unprocessed Continuation Reference(s)");
                }
                return true;
            }

            @Override
            public SearchResult next() {
                delivered = true;
                return group;
            }

            @Override
            public boolean hasMoreElements() {
                return !delivered;
            }

            @Override
            public SearchResult nextElement() {
                return next();
            }

            @Override
            public void close() {
                // Nothing to release.
            }
        };

        assertEquals(Set.of("FORAF-Administrators"), LdapDirectoryClient.commonNames(results));
    }

    @Test
    void reportsTheDirectoryAsUnavailableWhenNothingAnswers() {
        var exception = assertThrows(DirectoryAuthenticationException.class,
                () -> client(List.of("ldap://127.0.0.1:1")).authenticate("staff.user", "Correct Horse 27"));

        assertEquals(Reason.UNAVAILABLE, exception.reason());
    }
}
