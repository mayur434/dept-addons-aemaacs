package com.dept.addons.core.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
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
            if (file.getFileName().toString().contains("com.dept.addons.core.audit")) {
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
        assertLimit("config.author.stage", 5, 24);
        assertLimit("config.author.dev", 5, 24);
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
