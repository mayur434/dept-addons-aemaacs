package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.job.AuditHousekeepingJob;
import com.dept.addons.core.audit.mail.EmailBusinessSummaryProcess;
import com.dept.addons.core.audit.settings.AuditSettingsStore;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The guardrails of the scope document that can be checked from the sources: breaking one fails the build. */
class AuditBuildGuardsTest {

    private static final Path SOURCES = Paths.get("src/main/java/com/dept/addons/core/audit");
    private static final Path CONFIGS = Paths.get("../ui.config/src/main/content/jcr_root/apps/dept-addons/osgiconfig");

    private static List<Path> files(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile).collect(Collectors.toList());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    @Test
    void theAuditNeverReplicatesAndAddsNoRequestFilter() throws IOException {
        List<Path> sources = files(SOURCES);
        assertFalse(sources.isEmpty());
        for (Path file : sources) {
            String text = read(file);
            assertFalse(text.contains("com.day.cq.replication.Replicator"), file + " must not publish anything");
            assertFalse(text.contains("javax.servlet.Filter"), file + " must not add a request filter");
        }
    }

    @Test
    void everyOsgiComponentNeedsAConfigurationSoNothingStartsOnPublish() throws IOException {
        for (Path file : files(SOURCES)) {
            String text = read(file);
            if (text.contains("@Component(")) {
                assertTrue(text.contains("configurationPolicy = ConfigurationPolicy.REQUIRE"), file + " must require a configuration");
            }
        }
    }

    @Test
    void auditConfigurationsExistOnlyForAuthor() throws IOException {
        int found = 0;
        for (Path file : files(CONFIGS)) {
            String name = file.getFileName().toString();
            if (name.contains("com.dept.addons.core.audit") || name.contains("dept-addons-audit")) {
                found++;
                String folder = file.getParent().getFileName().toString();
                assertTrue(folder.equals("config.author") || folder.startsWith("config.author."), file + " is not Author only");
            }
        }
        assertTrue(found > 0);
    }

    @Test
    void theAddOnShipsSwitchedOffAndTheEnvironmentTurnsItOn() throws IOException {
        JsonObject config = json("config.author/com.dept.addons.core.audit.AuditStatus.cfg.json");
        assertEquals("$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]", config.get("enabled").getAsString());
    }

    @Test
    void theRunLimitsAreTheAgreedOnesAndFixedInVersionControl() throws IOException {
        // production is held back; every other Author, with or without an environment run mode, gets ten
        assertLimit("config.author.prod", 1, 72);
        assertLimit("config.author", 10, 24);
        for (String testing : new String[] {"config.author.stage", "config.author.dev", "config.author.rde", "config.author.sdk"}) {
            assertLimit(testing, 10, 24);
            assertHours(testing, 0, 24);
        }
        // production schedules at night only; any other Author at any time
        assertHours("config.author.prod", 0, 9);
        assertHours("config.author", 0, 24);
    }

    /** In a queue configuration a topic ending in * covers every subpackage, so a broad pattern would take another add-on's jobs. */
    @Test
    void noOtherJobQueueTakesTheAuditJobs() throws IOException {
        for (Path file : files(CONFIGS)) {
            String name = file.getFileName().toString();
            if (!name.contains("QueueConfiguration") || name.contains("dept-addons-audit")) {
                continue;
            }
            for (JsonElement topic : json(CONFIGS.relativize(file).toString()).getAsJsonArray("queue.topics")) {
                String pattern = topic.getAsString();
                boolean wildcard = pattern.endsWith("*") || pattern.endsWith(".");
                String prefix = wildcard ? pattern.substring(0, pattern.length() - 1) : pattern;
                for (AuditStage stage : AuditStage.values()) {
                    assertFalse(wildcard ? stage.getTopic().startsWith(prefix) : stage.getTopic().equals(prefix),
                            name + " would take the audit job " + stage.getTopic());
                }
            }
        }
    }

    @Test
    void everyComponentInventoryTopicStaysInsideItsOwnQueue() throws IOException {
        Pattern literal = Pattern.compile("\"(dept/addons/[^\"]*)\"");
        int found = 0;
        for (Path file : files(SOURCES.resolveSibling("inventory"))) {
            Matcher m = literal.matcher(read(file));
            while (m.find()) {
                found++;
                assertTrue(m.group(1).startsWith("dept/addons/componentinventory/"), file + " uses the topic " + m.group(1));
            }
        }
        assertTrue(found > 0);
    }

