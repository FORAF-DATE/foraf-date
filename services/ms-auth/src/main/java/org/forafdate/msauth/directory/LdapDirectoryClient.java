package org.forafdate.msauth.directory;

import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import javax.naming.AuthenticationException;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NamingException;
import javax.naming.PartialResultException;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Authenticates staff with an LDAP simple bind and reads their groups with that same session, so
 * no service account is needed. In Active Directory the bind name is the user principal name
 * (user@domain); other servers use a distinguished name template.
 */
@Component
public class LdapDirectoryClient implements DirectoryClient {

    private static final Logger log = LoggerFactory.getLogger(LdapDirectoryClient.class);
    private static final Pattern SAFE_USERNAME = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    // Sub-codes that Active Directory reports in the bind error message.
    private static final String AD_ACCOUNT_DISABLED = "data 533";

    private final List<String> urls;
    private final String bindTemplate;
    private final String searchBase;
    private final String userFilter;
    private final String groupFilter;

    public LdapDirectoryClient(
            @Value("${auth.ldap.urls:}") List<String> urls,
            @Value("${auth.ldap.bind-template:{0}@foraf.local}") String bindTemplate,
            @Value("${auth.ldap.search-base:DC=foraf,DC=local}") String searchBase,
            @Value("${auth.ldap.user-filter:(sAMAccountName={0})}") String userFilter,
            @Value("${auth.ldap.group-filter:(member={0})}") String groupFilter) {
        this.urls = urls.stream().map(String::trim).filter(url -> !url.isEmpty()).toList();
        this.bindTemplate = bindTemplate;
        this.searchBase = searchBase;
        this.userFilter = userFilter;
        this.groupFilter = groupFilter;
    }

    @Override
    public DirectoryIdentity authenticate(String username, String password) {
        if (username == null || !SAFE_USERNAME.matcher(username).matches()
                || password == null || password.isEmpty()) {
            throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.INVALID_CREDENTIALS);
        }
        if (urls.isEmpty()) {
            throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.UNAVAILABLE);
        }
        DirectoryAuthenticationException failure = null;
        for (String url : urls) {
            try {
                return authenticateAgainst(url, username, password);
            } catch (DirectoryAuthenticationException exception) {
                if (exception.reason() != DirectoryAuthenticationException.Reason.UNAVAILABLE) {
                    throw exception;
                }
                failure = exception;
            }
        }
        throw failure;
    }

    private DirectoryIdentity authenticateAgainst(String url, String username, String password) {
        DirContext context = null;
        try {
            context = new InitialDirContext(environment(url, bindTemplate.replace("{0}", username), password));
            return new DirectoryIdentity(username, groupsOf(context, username));
        } catch (AuthenticationException exception) {
            String message = exception.getMessage() == null ? "" : exception.getMessage();
            throw new DirectoryAuthenticationException(
                    message.contains(AD_ACCOUNT_DISABLED)
                            ? DirectoryAuthenticationException.Reason.ACCOUNT_DISABLED
                            : DirectoryAuthenticationException.Reason.INVALID_CREDENTIALS,
                    exception);
        } catch (NamingException exception) {
            log.warn("The directory request to {} failed: {}: {}", url,
                    exception.getClass().getSimpleName(), exception.getMessage());
            throw new DirectoryAuthenticationException(
                    DirectoryAuthenticationException.Reason.UNAVAILABLE, exception);
        } finally {
            close(context);
        }
    }

    private Set<String> groupsOf(DirContext context, String username) throws NamingException {
        SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        controls.setReturningAttributes(new String[] {"cn"});
        controls.setCountLimit(5);

        String userDn = firstDn(context.search(searchBase, userFilter, new Object[] {username}, controls));
        if (userDn == null) {
            return Set.of();
        }
        controls.setCountLimit(0);
        return commonNames(context.search(searchBase, groupFilter, new Object[] {userDn}, controls));
    }

    /**
     * Active Directory ends a search that starts at the domain root with continuation references to other
     * partitions, and JNDI reports them as a PartialResultException once the entries are read. The entries
     * read before it are complete, so it only marks the end of the results.
     */
    static Set<String> commonNames(NamingEnumeration<SearchResult> results) throws NamingException {
        Set<String> names = new HashSet<>();
        try {
            while (results.hasMore()) {
                var cn = results.next().getAttributes().get("cn");
                if (cn != null && cn.get() != null) {
                    names.add(cn.get().toString());
                }
            }
        } catch (PartialResultException endOfEntries) {
            // Only continuation references are left.
        } finally {
            results.close();
        }
        return names;
    }

    private static String firstDn(NamingEnumeration<SearchResult> results) throws NamingException {
        try {
            return results.hasMore() ? results.next().getNameInNamespace() : null;
        } catch (PartialResultException onlyReferences) {
            return null;
        } finally {
            results.close();
        }
    }

    private static Hashtable<String, Object> environment(String url, String principal, String password) {
        Hashtable<String, Object> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        environment.put(Context.PROVIDER_URL, url);
        environment.put(Context.SECURITY_AUTHENTICATION, "simple");
        environment.put(Context.SECURITY_PRINCIPAL, principal);
        environment.put(Context.SECURITY_CREDENTIALS, password);
        environment.put("com.sun.jndi.ldap.connect.timeout", "3000");
        environment.put("com.sun.jndi.ldap.read.timeout", "5000");
        return environment;
    }

    private static void close(DirContext context) {
        if (context == null) {
            return;
        }
        try {
            context.close();
        } catch (NamingException ignored) {
            // Nothing left to release.
        }
    }
}
