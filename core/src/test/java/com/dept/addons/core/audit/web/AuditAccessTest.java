package com.dept.addons.core.audit.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.jcr.Node;
import javax.jcr.PropertyType;
import javax.jcr.Repository;
import javax.jcr.RepositoryException;
import javax.jcr.Session;
import javax.jcr.SimpleCredentials;
import javax.jcr.Value;
import javax.jcr.nodetype.NodeDefinitionTemplate;
import javax.jcr.nodetype.NodeTypeManager;
import javax.jcr.nodetype.NodeTypeTemplate;
import org.apache.jackrabbit.api.JackrabbitSession;
import org.apache.jackrabbit.api.JackrabbitWorkspace;
import org.apache.jackrabbit.api.security.JackrabbitAccessControlList;
import org.apache.jackrabbit.api.security.user.Group;
import org.apache.jackrabbit.api.security.user.UserManager;
import org.apache.jackrabbit.commons.jackrabbit.authorization.AccessControlUtils;
import org.apache.jackrabbit.oak.jcr.Jcr;
import org.apache.sling.api.resource.ResourceResolver;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/**
 * The access rules of both shipped repoinit files on a real repository (in memory), applied to the groups they name, with
 * broad rights a client may have given everybody who works in AEM added on top. Repoinit itself does not run here: its
 * "set ACL" rules are applied through the repository's access control API, in the order of the file.
 */
class AuditAccessTest {

    private static final String CONFIGS = "../ui.config/src/main/content/jcr_root/apps/dept-addons/osgiconfig/config.author/"
            + "org.apache.sling.jcr.repoinit.RepositoryInitializer~dept-addons-audit-author-";
    private static final String RUN = "/var/dept-addons/audit/runs/r1";
    private static final String REPORT = RUN + "/Component-Audit-brand-a-2026-11-30.xlsx";
    private static final String SETTINGS = "/conf/dept-addons/component-audit";

    private static final Map<String, Repository> REPOSITORIES = new HashMap<String, Repository>();
    private static final List<Session> OPEN = new ArrayList<Session>();

    @BeforeAll
    static void repositories() throws Exception {
        for (String flavour : new String[] {"aemaacs", "aemams"}) {
            REPOSITORIES.put(flavour, repository(flavour));
        }
    }

    @AfterAll
    static void close() {
        for (Session session : OPEN) {
            session.logout();
        }
    }

    private static Repository repository(String flavour) throws RepositoryException, IOException {
        Repository repository = new Jcr().createRepository();
        Session admin = repository.login(new SimpleCredentials("admin", "admin".toCharArray()));
        OPEN.add(admin);
        slingFolder(admin);
        // AEM's own privilege, which this repository does not bring
        admin.getWorkspace().getNamespaceRegistry().registerNamespace("crx", "http://www.day.com/crx/1.0");
        ((JackrabbitWorkspace) admin.getWorkspace()).getPrivilegeManager().registerPrivilege("crx:replicate", false, new String[0]);
        for (String path : new String[] {"/apps/dept-addons/consoles/audit-api", "/apps/dept-addons/consoles/component-audit",
            "/apps/dept-addons/consoles/component-library-setup", RUN + "/stage-data", "/var/dept-addons/audit/incidents",
            "/var/dept-addons/audit/gate", "/var/dept-addons/audit/control", "/var/dept-addons/audit/access",
            "/var/dept-addons/audit/access-technical", "/var/dept-addons/audit/access-business", SETTINGS + "/settings",
            "/var/taskmanagement", "/conf/dept-addons/component-audit", "/content/site"}) {
            create(admin, path);
        }
        admin.getNode(RUN).setProperty("audit.contentRoots", new String[] {"/content/site"});
        for (String path : new String[] {REPORT, RUN + "/analysis.json.gz", RUN + "/summary.json.gz",
            RUN + "/settings.json.gz"}) {
            file(admin, path);
        }
        UserManager users = ((JackrabbitSession) admin).getUserManager();
        Group authors = users.createGroup("authors");
        for (String role : new String[] {"admins", "tech", "business"}) {
            Group group = users.createGroup("dept-addons-audit-" + role);
            group.addMember(users.createUser(role, role));
            authors.addMember(users.getAuthorizable(role));
        }
        authors.addMember(users.createUser("author", "author"));
        admin.save();
        // what a client may have granted to everybody who works in AEM
        allow(admin, "/var", authors.getPrincipal(), "jcr:read");
        allow(admin, "/content", authors.getPrincipal(), "jcr:read", "rep:write");
        apply(admin, flavour);
        admin.save();
        return repository;
    }