    @Test
    void everyComponentHasItsConfigurationForAuthor() throws IOException {
        int components = 0;
        for (Path file : files(SOURCES)) {
            if (read(file).contains("@Component(")) {
                components++;
                String relative = SOURCES.relativize(file).toString().replace(".java", "").replace(File.separatorChar, '.');
                Path config = CONFIGS.resolve("config.author/com.dept.addons.core.audit." + relative + ".cfg.json");
                if (read(file).contains("factory = true")) {
                    // a factory component is a project's to configure: none ships, so nothing repeats by itself
                    for (Path shipped : files(CONFIGS)) {
                        String name = shipped.getFileName().toString();
                        String pid = "com.dept.addons.core.audit." + relative;
                        assertFalse(name.startsWith(pid + "~") || name.startsWith(pid + "-") || name.startsWith(pid + ".cfg"),
                                shipped + " must not be shipped");
                    }
                } else {
                    assertTrue(Files.isRegularFile(config), "missing " + config);
                }
            }
        }
        assertTrue(components >= 6);
    }

    @Test
    void theStageJobTakesExactlyTheStageTopics() throws IOException {
        String source = read(SOURCES.resolve("job/AuditStageJob.java"));
        Matcher m = Pattern.compile("\"job\\.topics=([^\"]+)\"").matcher(source);
        Set<String> listed = new HashSet<String>();
        while (m.find()) {
            listed.add(m.group(1));
        }
        Set<String> stages = new HashSet<String>();
        for (AuditStage stage : AuditStage.values()) {
            stages.add(stage.getTopic());
        }
        assertEquals(stages, listed);
    }

    @Test
    void theAuditQueueIsOrderedLowPriorityAndTakesEveryAuditJob() throws IOException {
        JsonObject queue = json("config.author/org.apache.sling.event.jobs.QueueConfiguration~dept-addons-audit.cfg.json");
        assertEquals("ORDERED", queue.get("queue.type").getAsString());
        assertEquals("MIN", queue.get("queue.priority").getAsString());
        assertFalse(queue.get("queue.keepJobs").getAsBoolean());
        String pattern = queue.getAsJsonArray("queue.topics").get(0).getAsString();
        String prefix = pattern.substring(0, pattern.length() - 1);
        for (AuditStage stage : AuditStage.values()) {
            assertTrue(stage.getTopic().startsWith(prefix), stage.getTopic());
        }
        assertTrue(AuditHousekeepingJob.TOPIC.startsWith(prefix));
        assertTrue("dept/addons/audit/repeat".startsWith(prefix));
    }

    /** One repoinit per flavour; ui.config packages the one the root pom names (see ui.config/pom.xml). */
    private static final String CLOUD = "aemaacs";
    private static final String SIXFIVE = "aemams";
    private static final String REPOINIT = "config.author/org.apache.sling.jcr.repoinit.RepositoryInitializer~dept-addons-audit-author-";
    private static final String SERVICE = "dept-addons-audit-service";

    @Test
    void thereIsOneAuditRepoinitPerFlavourAndTheBuildPicksOne() throws IOException {
        Set<String> shipped = new HashSet<String>();
        for (Path file : files(CONFIGS)) {
            String name = file.getFileName().toString();
            if (name.contains("RepositoryInitializer") && name.contains("dept-addons-audit")) {
                shipped.add(CONFIGS.relativize(file).toString().replace('\\', '/'));
            }
        }
        assertEquals(new HashSet<String>(Arrays.asList(REPOINIT + CLOUD + ".cfg.json", REPOINIT + SIXFIVE + ".cfg.json")), shipped);
        String build = read(Paths.get("../ui.config/pom.xml"));
        assertTrue(build.contains("<exclude>%regex[.*~dept-addons-audit-author-(?!${flavour}\\.cfg\\.json).*]</exclude>"),
                "the package must leave out the other flavour's repoinit");
        assertTrue(build.contains("<requireFilesExist>") && build.contains("-audit-author-${flavour}.cfg.json</file>"),
                "a flavour without a repoinit must stop the build");
        // the flavour and the platform API of the root pom belong together
        String root = read(Paths.get("../pom.xml"));
        String flavour = element(root, "flavour");
        assertTrue(flavour.equals(CLOUD) || flavour.equals(SIXFIVE), flavour);
        assertEquals(flavour.equals(CLOUD) ? "aem-sdk-api" : "uber-jar", element(root, "aem.api.artifactId"));
    }

