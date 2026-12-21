package org.forafdate.msauth.directory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import javax.naming.AuthenticationException;
import javax.naming.InvalidNameException;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import javax.naming.NoPermissionException;
import javax.naming.PartialResultException;
import javax.naming.directory.Attributes;
import javax.naming.directory.BasicAttributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import javax.naming.ldap.LdapName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Authenticates staff with an LDAP simple bind and reads their groups with that same session, so
 * no service account is needed. In Active Directory the bind name is the user principal name
 * (user@domain); other servers use a distinguished name template.
 *
 * <p>An administrator lists and enables or disables accounts the same way: the directory is bound
 * as that administrator for the one operation, so their own rights in the directory decide what is
 * allowed and their password is never kept.
 */
@Component
public class LdapDirectoryClient implements DirectoryClient {

    private static final Logger log = LoggerFactory.getLogger(LdapDirectoryClient.class);
    private static final Pattern SAFE_USERNAME = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    // Sub-codes that Active Directory reports in the bind error message.
    private static final String AD_ACCOUNT_DISABLED = "data 533";
    private static final String ACCOUNT_CONTROL = "userAccountControl";
    // Bit of userAccountControl that marks a disabled account.
    private static final int ACCOUNT_DISABLE_FLAG = 0x2;
    private static final int NORMAL_ACCOUNT = 0x200;

    private final List<String> urls;
    private final String bindTemplate;
    private final String searchBase;
    private final String userFilter;
    private final String usernameAttribute;
    private final String groupFilter;
    private final String serviceUsername;
    private final String servicePassword;

    public LdapDirectoryClient(
            @Value("${auth.ldap.urls:}") List<String> urls,
            @Value("${auth.ldap.bind-template:{0}@foraf.local}") String bindTemplate,
            @Value("${auth.ldap.search-base:DC=foraf,DC=local}") String searchBase,
            @Value("${auth.ldap.user-filter:(sAMAccountName={0})}") String userFilter,
            @Value("${auth.ldap.group-filter:(member={0})}") String groupFilter,
            @Value("${auth.ldap.username-attribute:sAMAccountName}") String usernameAttribute,
            @Value("${auth.ldap.service-username:}") String serviceUsername,
            @Value("${auth.ldap.service-password:}") String servicePassword) {
        this.urls = urls.stream().map(String::trim).filter(url -> !url.isEmpty()).toList();
        this.bindTemplate = bindTemplate;
        this.searchBase = searchBase;
        this.userFilter = userFilter;
        this.groupFilter = groupFilter;
        this.usernameAttribute = usernameAttribute;
        this.serviceUsername = serviceUsername;
        this.servicePassword = servicePassword;
    }

