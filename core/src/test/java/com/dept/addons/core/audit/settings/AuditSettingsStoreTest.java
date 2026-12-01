package com.dept.addons.core.audit.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.dept.addons.core.common.settings.VersionedSettings;
import io.wcm.testing.mock.aem.junit5.AemContext;
import io.wcm.testing.mock.aem.junit5.AemContextExtension;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import org.apache.sling.api.resource.ModifiableValueMap;
import org.apache.sling.api.resource.Resource;
import org.apache.sling.api.resource.ResourceResolver;
import org.apache.sling.testing.mock.sling.ResourceResolverType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** On a real repository (in memory): the settings are nodes and properties there, as on an instance. */
@ExtendWith(AemContextExtension.class)
class AuditSettingsStoreTest {

    private static final Set<String> ALLOWED = EmailAddresses.domains("example.com");

    private final AemContext context = new AemContext(ResourceResolverType.JCR_OAK);

    private ResourceResolver resolver() {
        return context.resourceResolver();
    }

    private static AuditSettings changed() {
        AuditSettings settings = new AuditSettings();
        settings.keepRuns = 3;
        settings.keepDays = 30;
        settings.emailEnabled = true;
        settings.emailRecipients.add(" a@example.com ");
        settings.emailRecipients.add("b@example.com");
        return settings;
    }

    @Test
    void nothingSavedGivesTheDefaults() {
        AuditSettingsStore.Stored stored = AuditSettingsStore.read(resolver());
        assertEquals(0, stored.version);
        assertNull(stored.lastModifiedBy);
        assertEquals(10, stored.settings.keepRuns);
        assertFalse(stored.settings.emailEnabled);
        assertNull(AuditSettingsStore.retention(resolver()).keepRuns);
        assertNull(AuditSettingsStore.retention(resolver()).keepDays);
    }

    @Test
    void whatIsSavedComesBackWithWhoSavedIt() throws Exception {
        assertEquals(1, AuditSettingsStore.save(resolver(), changed(), 0, ALLOWED));
        AuditSettingsStore.Stored stored = AuditSettingsStore.read(resolver());
        assertEquals(1, stored.version);
        assertEquals(resolver().getUserID(), stored.lastModifiedBy);
        assertNotNull(stored.lastModified);
        AuditSettings settings = stored.settings;
        assertEquals(3, settings.keepRuns);
        assertEquals(30, settings.keepDays);
        assertEquals(Arrays.asList("a@example.com", "b@example.com"), settings.emailRecipients);
        assertEquals(Integer.valueOf(3), AuditSettingsStore.retention(resolver()).keepRuns);
    }

    @Test
    void savingAgainReplacesWhatWasThere() throws Exception {
        AuditSettingsStore.save(resolver(), changed(), 0, ALLOWED);
        assertEquals(2, AuditSettingsStore.save(resolver(), new AuditSettings(), 1, ALLOWED));
        AuditSettings settings = AuditSettingsStore.read(resolver()).settings;
        assertTrue(settings.emailRecipients.isEmpty());
    }

    @Test
    void invalidSettingsAreNotSavedAndTheErrorNamesNoValue() {
        AuditSettings settings = changed();
        settings.emailRecipients = Collections.singletonList("someone@elsewhere.com");
        InvalidSettingsException refused = assertThrows(InvalidSettingsException.class,
                () -> AuditSettingsStore.save(resolver(), settings, 0, ALLOWED));
        assertEquals("emailRecipients", refused.getIssues().get(0).field);
        assertFalse(refused.getMessage().contains("someone"));
        assertNull(resolver().getResource(AuditSettingsStore.PATH));
    }

    @Test
    void anOutdatedVersionIsRefused() throws Exception {
        AuditSettingsStore.save(resolver(), changed(), 0, ALLOWED);
        assertThrows(VersionedSettings.Conflict.class, () -> AuditSettingsStore.save(resolver(), new AuditSettings(), 0, ALLOWED));
        assertEquals(3, AuditSettingsStore.read(resolver()).settings.keepRuns);
    }

    @Test
    void valuesOutOfRangeInTheRepositoryAreNotUsed() throws Exception {
        AuditSettingsStore.save(resolver(), changed(), 0, ALLOWED);
        Resource node = resolver().getResource(AuditSettingsStore.PATH);
        ModifiableValueMap values = node.adaptTo(ModifiableValueMap.class);
        values.put("keepRuns", 500L);
        values.put("keepDays", 1L);
        resolver().commit();
        assertEquals(10, AuditSettingsStore.read(resolver()).settings.keepRuns);
        assertEquals(90, AuditSettingsStore.read(resolver()).settings.keepDays);
        assertNull(AuditSettingsStore.retention(resolver()).keepRuns);
        assertNull(AuditSettingsStore.retention(resolver()).keepDays);
    }

    @Test
    void whatEarlierVersionsStoredIsIgnoredAndRemovedByTheNextSave() throws Exception {
        context.create().resource(AuditSettingsStore.PATH, "version", 1L, "keepRuns", 4L, "technicalReport", false,
                "businessReport", false, "technicalGroup", "developers", "businessGroup", "managers");
        context.create().resource(AuditSettingsStore.PATH + "/benchmarks/cloud.jsp", "red", 2.0);
        resolver().commit();
        AuditSettings read = AuditSettingsStore.read(resolver()).settings;
        AuditSettings defaults = new AuditSettings();
        assertEquals(4, read.keepRuns);
        assertTrue(read.technicalReport && read.businessReport);
        assertEquals(defaults.technicalGroup, read.technicalGroup);
        assertEquals(defaults.businessGroup, read.businessGroup);
        assertTrue(read.benchmarks.isEmpty());

        AuditSettingsStore.save(resolver(), read, 1, ALLOWED);
        Resource node = resolver().getResource(AuditSettingsStore.PATH);
        for (String gone : new String[] {"technicalReport", "businessReport", "technicalGroup", "businessGroup"}) {
            assertFalse(node.getValueMap().containsKey(gone), gone);
        }
        assertNull(resolver().getResource(AuditSettingsStore.PATH + "/benchmarks/cloud.jsp"));
    }
}