    @Test
    void theServiceUserCannotPublishOrChangeContent() throws IOException {
        for (String flavour : new String[] {CLOUD, SIXFIVE}) {
            List<String> scripts = scripts(flavour);
            for (String script : scripts) {
                for (Rule rule : rules(script)) {
                    // replication is only ever named to forbid it
                    assertFalse(rule.effect.equals("allow") && rule.privileges.contains("crx:replicate"), flavour + ": " + script);
                }
            }
            Map<String, Set<String>> allowed = serviceUserRules(scripts, "allow");
            assertFalse(allowed.isEmpty(), flavour);
            for (Map.Entry<String, Set<String>> rule : allowed.entrySet()) {
                if (!rule.getValue().equals(Collections.singleton("jcr:read"))) {
                    String path = rule.getKey();
                    assertEquals(new HashSet<String>(Arrays.asList("jcr:read", "rep:write")), rule.getValue(), flavour + " " + path);
                    assertTrue(// /var/workflow/instances: starting the pause workflow creates its instance there
                            path.equals("/var/dept-addons/audit") || path.equals("/var/taskmanagement")
                                    || path.equals("/var/workflow/instances"), flavour + ": write access on " + path);
                }
            }
        }
    }

    /** No rule of either variant, for anybody, grants replication, or anything but reading under /content, /apps or /libs. */
    @Test
    void neitherRepoinitGrantsReplicationOrWritingOnContentOrCode() throws IOException {
        for (String flavour : new String[] {CLOUD, SIXFIVE}) {
            int rules = 0;
            for (String script : scripts(flavour)) {
                for (Rule rule : rules(script)) {
                    rules++;
                    if (!rule.effect.equals("allow")) {
                        continue;
                    }
                    for (String privilege : rule.privileges) {
                        assertFalse(privilege.equals("jcr:all") || privilege.equals("crx:replicate"), flavour + ": " + script);
                    }
                    for (String path : rule.paths) {
                        if (path.equals("/") || under(path, "/content") || under(path, "/apps") || under(path, "/libs")) {
                            assertTrue(rule.privileges.equals(Collections.singleton("jcr:read"))
                                    || rule.privileges.equals(Collections.singleton("rep:readNodes")), flavour + ": " + script);
                        }
                    }
                }
            }
            assertTrue(rules >= 8, flavour + " rules found: " + rules);
        }
    }

    @Test
    void bothVariantsGiveTheServiceUserTheSameAccess() throws IOException {
        Map<String, Set<String>> cloud = withoutRepeats(serviceUserRules(scripts(CLOUD), "allow"));
        assertEquals(cloud, withoutRepeats(serviceUserRules(scripts(SIXFIVE), "allow")));
        assertEquals(new HashSet<String>(Arrays.asList("/apps", "/libs", "/conf", "/content", "/var/workflow/models",
                "/var/dept-addons/audit", "/var/taskmanagement", "/var/workflow/instances")), cloud.keySet());
    }

    /** Everything that is not about the service user, its folders included, is the same on both platforms. */
    @Test
    void theVariantsDifferOnlyInHowTheServiceUserIsSetUp() throws IOException {
        List<String> cloud = scripts(CLOUD);
        List<String> sixFive = scripts(SIXFIVE);
        // platform folders that the 6.5 rules name; created there only if an instance lacks them
        assertTrue(sixFive.remove("create path (sling:Folder) /var/workflow/models"));
        assertTrue(sixFive.remove("create path (sling:Folder) /var/workflow/instances"));
        assertEquals(withoutServiceUser(cloud), withoutServiceUser(sixFive));
    }

    /** Adobe's style for service users on Cloud Service: principal-based rules, for a user under system/cq:services. */
    @Test
    void theCloudRepoinitUsesPrincipalBasedAccess() throws IOException {
        List<String> scripts = scripts(CLOUD);
        assertTrue(scripts.contains("create service user " + SERVICE + " with path system/cq:services/dept-addons"));
        assertTrue(scripts.toString().contains("set principal ACL for " + SERVICE));
        assertFalse(scripts.toString().contains("set ACL for " + SERVICE));
    }

    /**
     * AEM 6.5 has no principal-based authorization unless a client switches it on, so ordinary access rules. They can deny,
     * so the DAM, which the audit never reads, is closed to the service user.
     */
    @Test
    void the65RepoinitUsesOrdinaryAccessRulesAndClosesTheDam() throws IOException {
        List<String> scripts = scripts(SIXFIVE);
        assertTrue(scripts.contains("create service user " + SERVICE + " with path system/dept-addons"));
        assertFalse(scripts.toString().contains("principal ACL"));
        assertFalse(scripts.toString().contains("cq:services"));
        Map<String, Set<String>> denied = serviceUserRules(scripts, "deny");
        assertEquals(Collections.singletonMap("/content/dam", Collections.singleton("jcr:all")), denied);
        // the settings folder denies everyone, so the service user is allowed there by name
        assertTrue(scripts.contains("set ACL for " + SERVICE + "\n  allow jcr:read on " + AuditSettingsStore.ROOT + "\nend"));
    }