    /** The sling:Folder type, which this repository does not bring. */
    @SuppressWarnings("unchecked")
    private static void slingFolder(Session session) throws RepositoryException {
        session.getWorkspace().getNamespaceRegistry().registerNamespace("sling", "http://sling.apache.org/jcr/sling/1.0");
        NodeTypeManager types = session.getWorkspace().getNodeTypeManager();
        NodeTypeTemplate folder = types.createNodeTypeTemplate();
        folder.setName("sling:Folder");
        folder.setDeclaredSuperTypeNames(new String[] {"nt:folder"});
        NodeDefinitionTemplate children = types.createNodeDefinitionTemplate();
        children.setName("*");
        children.setRequiredPrimaryTypeNames(new String[] {"nt:base"});
        children.setDefaultPrimaryTypeName("sling:Folder");
        folder.getNodeDefinitionTemplates().add(children);
        types.registerNodeType(folder, false);
    }

    private static void create(Session session, String path) throws RepositoryException {
        Node node = session.getRootNode();
        for (String name : path.substring(1).split("/")) {
            // the same types as on an instance
            String type = "runs".equals(name) || "stage-data".equals(name) ? "sling:Folder" : "nt:unstructured";
            node = node.hasNode(name) ? node.getNode(name) : node.addNode(name, type);
        }
    }

    private static void file(Session session, String path) throws RepositoryException {
        int at = path.lastIndexOf('/');
        Node file = session.getNode(path.substring(0, at)).addNode(path.substring(at + 1), "nt:file");
        Node content = file.addNode("jcr:content", "nt:resource");
        content.setProperty("jcr:data", session.getValueFactory().createBinary(new ByteArrayInputStream(new byte[] {1})));
    }

    private static void allow(Session session, String path, java.security.Principal who, String... privileges)
            throws RepositoryException {
        JackrabbitAccessControlList list = AccessControlUtils.getAccessControlList(session, path);
        list.addEntry(who, AccessControlUtils.privilegesFromNames(session, privileges), true);
        session.getAccessControlManager().setPolicy(path, list);
    }

    /** The "set ACL for" scripts of the file, except the service user's. */
    private static void apply(Session session, String flavour) throws RepositoryException, IOException {
        String json = new String(Files.readAllBytes(Paths.get(CONFIGS + flavour + ".cfg.json")), StandardCharsets.UTF_8);
        Pattern rule = Pattern.compile("^\\s*(allow|deny) (\\S+) on (\\S+)((?: restriction\\([^)]*\\))*)\\s*$");
        Pattern restriction = Pattern.compile("restriction\\(([^)]*)\\)");
        for (JsonElement script : new JsonParser().parse(json).getAsJsonObject().getAsJsonArray("scripts")) {
            String[] lines = script.getAsString().split("\n");
            if (!lines[0].startsWith("set ACL for ") || lines[0].endsWith("dept-addons-audit-service")) {
                continue;
            }
            for (String name : lines[0].substring("set ACL for ".length()).split(",")) {
                java.security.Principal principal = "everyone".equals(name)
                        ? ((JackrabbitSession) session).getPrincipalManager().getEveryone()
                        : ((JackrabbitSession) session).getUserManager().getAuthorizable(name).getPrincipal();
                for (int i = 1; i < lines.length - 1; i++) {
                    Matcher line = rule.matcher(lines[i]);
                    assertTrue(line.matches(), lines[i]);
                    for (String path : line.group(3).split(",")) {
                        Map<String, Value> single = new HashMap<String, Value>();
                        Map<String, Value[]> many = new HashMap<String, Value[]>();
                        Matcher r = restriction.matcher(line.group(4));
                        while (r.find()) {
                            String[] parts = r.group(1).split(",");
                            if ("rep:glob".equals(parts[0])) {
                                single.put(parts[0], session.getValueFactory().createValue(parts.length > 1 ? parts[1] : ""));
                            } else {
                                Value[] values = new Value[parts.length - 1];
                                for (int v = 1; v < parts.length; v++) {
                                    values[v - 1] = session.getValueFactory().createValue(parts[v], PropertyType.NAME);
                                }
                                many.put(parts[0], values);
                            }
                        }
                        JackrabbitAccessControlList list = AccessControlUtils.getAccessControlList(session, path);
                        list.addEntry(principal, AccessControlUtils.privilegesFromNames(session, line.group(2).split(",")),
                                "allow".equals(line.group(1)), single, many);
                        session.getAccessControlManager().setPolicy(path, list);
                    }
                }
            }
        }
    }

