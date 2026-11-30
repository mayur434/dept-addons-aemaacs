package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.audit.job.AuditHousekeepingJob;
import com.dept.addons.core.audit.notify.WorkflowFailureAlert;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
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
        assertLimit("config.author", 1, 72);
        assertLimit("config.author.prod", 1, 72);
        for (String testing : new String[] {"config.author.stage", "config.author.dev", "config.author.rde", "config.author.sdk"}) {
            assertLimit(testing, 10, 24);
            assertHours(testing, 0, 24);
        }
        // Production, and any environment without its own settings, schedules at night only
        assertHours("config.author", 0, 9);
        assertHours("config.author.prod", 0, 9);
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
                String relative = SOURCES.relativize(file).toString().replace(".java", "").replace('/', '.');
                Path config = CONFIGS.resolve("config.author/com.dept.addons.core.audit." + relative + ".cfg.json");
                assertTrue(Files.isRegularFile(config), "missing " + config);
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
    }

    @Test
    void theServiceUserCannotPublishOrChangeContent() throws IOException {
        String scripts = json("config.author/org.apache.sling.jcr.repoinit.RepositoryInitializer~dept-addons-audit-author.cfg.json")
                .getAsJsonArray("scripts").toString();
        assertFalse(scripts.contains("crx:replicate"));
        Matcher m = Pattern.compile("allow ([a-z:A-Z,]+) on ([^\\\\\" ]+)").matcher(scripts);
        int rules = 0;
        while (m.find()) {
            rules++;
            if (!m.group(1).equals("jcr:read")) {
                for (String path : m.group(2).split(",")) {
                    assertTrue(// /var/workflow/instances: starting the pause workflow creates its instance there
                    path.startsWith("/var/dept-addons/audit") || path.equals("/var/taskmanagement") || path.equals("/var/workflow/instances"),
                            "write access on " + path);
                }
            }
        }
        assertTrue(rules >= 4);
        // Adobe's style for service users on Cloud Service: principal-based rules, for a user under system/cq:services
        assertTrue(scripts.contains("create service user dept-addons-audit-service with path system/cq:services/"));
        assertTrue(scripts.contains("set principal ACL for dept-addons-audit-service"));
        assertFalse(scripts.contains("set ACL for dept-addons-audit-service"));
    }

    @Test
    void theCleanUpComponentStartsByItselfSoThatItsScheduleExists() throws IOException {
        assertTrue(read(SOURCES.resolve("job/AuditHousekeepingJob.java")).contains("immediate = true"),
                "a delayed component is never activated, so the clean-up would never be scheduled");
    }

    private static final Path APPS = Paths.get("../ui.apps/src/main/content/jcr_root/apps");

    @Test
    void theConsoleInsertsEverythingAsText() throws IOException {
        String script = read(APPS.resolve("dept-addons/clientlibs/audit-console/js/console.js"));
        for (String unsafe : new String[] {"innerHTML", "outerHTML", "insertAdjacentHTML", "document.write", "eval(", ".html("}) {
            assertFalse(script.contains(unsafe), "the audit console must not use " + unsafe);
        }
    }

    @Test
    void theToolsTileIsShownOnlyToPeopleWhoMayUseTheAudit() throws IOException {
        String nav = read(APPS.resolve("cq/core/content/nav/tools/dept-addons/.content.xml"));
        String tile = nav.substring(nav.indexOf("<component-audit"), nav.indexOf("</component-audit>"));
        assertTrue(tile.contains("renderconditions/privilege"));
        assertTrue(tile.contains("path=\"/var/dept-addons/audit/control\""));
    }

    @Test
    void theAuditUsesItsOwnAndTheSharedClientLibrariesOnly() throws IOException {
        String library = read(APPS.resolve("dept-addons/clientlibs/audit-console/.content.xml"));
        assertTrue(library.contains("categories=\"[dept-addons.audit.console]\""));
        assertTrue(library.contains("dependencies=\"[dept-addons.common.console]\""));
        assertFalse(read(APPS.resolve("dept-addons/consoles/component-audit/.content.xml")).contains("dept-addons.console]"));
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
        assertEquals(1, purge.getAsJsonArray("scheduledpurge.modelIds").size());
        assertEquals(WorkflowFailureAlert.MODEL, purge.getAsJsonArray("scheduledpurge.modelIds").get(0).getAsString());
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