    /** One path that does not exist fails a whole repoinit script, and repoinit scripts have no order between them. */
    @Test
    void everyPathAnAccessRuleNamesExistsWhenTheRepoinitRuns() throws IOException {
        // part of every AEM Author before any package is installed
        List<String> platform = Arrays.asList("/apps", "/libs", "/conf", "/content", "/content/dam");
        for (String flavour : new String[] {CLOUD, SIXFIVE}) {
            Set<String> there = new HashSet<String>(platform);
            if (flavour.equals(CLOUD)) {
                // confirmed on the Cloud Service SDK
                there.addAll(Arrays.asList("/var/workflow/models", "/var/workflow/instances"));
            }
            for (String script : scripts(flavour)) {
                Matcher created = Pattern.compile("^create path (?:\\([^)]*\\) )?(/\\S+)").matcher(script);
                if (created.find()) {
                    for (String path = created.group(1); !path.isEmpty(); path = path.substring(0, path.lastIndexOf('/'))) {
                        there.add(path);
                    }
                }
                for (Rule rule : rules(script)) {
                    for (String path : rule.paths) {
                        assertTrue(there.contains(path), flavour + ": " + path + " is not created before: " + script);
                    }
                }
            }
        }
    }

    /** The settings hold recipient addresses and decide who is told: nobody but the audit administrators may touch them. */
    @Test
    void onlyTheAuditAdministratorsReadAndWriteTheSettings() throws IOException {
        for (String flavour : new String[] {CLOUD, SIXFIVE}) {
            List<String> scripts = scripts(flavour);
            String deny = "set ACL for everyone\n  deny jcr:all on " + AuditSettingsStore.ROOT + "\nend";
            String allow = "set ACL for dept-addons-audit-admins\n  allow jcr:read,rep:write on " + AuditSettingsStore.ROOT + "\nend";
            // in this order: a later entry on the same node wins, and the administrators are part of everyone
            assertTrue(scripts.indexOf(deny) >= 0 && scripts.indexOf(deny) < scripts.indexOf(allow), scripts.toString());
            for (String script : scripts) {
                if (!script.startsWith("set ACL for ") || script.startsWith("set ACL for " + SERVICE)) {
                    continue; // the service user's rules are checked above
                }
                for (Rule rule : rules(script)) {
                    if (rule.effect.equals("allow") && !rule.privileges.equals(Collections.singleton("jcr:read"))
                            && !rule.privileges.equals(Collections.singleton("rep:readNodes"))) {
                        assertTrue(script.startsWith("set ACL for " + ADMINS + "\n"), script);
                        for (String path : rule.paths) {
                            assertTrue(path.equals(AuditSettingsStore.ROOT) || path.equals("/var/dept-addons/audit/control"),
                                    "write access on " + path);
                        }
                    }
                }
            }
        }
        assertTrue(read(Paths.get("../ui.content/src/main/content/META-INF/vault/filter.xml"))
                .contains("<exclude pattern=\"" + AuditSettingsStore.ROOT + "(/.*)?\"/>"), "a deployment must not touch the settings");
    }

    private static final String ADMINS = "dept-addons-audit-admins";
    private static final String TECH = "dept-addons-audit-tech";
    private static final String BUSINESS = "dept-addons-audit-business";
    private static final String RUNS = "/var/dept-addons/audit/runs";

    /**
     * The one report file of a run holds technical detail: the administrators and the technical readers may read it, and
     * nothing else of a run; a business reader reads no file. Every rule that reaches the runs, whatever the file is named, is
     * this one, and it comes after everyone is denied.
     */
    @Test
    void onlyAdministratorsAndDevelopersReadTheReportFileAndNothingElseOfARun() throws IOException {
        for (String flavour : new String[] {CLOUD, SIXFIVE}) {
            List<String> scripts = scripts(flavour);
            Set<String> reaching = new HashSet<String>();
            int allowedAt = -1;
            for (int i = 0; i < scripts.size(); i++) {
                String head = scripts.get(i).split("\n", 2)[0];
                if (head.endsWith(" " + SERVICE)) {
                    continue;
                }
                for (String line : scripts.get(i).split("\n")) {
                    Matcher m = Pattern.compile("^\\s*allow (\\S+) on (/var\\S*)(?: restriction\\((.*)\\))?\\s*$").matcher(line);
                    if (m.matches() && (RUNS.startsWith(m.group(2)) || under(m.group(2), RUNS))) {
                        reaching.add(head.substring("set ACL for ".length()) + " " + m.group(1) + " " + m.group(2) + " " + m.group(3));
                        allowedAt = i;
                    }
                }
            }
            assertEquals(Collections.singleton(ADMINS + "," + TECH + " jcr:read " + RUNS + " rep:glob,/*/Component-Audit-*"),
                    reaching, flavour);
            int denied = scripts.indexOf("set ACL for everyone\n  deny jcr:all on /var/dept-addons/audit\nend");
            assertTrue(denied >= 0 && denied < allowedAt, flavour);
        }
    }

