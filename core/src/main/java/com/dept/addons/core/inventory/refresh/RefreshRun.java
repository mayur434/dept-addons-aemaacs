package com.dept.addons.core.inventory.refresh;

import com.day.cq.replication.ReplicationStatusProvider;
import com.day.cq.wcm.api.PageManager;
import com.day.cq.wcm.api.components.Component;
import com.day.cq.wcm.api.components.ComponentManager;
import com.dept.addons.core.inventory.scan.ComponentScanner;
import com.dept.addons.core.inventory.scan.RunBudget;
import com.dept.addons.core.inventory.scan.ScanConfig;
import com.dept.addons.core.inventory.scan.ScanResult;
import com.dept.addons.core.inventory.scan.UsageCollector;
import com.dept.addons.core.inventory.settings.InventorySettings;
import com.dept.addons.core.inventory.settings.ProjectSettings;
import com.dept.addons.core.inventory.settings.SettingsJson;
import com.dept.addons.core.inventory.snapshot.ComponentEntry;
import com.dept.addons.core.inventory.snapshot.ProjectStatus;
import com.dept.addons.core.inventory.snapshot.SnapshotBuilder;
import com.dept.addons.core.inventory.snapshot.SnapshotInput;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import org.apache.sling.api.resource.ResourceResolver;

/**
 * One refresh from the repository to the snapshot files, with no DAM writes and no replication, so it can be tested with the
 * AEM Mocks. In order: read the components of each selected project (component API), find where each is used (one
 * index-backed query per component), build the files.
 *
 * <p>Rules (plan sections 4 and 8):
 * <ul>
 *   <li>a project that fails does not stop the others, and its failure is reported;</li>
 *   <li>if any project failed, <b>no files are returned</b>: the previous snapshot stays, so a transient problem never
 *       removes a project's components from Publish;</li>
 *   <li>a project with no components is not a failure: it is reported as empty and the snapshot says so;</li>
 *   <li>a stopped run ({@link RunBudget.Aborted}) is not caught here, so nothing is written.</li>
 * </ul>
 */
public final class RefreshRun {

    private RefreshRun() {
    }

    public static RefreshResult run(ResourceResolver resolver, ReplicationStatusProvider statusProvider, InventorySettings settings,
            ScanConfig scanConfig, RunBudget budget, Instant now, String generatorVersion) {
        ComponentManager components = resolver.adaptTo(ComponentManager.class);
        PageManager pages = resolver.adaptTo(PageManager.class);
        if (components == null || pages == null) {
            throw new IllegalStateException("The AEM component and page managers are not available to this user");
        }
        Collection<Component> all = components.getComponents(); // once per run: it does not depend on the project
        List<ProjectStatus> statuses = new ArrayList<ProjectStatus>();
        List<ComponentEntry> entries = new ArrayList<ComponentEntry>();
        List<String> warnings = new ArrayList<String>();
        TreeSet<String> contentRoots = new TreeSet<String>();

        for (ProjectSettings p : settings.projects) {
            String assetRoot = p.assetRoot();
            try {
                ScanResult r = ComponentScanner.scan(resolver, all, p, scanConfig, budget);
                if (!r.rootFound) {
                    statuses.add(new ProjectStatus(p.name, ProjectStatus.State.FAILED, 0,
                            "The component folder " + p.componentRoot() + " was not found or cannot be read", assetRoot));
                } else if (r.components.isEmpty()) {
                    statuses.add(new ProjectStatus(p.name, ProjectStatus.State.EMPTY, 0,
                            "No components to show (" + r.hidden + " hidden, " + r.structural + " structural)", assetRoot));
                    contentRoots.addAll(p.contentRoots);
                } else {
                    entries.addAll(r.components);
                    statuses.add(new ProjectStatus(p.name, ProjectStatus.State.OK, r.components.size(), "", assetRoot));
                    contentRoots.addAll(p.contentRoots);
                }
            } catch (RunBudget.Aborted stopped) {
                throw stopped;
            } catch (RuntimeException e) {
                statuses.add(new ProjectStatus(p.name, ProjectStatus.State.FAILED, 0,
                        "The scan failed: " + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()), assetRoot));
            }
        }

        List<String> roots = new ArrayList<String>();
        for (String root : contentRoots) {
            if (resolver.getResource(root) == null) {
                warnings.add("The page folder " + root + " was not found or cannot be read; usage there is not counted");
            } else {
                roots.add(root);
            }
        }
        List<ComponentEntry> withUsage = new ArrayList<ComponentEntry>();
        for (ComponentEntry e : entries) {
            if (roots.isEmpty()) {
                withUsage.add(e);
                continue;
            }
            UsageCollector.Usage u = UsageCollector.lookup(resolver, pages, statusProvider, roots, e.resourceType, settings.whereUsed, settings.pageCap, budget);
            withUsage.add(e.toBuilder().usage(u.total, u.pages).build());
        }

        RefreshResult probe = new RefreshResult(null, statuses, warnings, withUsage.size(), budget.visited());
        if (probe.anyFailed()) {
            return probe;
        }
        SnapshotInput input = new SnapshotInput(now, generatorVersion, settings.title, settings.description,
                settings.whereUsed.name().toLowerCase(Locale.ROOT), settingsHash(settings), statuses, withUsage);
        return new RefreshResult(SnapshotBuilder.build(input), statuses, warnings, withUsage.size(), budget.visited());
    }

    /** Identifies the configuration a snapshot was made from (the version counter is left out: saving again changes nothing). */
    static String settingsHash(InventorySettings s) {
        SettingsJson.Dto dto = SettingsJson.toDto(s);
        dto.version = 0;
        return SnapshotBuilder.sha256(new com.google.gson.Gson().toJson(dto));
    }
}