    private static Session as(String flavour, String user) throws RepositoryException {
        Session session = REPOSITORIES.get(flavour).login(new SimpleCredentials(user, user.toCharArray()));
        OPEN.add(session);
        return session;
    }

    private static boolean downloads(Session session, String file) throws RepositoryException {
        return session.nodeExists(file) && session.propertyExists(file + "/jcr:content/jcr:data");
    }

    private static Access access(Session session) {
        ResourceResolver resolver = Mockito.mock(ResourceResolver.class);
        Mockito.when(resolver.adaptTo(Session.class)).thenReturn(session);
        return Access.of(resolver);
    }

    @ParameterizedTest
    @ValueSource(strings = {"aemaacs", "aemams"})
    void administratorsAndDevelopersDownloadTheReportAndBusinessReadersNoFile(String flavour) throws RepositoryException {
        assertTrue(downloads(as(flavour, "tech"), REPORT));
        assertTrue(downloads(as(flavour, "admins"), REPORT));
        assertFalse(as(flavour, "business").nodeExists(REPORT));
        // read access that a client gave on /var does not reach the audit's folder
        assertFalse(downloads(as(flavour, "author"), REPORT));
        assertFalse(as(flavour, "author").nodeExists("/var/dept-addons/audit/runs"));
        // a report file is read without any right on the folders above it, so none is given
        for (String above : new String[] {"/var/dept-addons/audit", "/var/dept-addons/audit/runs", RUN}) {
            assertFalse(as(flavour, "business").nodeExists(above), above);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"aemaacs", "aemams"})
    void runRecordsStoredResultsAndSettingsStayClosed(String flavour) throws RepositoryException {
        for (String user : new String[] {"admins", "tech", "business"}) {
            Session session = as(flavour, user);
            assertFalse(session.propertyExists(RUN + "/audit.contentRoots"), user);
            for (String file : new String[] {"/analysis.json.gz", "/summary.json.gz", "/settings.json.gz"}) {
                assertFalse(session.propertyExists(RUN + file + "/jcr:content/jcr:data"), user + file);
            }
            assertFalse(session.nodeExists(RUN + "/analysis.json.gz"), user);
            assertFalse(session.nodeExists("/var/dept-addons/audit/gate"), user);
            assertEquals("admins".equals(user), session.nodeExists(SETTINGS + "/settings"), user);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"aemaacs", "aemams"})
    void theRepositoryTellsTheRolesApart(String flavour) throws RepositoryException {
        Access admin = access(as(flavour, "admins"));
        assertTrue(admin.admin && admin.technical() && admin.businessFile());
        Access tech = access(as(flavour, "tech"));
        assertTrue(!tech.admin && tech.technical() && !tech.businessFile());
        Access business = access(as(flavour, "business"));
        assertTrue(!business.admin && !business.technical() && business.businessFile());
        assertFalse(access(as(flavour, "author")).any());
        for (String user : new String[] {"admins", "tech", "business"}) {
            assertTrue(as(flavour, user).hasPermission(Access.ANY, Session.ACTION_READ), user);
        }
        assertFalse(as(flavour, "author").hasPermission(Access.ANY, Session.ACTION_READ));
    }

    @Test
    void theConsoleNodesAreReadableByTheThreeGroups() throws RepositoryException {
        for (String user : new String[] {"admins", "tech", "business"}) {
            Session session = as("aemaacs", user);
            assertTrue(session.nodeExists("/apps/dept-addons/consoles/component-audit"), user);
            assertTrue(session.nodeExists("/apps/dept-addons/consoles/audit-api"), user);
            assertFalse(session.nodeExists("/apps/dept-addons/consoles/component-library-setup"), user);
        }
    }
}