    /** The audit has nothing in Assets: the only rule that names them closes them to its service user on AEM 6.5. */
    @Test
    void theAuditCreatesNothingInAssetsAndGrantsNothingThere() throws IOException {
        for (String flavour : new String[] {CLOUD, SIXFIVE}) {
            for (String script : scripts(flavour)) {
                if (script.contains("/content/dam")) {
                    assertTrue(script.startsWith("set ACL for " + SERVICE + "\n") && script.contains("\n  deny jcr:all on /content/dam\n"),
                            flavour + ": " + script);
                    assertEquals(1, script.split("/content/dam", -1).length - 1, script);
                }
            }
        }
    }

    /** The report file holds technical detail, so an email is only text. */
    @Test
    void theEmailAttachesAndReadsNoFile() throws IOException {
        for (Path file : files(SOURCES.resolve("mail"))) {
            String text = read(file);
            for (String forbidden : new String[] {".attach(", ".embed(", "jcr:data", "MultiPartEmail", "DataSource"}) {
                assertFalse(text.contains(forbidden), file + " must not use " + forbidden);
            }
        }
    }

    private static List<String> scripts(String flavour) throws IOException {
        List<String> scripts = new ArrayList<String>();
        for (JsonElement script : json(REPOINIT + flavour + ".cfg.json").getAsJsonArray("scripts")) {
            scripts.add(script.getAsString());
        }
        return scripts;
    }

    /** One "allow ... on ..." or "deny ... on ..." line of a repoinit access rule. */
    private static final class Rule {
        final String effect;
        final Set<String> privileges;
        final List<String> paths;

        Rule(String effect, String privileges, String paths) {
            this.effect = effect;
            this.privileges = new HashSet<String>(Arrays.asList(privileges.split(",")));
            this.paths = Arrays.asList(paths.split(","));
        }
    }

    private static List<Rule> rules(String script) {
        List<Rule> rules = new ArrayList<Rule>();
        if (!script.startsWith("set ACL ") && !script.startsWith("set principal ACL ")) {
            assertFalse(script.contains(" allow "), "an access rule in a form this test does not read: " + script);
            return rules;
        }
        String[] lines = script.split("\n");
        assertEquals("end", lines[lines.length - 1].trim(), script);
        for (int i = 1; i < lines.length - 1; i++) {
            Matcher m = Pattern.compile("^\\s*(allow|deny) (\\S+) on (\\S+)(?: restriction\\(.*\\))?\\s*$").matcher(lines[i]);
            assertTrue(m.matches(), "an access rule this test does not read: " + lines[i]);
            rules.add(new Rule(m.group(1), m.group(2), m.group(3)));
        }
        return rules;
    }

    /** Path to privileges, of the service user's own allow or deny rules in either style. */
    private static Map<String, Set<String>> serviceUserRules(List<String> scripts, String effect) {
        Map<String, Set<String>> found = new HashMap<String, Set<String>>();
        for (String script : scripts) {
            String head = script.split("\n", 2)[0].trim();
            if (head.equals("set ACL for " + SERVICE) || head.equals("set principal ACL for " + SERVICE)) {
                for (Rule rule : rules(script)) {
                    if (rule.effect.equals(effect)) {
                        for (String path : rule.paths) {
                            found.computeIfAbsent(path, p -> new HashSet<String>()).addAll(rule.privileges);
                        }
                    }
                }
            } else {
                assertFalse(script.startsWith("set ") && head.contains(SERVICE), "a rule this test does not read: " + head);
            }
        }
        return found;
    }

    /** Without the rules that repeat what a folder above already grants. */
    private static Map<String, Set<String>> withoutRepeats(Map<String, Set<String>> rules) {
        Map<String, Set<String>> kept = new HashMap<String, Set<String>>(rules);
        for (Map.Entry<String, Set<String>> rule : rules.entrySet()) {
            for (Map.Entry<String, Set<String>> above : rules.entrySet()) {
                if (!rule.getKey().equals(above.getKey()) && under(rule.getKey(), above.getKey())
                        && above.getValue().containsAll(rule.getValue())) {
                    kept.remove(rule.getKey());
                }
            }
        }
        return kept;
    }

    private static List<String> withoutServiceUser(List<String> scripts) {
        return scripts.stream().filter(script -> !script.split("\n", 2)[0].contains(SERVICE)).collect(Collectors.toList());
    }