    @Override
    public DirectoryIdentity authenticate(String username, String password) {
        return withDirectory(username, password, context -> {
            String userDn = userDn(context, username);
            if (userDn == null) {
                return new DirectoryIdentity(username, Set.of());
            }
            // Active Directory refuses the bind of a disabled account; other servers answer here.
            if (isDisabled(context, userDn)) {
                throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.ACCOUNT_DISABLED);
            }
            return new DirectoryIdentity(username, groupsOf(context, userDn));
        });
    }

    @Override
    public List<StaffAccount> listStaff(String administrator, String password, Collection<String> groups) {
        return withDirectory(administrator, password, context -> {
            Map<String, StaffAccount> accounts = new LinkedHashMap<>();
            for (String group : groups) {
                for (String memberDn : memberDns(context, group)) {
                    StaffAccount account = accounts.get(memberDn.toLowerCase(Locale.ROOT));
                    if (account == null) {
                        account = readAccount(context, memberDn);
                    }
                    if (account != null) {
                        Set<String> allGroups = new HashSet<>(account.groups());
                        allGroups.add(group);
                        accounts.put(memberDn.toLowerCase(Locale.ROOT), new StaffAccount(
                                account.username(), account.displayName(), allGroups, account.enabled()));
                    }
                }
            }
            return new ArrayList<>(accounts.values());
        });
    }

    @Override
    public void setEnabled(String administrator, String password, String username, boolean enabled) {
        if (!SAFE_USERNAME.matcher(username == null ? "" : username).matches()) {
            throw new DirectoryAuthenticationException(DirectoryAuthenticationException.Reason.INVALID_CREDENTIALS);
        }
        withDirectory(administrator, password, context -> {
            String userDn = userDn(context, username);
            if (userDn == null) {
                // The caller has just read the account from the directory; it can only be gone by now.
                return null;
            }
            int current = accountControl(context, userDn);
            int wanted = enabled ? current & ~ACCOUNT_DISABLE_FLAG : current | ACCOUNT_DISABLE_FLAG;
            if (wanted != current) {
                context.modifyAttributes(new LdapName(userDn), DirContext.REPLACE_ATTRIBUTE,
                        new BasicAttributes(ACCOUNT_CONTROL, Integer.toString(wanted)));
            }
            return null;
        });
    }

    @Override
    public Optional<StaffAccount> findStaff(String username) {
        return withDirectory(serviceUsername, servicePassword, context -> {
            String userDn = userDn(context, username);
            StaffAccount account = userDn == null ? null : readAccount(context, userDn);
            if (account == null) {
                return Optional.<StaffAccount>empty();
            }
            return Optional.of(new StaffAccount(account.username(), account.displayName(),
                    groupsOf(context, userDn), account.enabled()));
        });
    }

    @Override
    public Optional<String> usernameOfMember(String memberDn) {
        return withDirectory(serviceUsername, servicePassword, context -> {
            try {
                return Optional.ofNullable(readAccount(context, memberDn)).map(StaffAccount::username);
            } catch (InvalidNameException malformed) {
                return Optional.<String>empty();
            }
        });
    }

    /** Work done with a directory session that is bound as the person who asks for it. */
    @FunctionalInterface
    private interface DirectoryWork<T> {
        T run(DirContext context) throws NamingException;
    }

    private <T> T withDirectory(String username, String password, DirectoryWork<T> work) {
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
                return runAgainst(url, username, password, work);
            } catch (DirectoryAuthenticationException exception) {
                if (exception.reason() != DirectoryAuthenticationException.Reason.UNAVAILABLE) {
                    throw exception;
                }
                failure = exception;
            }
        }
        throw failure;
    }

    private <T> T runAgainst(String url, String username, String password, DirectoryWork<T> work) {
        DirContext context = null;
        try {
            context = new InitialDirContext(environment(url, bindTemplate.replace("{0}", username), password));
            return work.run(context);
        } catch (AuthenticationException exception) {
            String message = exception.getMessage() == null ? "" : exception.getMessage();
            throw new DirectoryAuthenticationException(
                    message.contains(AD_ACCOUNT_DISABLED)
                            ? DirectoryAuthenticationException.Reason.ACCOUNT_DISABLED
                            : DirectoryAuthenticationException.Reason.INVALID_CREDENTIALS,
                    exception);
        } catch (NoPermissionException exception) {
            throw new DirectoryAuthenticationException(
                    DirectoryAuthenticationException.Reason.PERMISSION_DENIED, exception);
        } catch (NamingException exception) {
            log.warn("The directory request to {} failed: {}: {}", url,
                    exception.getClass().getSimpleName(), exception.getMessage());
            throw new DirectoryAuthenticationException(
                    DirectoryAuthenticationException.Reason.UNAVAILABLE, exception);
        } finally {
            close(context);
        }
    }

    private String userDn(DirContext context, String username) throws NamingException {
        SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        controls.setReturningAttributes(new String[] {"cn"});
        controls.setCountLimit(5);
        return firstDn(context.search(searchBase, userFilter, new Object[] {username}, controls));
    }

    private Set<String> groupsOf(DirContext context, String userDn) throws NamingException {
        SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        controls.setReturningAttributes(new String[] {"cn"});
        return commonNames(context.search(searchBase, groupFilter, new Object[] {userDn}, controls));
    }

    private List<String> memberDns(DirContext context, String group) throws NamingException {
        SearchControls controls = new SearchControls();
        controls.setSearchScope(SearchControls.SUBTREE_SCOPE);
        controls.setReturningAttributes(new String[] {"member"});
        controls.setCountLimit(5);
        List<String> dns = new ArrayList<>();
        NamingEnumeration<SearchResult> results =
                context.search(searchBase, "(&(cn={0})(member=*))", new Object[] {group}, controls);
        try {
            while (results.hasMore()) {
                var member = results.next().getAttributes().get("member");
                if (member != null) {
                    NamingEnumeration<?> values = member.getAll();
                    while (values.hasMore()) {
                        dns.add(values.next().toString());
                    }
                }
            }
        } catch (PartialResultException endOfEntries) {
            // Only continuation references are left.
        } finally {
            results.close();
        }
        return dns;
    }

    private StaffAccount readAccount(DirContext context, String dn) throws NamingException {
        Attributes attributes;
        try {
            attributes = context.getAttributes(new LdapName(dn),
                    new String[] {usernameAttribute, "cn", ACCOUNT_CONTROL});
        } catch (NameNotFoundException removed) {
            return null;
        }
        var username = attributes.get(usernameAttribute);
        if (username == null || username.get() == null) {
            // A nested group or another kind of object, not a staff account.
            return null;
        }
        var cn = attributes.get("cn");
        String displayName = cn != null && cn.get() != null ? cn.get().toString() : username.get().toString();
        return new StaffAccount(username.get().toString(), displayName, Set.of(), !isDisabled(attributes));
    }

    private boolean isDisabled(DirContext context, String userDn) throws NamingException {
        return (accountControl(context, userDn) & ACCOUNT_DISABLE_FLAG) != 0;
    }

    private static boolean isDisabled(Attributes attributes) throws NamingException {
        return (accountControl(attributes) & ACCOUNT_DISABLE_FLAG) != 0;
    }

    private int accountControl(DirContext context, String userDn) throws NamingException {
        return accountControl(context.getAttributes(new LdapName(userDn), new String[] {ACCOUNT_CONTROL}));
    }

    private static int accountControl(Attributes attributes) throws NamingException {
        var control = attributes.get(ACCOUNT_CONTROL);
        if (control == null || control.get() == null) {
            return NORMAL_ACCOUNT;
        }
        try {
            return Integer.parseInt(control.get().toString().trim());
        } catch (NumberFormatException malformed) {
            return NORMAL_ACCOUNT;
        }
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