    private static boolean under(String path, String folder) {
        return path.equals(folder) || path.startsWith(folder + "/");
    }

    private static String element(String xml, String name) {
        Matcher m = Pattern.compile("<" + Pattern.quote(name) + ">([^<]*)</" + Pattern.quote(name) + ">").matcher(xml);
        assertTrue(m.find(), name);
        return m.group(1).trim();
    }

    /**
     * Not every AEM fills in $[env:...] (classic 6.5 does not), so each such setting must be one whose component stays safe
     * when the text arrives as it is. A new placeholder belongs here, with its component's behaviour tested.
     */
    @Test
    void everyEnvironmentPlaceholderStaysSafeWhenItIsNotFilledIn() throws IOException {
        Set<String> known = new HashSet<String>(Arrays.asList(
                "$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]", // off: AuditSwitchTest
                "$[env:DEPT_ADDONS_AUDIT_TIMEZONE;default=Asia/Kolkata]", // default zone: AuditPlatformTest
                "$[env:DEPT_LIBRARY_MANUAL_REFRESH_MINUTES;default=180]", // 180: ManualRefreshGuardTest
                "$[env:DEPT_LIBRARY_MAX_AGE_SECONDS;default=90000]")); // default age: CacheHeaderFilterTest
        Set<String> found = new HashSet<String>();
        for (Path file : files(CONFIGS)) {
            Matcher m = Pattern.compile("\\$\\[[^\\]]*\\]").matcher(read(file));
            while (m.find()) {
                found.add(m.group());
            }
        }
        assertEquals(known, found);
    }

    @Test
    void theCleanUpComponentStartsByItselfSoThatItsScheduleExists() throws IOException {
        assertTrue(read(SOURCES.resolve("job/AuditHousekeepingJob.java")).contains("immediate = true"),
                "a delayed component is never activated, so the clean-up would never be scheduled");
    }

    private static final Path APPS = Paths.get("../ui.apps/src/main/content/jcr_root/apps");

    private static final Path LIBRARY = APPS.resolve("dept-addons/clientlibs/audit-console");
    private static final Path CONSOLE = APPS.resolve("dept-addons/consoles/component-audit/.content.xml");

    @Test
    void theConsoleInsertsEverythingAsText() throws IOException {
        List<Path> scripts = files(LIBRARY.resolve("js"));
        List<String> listed = Files.readAllLines(LIBRARY.resolve("js.txt"), StandardCharsets.UTF_8);
        assertTrue(scripts.size() >= 2);
        for (Path file : scripts) {
            assertTrue(listed.contains(file.getFileName().toString()), file + " is not in js.txt");
            String script = read(file);
            for (String unsafe : new String[] {"innerHTML", "outerHTML", "insertAdjacentHTML", "document.write", "eval(", ".html(",
                "DOMParser", "createContextualFragment", "new Function"}) {
                assertFalse(script.contains(unsafe), "the audit console must not use " + unsafe + " in " + file);
            }
        }
    }

    /**
     * Every field of the console says what it is: its tooltip, with an example, is in one list ({@code audit.TIPS} in core.js)
     * and is used. The page itself holds no field of its own, only the hidden patterns the folder fields are made like.
     */
    @Test
    void everyFieldOfTheConsoleHasATooltipWithAnExample() throws IOException {
        String core = read(LIBRARY.resolve("js/core.js"));
        int from = core.indexOf("audit.TIPS = {");
        assertTrue(from > 0, "core.js holds the tooltips");
        Map<String, String> tips = new HashMap<String, String>();
        Matcher entry = Pattern.compile("(?m)^\\s+\"?([A-Za-z-]+)\"?: \"(.*)\",?$").matcher(core.substring(from, core.indexOf("};", from)));
        while (entry.find()) {
            tips.put(entry.group(1), entry.group(2));
        }
        StringBuilder scripts = new StringBuilder();
        for (Path file : files(LIBRARY.resolve("js"))) {
            scripts.append(read(file));
        }
        Set<String> fields = new HashSet<String>(Arrays.asList("projects", "siteFolders", "fragmentFolders", "when", "date", "time",
                "keepRuns", "keepDays", "emailEnabled", "recipients", "health", "leaveOut", "sample"));
        for (String field : fields) {
            assertTrue(scripts.toString().contains("audit.TIPS." + field), field + " has no tooltip on the console");
        }
        assertEquals(fields, tips.keySet(), "the tooltips and the fields they belong to");
        for (Map.Entry<String, String> tip : tips.entrySet()) {
            assertTrue(tip.getValue().contains("Example: "), tip.getKey() + " needs an example");
        }
        String page = read(CONSOLE);
        String patterns = page.substring(page.indexOf("<patterns"), page.indexOf("</patterns>"));
        assertTrue(patterns.contains("granite:hidden=\"{Boolean}true\""));
        assertFalse(page.replace(patterns, "").contains("/coral/foundation/form/pathfield")
                || page.replace(patterns, "").contains("fieldLabel"), "a field outside the scripts needs its own tooltip");
    }

    /** The console is rendered for the audit groups only, and Run audit and Settings for the administrators only. */
    @Test
    void theConsoleRendersForTheAuditGroupsOnly() throws IOException {
        String page = read(CONSOLE);
        assertEquals(1, page.split("path=\"/var/dept-addons/audit/access\"", -1).length - 1);
        assertEquals(3, page.split("renderconditions/privilege", -1).length - 1);
        for (String tab : new String[] {"run", "settings"}) {
            String content = page.substring(page.indexOf("<" + tab + "\n"), page.indexOf("</" + tab + ">"));
            assertTrue(content.contains("path=\"/var/dept-addons/audit/control\"")
                    && content.contains("privileges=\"[jcr:modifyProperties]\""), tab + " is for the administrators only");
        }
        assertEquals(2, page.split("path=\"/var/dept-addons/audit/control\"", -1).length - 1);
        assertFalse(page.substring(page.indexOf("<reports\n"), page.indexOf("</reports>")).contains("rendercondition"));
    }

    @Test
    void theToolsTileIsShownOnlyToPeopleWhoMayUseTheAudit() throws IOException {
        String nav = read(APPS.resolve("cq/core/content/nav/tools/dept-addons/.content.xml"));
        String tile = nav.substring(nav.indexOf("<component-audit"), nav.indexOf("</component-audit>"));
        assertTrue(tile.contains("renderconditions/privilege"));
        assertTrue(tile.contains("path=\"/var/dept-addons/audit/access\""));
        assertTrue(tile.contains("privileges=\"[jcr:read]\""));
    }

    @Test
    void theAuditUsesItsOwnAndTheSharedClientLibrariesOnly() throws IOException {
        String library = read(APPS.resolve("dept-addons/clientlibs/audit-console/.content.xml"));
        assertTrue(library.contains("categories=\"[dept-addons.audit.console]\""));
        assertTrue(library.contains("dependencies=\"[dept-addons.common.console]\""));
        assertFalse(read(CONSOLE).contains("dept-addons.console]"));
    }

    @Test
    void theAuditIndexKeepsItsRules() throws IOException {
        String index = read(APPS.resolve("../_oak_index/dept.componentAudit-custom-1/.content.xml").normalize());
        for (String needed : new String[] {"type=\"lucene\"", "compatVersion=\"{Long}2\"", "async=\"[async]\"",
                "includedPaths=\"[/content]\"", "queryPaths=\"[/content]\"", "excludedPaths=\"[/content/dam]\"",
                "evaluatePathRestrictions=\"{Boolean}true\"", "tags=\"[componentAudit]\"", "selectionPolicy=\"tag\"",
                "topChildren=\"{Long}10000\"", "secure=\"secure\""}) {
            assertTrue(index.contains(needed), "the audit index needs " + needed);
        }
        for (String forbidden : new String[] {"analyzed=\"{Boolean}true\"", "nodeScopeIndex", "nrt", "\"sync\"", "<aggregates"}) {
            assertFalse(index.contains(forbidden), "the audit index must not use " + forbidden);
        }
        assertTrue(index.indexOf("<cq:PageContent") < index.indexOf("<nt:unstructured"), "the more specific rule must come first");
    }

    @Test
    void onlyTheTwoApprovedIndexesAreShipped() throws IOException {
        Set<String> indexes = new HashSet<String>();
        try (Stream<Path> folders = Files.list(APPS.resolve("../_oak_index").normalize())) {
            folders.filter(Files::isDirectory).forEach(folder -> indexes.add(folder.getFileName().toString()));
        }
        assertEquals(new HashSet<String>(Arrays.asList("dept.componentUsage-custom-1", "dept.componentAudit-custom-1")), indexes);
    }

    @Test
    void noQueryExistsOutsideTheQueryCatalogue() throws IOException {
        for (Path file : files(SOURCES)) {
            if (!file.startsWith(SOURCES.resolve("query"))) {
                String text = read(file);
                assertFalse(text.contains("SELECT ") || text.contains("createQuery") || text.contains("findResources")
                        || text.contains("queryResources"), file + " must use AuditQueries");
            }
        }
    }

    private static void assertHours(String folder, int from, int until) throws IOException {
        JsonObject config = json(folder + "/com.dept.addons.core.audit.AuditScheduleRules.cfg.json");
        assertTrue(config.get("fromHour").getAsJsonPrimitive().isNumber(), folder + " must not use a placeholder for the hours");
        assertEquals(from, config.get("fromHour").getAsInt(), folder);
        assertEquals(until, config.get("untilHour").getAsInt(), folder);
        assertEquals("$[env:DEPT_ADDONS_AUDIT_TIMEZONE;default=Asia/Kolkata]", config.get("timeZone").getAsString(), folder);
    }

    @Test
    void theWorkflowPurgeTouchesOnlyTheAuditsOwnModel() throws IOException {
        JsonObject purge = json("config.author/com.adobe.granite.workflow.purge.Scheduler~dept-addons-audit.cfg.json");
        assertEquals(2, purge.getAsJsonArray("scheduledpurge.modelIds").size());
        assertEquals(WorkflowFailureAlert.MODEL, purge.getAsJsonArray("scheduledpurge.modelIds").get(0).getAsString());
        assertEquals("/var/workflow/models/dept-addons-audit-email",
                purge.getAsJsonArray("scheduledpurge.modelIds").get(1).getAsString());
        assertEquals("COMPLETED", purge.get("scheduledpurge.workflowStatus").getAsString());
    }

    @Test
    void onlyTheDesignTimeWorkflowModelIsShippedAndItAsksTheAuditAdministrators() throws IOException {
        Path content = Paths.get("../ui.content/src/main/content/jcr_root");
        String model = read(content.resolve("conf/global/settings/workflow/models/dept-addons-audit-failure/.content.xml"));
        assertTrue(model.contains("PARTICIPANT=\"" + WorkflowFailureAlert.ADMINS + "\""));
        assertTrue(model.contains("cq/workflow/components/model/participant"));
        assertFalse(Files.exists(content.resolve("var")), "nothing under /var is shipped");
        assertTrue(read(content.resolve("../META-INF/vault/filter.xml").normalize())
                .contains("<filter root=\"/conf/global/settings/workflow/models/dept-addons-audit-failure\" mode=\"merge\"/>"));
    }

    @Test
    void theEmailWorkflowIsTransientAndRunsOnlyTheAuditsStep() throws IOException {
        Path content = Paths.get("../ui.content/src/main/content/jcr_root");
        String model = read(content.resolve("conf/global/settings/workflow/models/dept-addons-audit-email/.content.xml"));
        assertTrue(model.contains("transient=\"{Boolean}true\""));
        assertEquals(1, model.split("cq/workflow/components/model/", -1).length - 1);
        assertTrue(model.contains("PROCESS=\"" + EmailBusinessSummaryProcess.class.getName() + "\""));
        assertTrue(model.contains("PROCESS_AUTO_ADVANCE=\"true\""));
        assertTrue(read(content.resolve("../META-INF/vault/filter.xml").normalize())
                .contains("<filter root=\"/conf/global/settings/workflow/models/dept-addons-audit-email\" mode=\"merge\"/>"));
    }

    @Test
    void emailShipsSwitchedOffWithNoAllowedDomainAndNoMailServiceSettings() throws IOException {
        JsonObject email = json("config.author/com.dept.addons.core.audit.mail.EmailSetup.cfg.json");
        assertFalse(email.get("email.enabled").getAsBoolean());
        assertEquals(0, email.getAsJsonArray("email.allowedDomains").size());
        for (Path file : files(CONFIGS)) {
            String name = file.getFileName().toString();
            assertFalse(name.contains("com.day.cq.mailer") || name.contains("TaskPurge"), name + " belongs to the client");
        }
    }

    /** The workflow step must never save through the workflow's session (Adobe's workflow guidance). */
    @Test
    void theEmailStepNeverSavesTheWorkflowSession() throws IOException {
        String step = read(SOURCES.resolve("mail/EmailBusinessSummaryProcess.java"));
        assertFalse(step.contains("session."), "the workflow session is not used");
        assertFalse(step.contains(".save()"));
    }

    private static void assertLimit(String folder, int runs, int hours) throws IOException {
        JsonObject config = json(folder + "/com.dept.addons.core.audit.AuditRunCap.cfg.json");
        assertTrue(config.get("maxRuns").getAsJsonPrimitive().isNumber(), folder + " must not use a placeholder");
        assertEquals(runs, config.get("maxRuns").getAsInt(), folder);
        assertEquals(hours, config.get("windowHours").getAsInt(), folder);
    }

    private static JsonObject json(String relative) throws IOException {
        return new JsonParser().parse(read(CONFIGS.resolve(relative))).getAsJsonObject();
    }
}
