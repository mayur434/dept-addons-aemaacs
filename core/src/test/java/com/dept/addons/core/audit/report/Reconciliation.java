package com.dept.addons.core.audit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.dept.addons.core.audit.component.ComponentInfo;
import com.dept.addons.core.audit.component.ComponentTypes;
import com.dept.addons.core.audit.component.CrossSiteEntry;
import com.dept.addons.core.audit.component.Duplicate;
import com.dept.addons.core.audit.result.AuditResult;
import com.dept.addons.core.audit.result.ComponentUsage;
import com.dept.addons.core.audit.result.FragmentInfo;
import com.dept.addons.core.audit.result.PageInfo;
import com.dept.addons.core.audit.result.TemplateInfo;
import com.dept.addons.core.audit.result.UnresolvedTemplate;
import com.dept.addons.core.audit.result.UnresolvedType;
import com.dept.addons.core.audit.summary.BusinessSummary;
import com.dept.addons.core.audit.summary.ComponentQuality;
import com.dept.addons.core.audit.summary.Metric;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * Every figure of a workbook, worked out again from the input of a run that read everything with no filter. Nothing here uses
 * the rules of the product code: that is what makes the comparison worth something.
 */
final class Reconciliation {

    private final Workbook book;
    private final AuditResult result;
    private final BusinessSummary summary;
    private final Map<String, ComponentInfo> components = new LinkedHashMap<String, ComponentInfo>();
    private final Map<String, ComponentUsage> usage = new HashMap<String, ComponentUsage>();

    private Reconciliation(Workbook book, AuditResult result, BusinessSummary summary) {
        this.book = book;
        this.result = result;
        this.summary = summary;
        for (ComponentInfo c : result.components.components) {
            components.put(c.resourceType, c);
        }
        for (ComponentUsage u : result.usage) {
            usage.put(u.resourceType, u);
        }
    }

    static void check(Workbook book, AuditResult result, BusinessSummary summary) {
        Reconciliation r = new Reconciliation(book, result, summary);
        Map<String, Double> expected = r.metrics();
        r.metricsSheet(expected);
        r.componentsSheet();
        r.usageSheet();
        r.pagesSheet();
        r.templatesSheet();
        r.fragmentsSheet();
        r.duplicatesSheet();
        r.issuesSheet(expected);
        r.sitesSheet();
        r.overview();
    }

    /** The data rows of a table sheet, each as heading to text. */
    static List<Map<String, String>> table(Workbook book, String name) {
        Sheet sheet = book.getSheet(name);
        assertNotNull(sheet, name);
        int header = sheet.getPaneInformation().getHorizontalSplitPosition() - 1;
        List<String> headings = Workbooks.values(sheet.getRow(header));
        List<Map<String, String>> rows = new ArrayList<Map<String, String>>();
        for (int r = header + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || row.getPhysicalNumberOfCells() == 0) {
                break;
            }
            Map<String, String> values = new LinkedHashMap<String, String>();
            for (int c = 0; c < headings.size(); c++) {
                values.put(headings.get(c), Workbooks.text(row.getCell(c)));
            }
            rows.add(values);
        }
        return rows;
    }

    private static int number(Map<String, String> row, String heading) {
        return Integer.parseInt(row.get(heading));
    }

    /** How many names a cell lists. */
    private static int listed(String names) {
        return names == null || names.isEmpty() ? 0 : names.split(", ").length;
    }

    private static boolean live(String status) {
        return "live".equals(status) || "live-changed".equals(status);
    }

    private int pagesWith(String type) {
        int n = 0;
        for (PageInfo page : result.pages) {
            n += page.components.containsKey(type) ? 1 : 0;
        }
        return n;
    }

    private boolean unused(ComponentInfo c) {
        ComponentUsage u = usage.get(c.resourceType);
        return u == null || u.instances == 0 && u.indirectInstances == 0;
    }

    private int pagesOn(String template) {
        int n = 0;
        for (PageInfo page : result.pages) {
            n += page.template.equals(template) ? 1 : 0;
        }
        return n;
    }

    private int pagesIncluding(String fragment) {
        int n = 0;
        for (PageInfo page : result.pages) {
            n += page.experienceFragments.contains(fragment) ? 1 : 0;
        }
        return n;
    }

    private boolean unused(FragmentInfo f) {
        return pagesIncluding(f.path) == 0 && f.usedInTemplates.isEmpty() && f.usedInFragments.isEmpty();
    }

    private static double share(int count, int total) {
        return Math.round(count * 1000.0 / total) / 10.0;
    }

    /** Every metric of a complete run, from the input. */
    private Map<String, Double> metrics() {
        int custom = 0;
        int proxy = 0;
        int overlay = 0;
        double quality = 0;
        int noDialog = 0;
        int noGroup = 0;
        int jsp = 0;
        int classic = 0;
        int deprecated = 0;
        int old = 0;
        int deep = 0;
        int unusedCustom = 0;
        int low = 0;
        int offered = 0;
        for (ComponentInfo c : components.values()) {
            boolean isCustom = "custom".equals(c.classification);
            boolean isOverlay = "ootb".equals(c.classification);
            custom += isCustom ? 1 : 0;
            overlay += isOverlay ? 1 : 0;
            proxy += c.classification.startsWith("proxied") ? 1 : 0;
            quality += ComponentQuality.score(c);
            noDialog += isCustom && !c.hasDialog && !c.dialogInherited && !c.hasClassicDialog ? 1 : 0;
            noGroup += !isOverlay && c.group.isEmpty() ? 1 : 0;
            jsp += c.hasJsp && !c.hasHtl ? 1 : 0;
            classic += c.hasClassicDialog ? 1 : 0;
            deprecated += c.superTypeChain.stream().anyMatch(ComponentTypes::isLegacy) ? 1 : 0;
            old += c.coreVersionHint.isEmpty() ? 0 : 1;
            deep += c.superTypeChain.size() > 3 ? 1 : 0;
            unusedCustom += isCustom && unused(c) ? 1 : 0;
            boolean onlyThrough = usage.get(c.resourceType).instances == 0 && usage.get(c.resourceType).indirectInstances > 0;
            low += !onlyThrough && pagesWith(c.resourceType) < 3 ? 1 : 0;
            offered += unused(c) && !isOverlay && usage.get(c.resourceType).policyAllowed ? 1 : 0;
        }
        // the components that have a copy, each counted once
        java.util.Set<String> exact = new java.util.HashSet<String>();
        java.util.Set<String> near = new java.util.HashSet<String>();
        for (Duplicate d : result.components.duplicates) {
            java.util.Set<String> involved = d.similarity == 100 ? exact : d.similarity >= 80 ? near : null;
            if (involved != null) {
                involved.add(d.componentA);
                involved.add(d.componentB);
            }
        }
        int shared = 0;
        for (CrossSiteEntry e : result.components.crossSiteReuse) {
            shared += e.sites.size() > 1 ? 1 : 0;
        }
        int templatesUnused = 0;
        int staticUsed = 0;
        int notReleased = 0;
        for (TemplateInfo t : result.templates) {
            // a template that fragment variations are made from is in use without a page
            boolean used = pagesOn(t.path) > 0 || t.fragmentVariations > 0;
            templatesUnused += used ? 0 : 1;
            staticUsed += used && "static".equals(t.kind) ? 1 : 0;
            notReleased += used && ("draft".equals(t.status) || "disabled".equals(t.status)) ? 1 : 0;
        }
        int fragmentsUnused = 0;
        for (FragmentInfo f : result.fragments) {
            fragmentsUnused += unused(f) ? 1 : 0;
        }
        int missingTypes = 0;
        for (UnresolvedType t : result.unresolvedTypes) {
            missingTypes += "unresolved".equals(t.kind) ? 1 : 0;
        }
        int total = components.size();
        Map<String, Double> m = new LinkedHashMap<String, Double>();
        m.put("components.total", (double) total);
        m.put("components.customShare", share(custom, total));
        m.put("components.proxyShare", share(proxy, total));
        m.put("components.ootbShare", share(overlay, total));
        m.put("components.quality", Math.round(quality / total * 10) / 10.0);
        m.put("components.noDialog", (double) noDialog);
        m.put("components.noGroup", (double) noGroup);
        m.put("usage.unusedCustom", share(unusedCustom, custom));
        m.put("usage.lowUse", (double) low);
        m.put("duplication.identicalComponents", (double) exact.size());
        m.put("duplication.nearComponents", (double) near.size());
        m.put("duplication.shared", (double) shared);
        m.put("templates.total", (double) result.templates.size());
        m.put("templates.unused", (double) templatesUnused);
        m.put("templates.staticInUse", (double) staticUsed);
        m.put("templates.pagesWithout", (double) pagesOn(""));
        m.put("fragments.total", (double) result.fragments.size());
        m.put("fragments.unused", share(fragmentsUnused, result.fragments.size()));
        m.put("cloud.jsp", (double) jsp);
        m.put("cloud.classicDialogs", (double) classic);
        m.put("cloud.overlays", (double) overlay);
        m.put("cloud.deprecated", (double) deprecated);
        m.put("cloud.oldCore", (double) old);
        m.put("risk.unresolvedTypes", (double) missingTypes);
        m.put("risk.missingTemplates", (double) result.unresolvedTemplates.size());
        m.put("risk.disabledTemplates", (double) notReleased);
        m.put("governance.unusedAllowed", (double) offered);
        m.put("governance.deepInheritance", (double) deep);
        return m;
    }

    private static double value(Cell cell, String unit) {
        assertEquals(CellType.NUMERIC, cell.getCellType());
        return "percent".equals(unit) ? cell.getNumericCellValue() * 100 : cell.getNumericCellValue();
    }

    private void metricsSheet(Map<String, Double> expected) {
        List<Map<String, String>> rows = table(book, "Metrics");
        assertEquals(expected.size(), summary.metrics.size());
        assertEquals(summary.metrics.size(), rows.size());
        Sheet sheet = book.getSheet("Metrics");
        int header = sheet.getPaneInformation().getHorizontalSplitPosition() - 1;
        for (int i = 0; i < rows.size(); i++) {
            BusinessSummary.Value v = summary.metrics.get(i);
            assertEquals(v.label, rows.get(i).get("Measure"));
            assertEquals(expected.get(v.id).doubleValue(), v.value, 0.0001, "summary " + v.id);
            assertEquals(v.value, value(sheet.getRow(header + 1 + i).getCell(2), v.unit), 0.0001, "sheet " + v.id);
        }
    }

    private void componentsSheet() {
        List<Map<String, String>> rows = table(book, "Components");
        assertEquals(components.size(), rows.size());
        Set<String> seen = new HashSet<String>();
        Set<String> sharedNames = new HashSet<String>();
        double quality = 0;
        for (Map<String, String> row : rows) {
            ComponentInfo c = components.get(row.get("Resource type"));
            assertNotNull(c, row.get("Resource type"));
            seen.add(c.resourceType);
            assertEquals(c.site, row.get("Project"));
            assertEquals(c.group.isEmpty() ? "No group" : c.group, row.get("Group"), c.resourceType);
            assertEquals(c.superType, row.getOrDefault("Built on (super type)", ""), c.resourceType);
            assertEquals("custom".equals(c.classification), "Custom".equals(row.get("Type")), c.resourceType);
            assertEquals(ComponentQuality.score(c), number(row, "Quality (0-100)"), c.resourceType);
            assertEquals(usage.get(c.resourceType).policyAllowed, "Yes".equals(row.get("Allowed by a policy")), c.resourceType);
            assertEquals(!c.hasDialog && !c.dialogInherited && !c.hasClassicDialog, "None".equals(row.get("Dialog")),
                    c.resourceType);
            assertEquals(pagesWith(c.resourceType), number(row, "Pages"), c.resourceType);
            int instances = 0;
            int livePages = 0;
            for (PageInfo page : result.pages) {
                instances += page.components.getOrDefault(c.resourceType, 0);
                livePages += live(page.status) && page.components.containsKey(c.resourceType) ? 1 : 0;
            }
            assertEquals(livePages, number(row, "Live pages"), c.resourceType);
            ComponentUsage u = usage.get(c.resourceType);
            // the instances of the input, which hold those of the pages and may hold more from fragments and templates
            assertEquals(u.instances, number(row, "Instances"), c.resourceType);
            assertEquals(true, number(row, "Instances") >= instances, c.resourceType);
            assertEquals(u.templates.size(), number(row, "In templates"), c.resourceType);
            assertEquals(u.experienceFragments.size(), number(row, "In fragments"), c.resourceType);
            assertEquals(unused(c), "Unused".equals(row.get("Usage")), c.resourceType);
            quality += number(row, "Quality (0-100)");
            if (!row.getOrDefault("Same name elsewhere", "").isEmpty()) {
                sharedNames.add(c.baseName);
            }
        }
        assertEquals(components.size(), seen.size());
        assertEquals(metric(Metric.QUALITY), Math.round(quality / rows.size() * 10) / 10.0, 0.0001);
        assertEquals(metric(Metric.SHARED_NAMES), sharedNames.size(), 0.0001);
    }

    private double metric(Metric metric) {
        for (BusinessSummary.Value v : summary.metrics) {
            if (v.id.equals(metric.getId())) {
                return v.value;
            }
        }
        throw new AssertionError("No metric " + metric.getId());
    }

    private void usageSheet() {
        List<Map<String, String>> rows = table(book, "Component usage");
        Set<String> expected = new HashSet<String>();
        for (PageInfo page : result.pages) {
            for (String type : page.components.keySet()) {
                if (usage.containsKey(type) || result.unresolvedTypes.stream().anyMatch(t -> t.resourceType.equals(type))) {
                    expected.add(type + " " + page.path);
                }
            }
        }
        for (ComponentUsage u : result.usage) {
            u.templates.forEach(path -> expected.add(u.resourceType + " " + path));
            u.experienceFragments.forEach(path -> expected.add(u.resourceType + " " + path));
        }
        // a missing or retired component can also sit in an Experience Fragment, which its record then names
        for (UnresolvedType type : result.unresolvedTypes) {
            if (!usage.containsKey(type.resourceType)) {
                type.pages.forEach(path -> expected.add(type.resourceType + " " + path));
            }
        }
        Set<String> found = new HashSet<String>();
        Map<String, Integer> instances = new HashMap<String, Integer>();
        for (Map<String, String> row : rows) {
            found.add(row.get("Resource type") + " " + row.get("Path"));
            if ("Page".equals(row.get("Used on"))) {
                instances.merge(row.get("Resource type"), number(row, "Instances on page"), Integer::sum);
            }
        }
        assertEquals(expected, found);
        assertEquals(expected.size(), rows.size(), "no place twice");
        for (Map.Entry<String, Integer> type : instances.entrySet()) {
            int input = 0;
            for (PageInfo page : result.pages) {
                input += page.components.getOrDefault(type.getKey(), 0);
            }
            assertEquals(input, type.getValue().intValue(), type.getKey());
        }
    }

    private void pagesSheet() {
        List<Map<String, String>> rows = table(book, "Pages");
        assertEquals(result.pages.size(), rows.size());
        for (int i = 0; i < rows.size(); i++) {
            PageInfo page = result.pages.get(i);
            Map<String, String> row = rows.get(i);
            assertEquals(page.path, row.get("Path"));
            assertEquals(page.template, row.getOrDefault("Template path", ""));
            assertEquals(live(page.status), row.get("Status").startsWith("Live"), page.path);
            assertEquals(page.components.values().stream().mapToInt(Integer::intValue).sum(),
                    number(row, "Component instances"), page.path);
            assertEquals(page.components.size(), number(row, "Different components"), page.path);
            assertEquals(page.site, row.get("Site"), page.path);
            assertEquals(page.liveCopy, "Yes".equals(row.get("Live copy")), page.path);
            assertEquals(page.unresolvedComponents.size(), listed(row.get("Missing components")), page.path);
            assertEquals(page.experienceFragments.size(), listed(row.get("Experience Fragments used")), page.path);
            String modified = row.getOrDefault("Last modified (UTC)", "");
            if (!page.lastModified.isEmpty()) {
                // the date cell holds the serial number of the moment in UTC
                assertEquals(Instant.parse(page.lastModified).getEpochSecond() / 86400.0 + 25569,
                        Double.parseDouble(modified), 0.00001, page.path);
            } else {
                assertEquals("", modified, page.path);
            }
        }
    }

    private void templatesSheet() {
        List<Map<String, String>> rows = table(book, "Templates");
        assertEquals(result.templates.size(), rows.size());
        int listed = 0;
        for (Map<String, String> row : rows) {
            String path = row.get("Path");
            assertEquals(pagesOn(path), number(row, "Pages"), path);
            assertEquals(number(row, "Pages"), number(row, "Live pages") + number(row, "Pages not live"), path);
            listed += number(row, "Pages");
            TemplateInfo t = result.templates.stream().filter(one -> one.path.equals(path)).findFirst().get();
            assertEquals(pagesOn(path) == 0 && t.fragmentVariations == 0, !"Used".equals(row.get("Usage")), path);
            Set<String> inside = new HashSet<String>(t.structureComponents);
            inside.addAll(t.initialComponents);
            assertEquals(inside.size(), number(row, "Components in template"), path);
            assertEquals(t.policies.size(), number(row, "Policies"), path);
            assertEquals(t.allowedComponents.size(), number(row, "Components allowed by name"), path);
            assertEquals(result.pages.stream().filter(p -> p.template.equals(path) && live(p.status)).count(),
                    number(row, "Live pages"), path);
        }
        int missing = 0;
        for (UnresolvedTemplate t : result.unresolvedTemplates) {
            missing += t.pageCount;
        }
        assertEquals(result.pages.size(), listed + missing + pagesOn(""));
        List<String> text = Workbooks.values(book.getSheet("Templates").getRow(2));
        assertEquals(true, text.get(0).endsWith("= " + result.pages.size() + " of " + result.pages.size() + " pages."),
                text.get(0));
    }

    private void fragmentsSheet() {
        List<Map<String, String>> rows = table(book, "Experience Fragments");
        assertEquals(result.fragments.size(), rows.size());
        for (int i = 0; i < rows.size(); i++) {
            FragmentInfo f = result.fragments.get(i);
            assertEquals(f.path, rows.get(i).get("Path"));
            assertEquals(pagesIncluding(f.path), number(rows.get(i), "Pages"), f.path);
            assertEquals(f.usedInTemplates.size(), number(rows.get(i), "Templates"), f.path);
            assertEquals(f.variants.size(), number(rows.get(i), "Variations"), f.path);
            assertEquals(f.variants.values().stream().filter(Reconciliation::live).count(),
                    number(rows.get(i), "Live variations"), f.path);
            assertEquals(f.components.size(), number(rows.get(i), "Different components"), f.path);
            assertEquals(unused(f), "Unused".equals(rows.get(i).get("Usage")), f.path);
        }
    }

    private void duplicatesSheet() {
        List<Map<String, String>> rows = table(book, "Duplicates");
        Set<String> identical = new HashSet<String>();
        List<Duplicate> others = new ArrayList<Duplicate>();
        for (Duplicate d : result.components.duplicates) {
            if (d.similarity == 100) {
                identical.add(d.componentA);
                identical.add(d.componentB);
            } else {
                others.add(d);
            }
        }
        Map<String, String> setOf = new HashMap<String, String>();
        Map<String, List<Map<String, String>>> sets = new TreeMap<String, List<Map<String, String>>>();
        for (Map<String, String> row : rows) {
            sets.computeIfAbsent(row.get("Set"), k -> new ArrayList<Map<String, String>>()).add(row);
            for (Duplicate d : result.components.duplicates) {
                boolean mine = d.componentA.equals(row.get("Resource type")) || d.componentB.equals(row.get("Resource type"));
                if (mine && d.similarity == 100 && "Identical".equals(row.get("Match"))) {
                    assertEquals(d.matchingFiles.size(), number(row, "Files compared"), d.componentA);
                }
            }
            if ("Identical".equals(row.get("Match"))) {
                assertEquals(null, setOf.put(row.get("Resource type"), row.get("Set")), "each copy is listed once");
            }
        }
        assertEquals(identical, setOf.keySet());
        assertEquals(summary.duplication.identicalComponents, setOf.size());
        for (Duplicate d : result.components.duplicates) {
            if (d.similarity == 100) {
                assertEquals(setOf.get(d.componentA), setOf.get(d.componentB), "both sides of a pair are in one set");
            }
        }
        // one copy to keep in every set, and no set mixes kinds of match
        for (List<Map<String, String>> set : sets.values()) {
            assertEquals(1, set.stream().filter(row -> "Keep".equals(row.get("Suggestion"))
                    || row.get("Match").startsWith("Similar")).count() / (set.get(0).get("Match").startsWith("Similar") ? 2 : 1));
            assertEquals(1, set.stream().map(row -> row.get("Match")).distinct().count());
        }
        long near = sets.values().stream().filter(set -> set.get(0).get("Match").startsWith("Near")).count();
        long similar = sets.values().stream().filter(set -> set.get(0).get("Match").startsWith("Similar")).count();
        assertEquals(others.stream().filter(d -> d.similarity >= 80).count(), near);
        assertEquals(others.stream().filter(d -> d.similarity < 80).count(), similar);
        assertEquals(setOf.size() + 2 * others.size(), rows.size());
    }

    private void issuesSheet(Map<String, Double> expected) {
        List<Map<String, String>> rows = table(book, "Issues");
        Map<String, Integer> counts = new HashMap<String, Integer>();
        for (Map<String, String> row : rows) {
            counts.merge(row.get("Issue"), 1, Integer::sum);
        }
        int listed = 0;
        for (BusinessSummary.Value v : summary.metrics) {
            Metric metric = Metric.fromId(v.id);
            if (java.util.Arrays.asList(FindingSheets.LISTED).contains(metric)) {
                int should = v.count != null ? v.count.intValue() : (int) expected.get(v.id).doubleValue();
                assertEquals(should, counts.getOrDefault(v.label, 0).intValue(), v.id);
                listed += should;
                for (Map<String, String> row : rows) {
                    if (row.get("Issue").equals(v.label)) {
                        assertEquals(Labels.rating(v.status), row.get("Rating"));
                    }
                }
            }
        }
        long legacy = result.unresolvedTypes.stream().filter(t -> "legacy".equals(t.kind)).count();
        assertEquals(listed + legacy, rows.size());
    }

    private void sitesSheet() {
        List<Map<String, String>> rows = table(book, "Sites");
        assertEquals(summary.sites.size(), rows.size());
        int pages = 0;
        int livePages = 0;
        for (Map<String, String> row : rows) {
            String site = row.get("Site");
            int here = (int) result.pages.stream().filter(p -> p.site.equals(site)).count();
            assertEquals(here, number(row, "Pages"), site);
            assertEquals(result.pages.stream().filter(p -> p.site.equals(site) && live(p.status)).count(),
                    number(row, "Live pages"), site);
            pages += number(row, "Pages");
            livePages += number(row, "Live pages");
            Set<String> used = new HashSet<String>();
            Set<String> templates = new HashSet<String>();
            Set<String> missing = new HashSet<String>();
            int without = 0;
            for (PageInfo page : result.pages) {
                if (!page.site.equals(site)) {
                    continue;
                }
                page.components.keySet().stream().filter(components::containsKey).forEach(used::add);
                missing.addAll(page.unresolvedComponents);
                without += page.template.isEmpty() ? 1 : 0;
                result.templates.stream().filter(t -> t.path.equals(page.template)).forEach(t -> templates.add(t.path));
            }
            assertEquals(used.size(), number(row, "Components used"), site);
            assertEquals(templates.size(), number(row, "Templates used"), site);
            assertEquals(without, number(row, "Pages without a template"), site);
            assertEquals(missing.size(), number(row, "Missing components on pages"), site);
            assertEquals(result.fragments.stream().filter(f -> f.site.equals(site)).count(),
                    number(row, "Experience Fragments"), site);
        }
        assertEquals(result.pages.size(), pages);
        assertEquals(result.pages.stream().filter(p -> live(p.status)).count(), livePages);
    }

    /** The row of the overview that starts with this text, as the texts of its cells. */
    static List<String> overviewRow(Workbook book, String first) {
        return Workbooks.values(Workbooks.row(book.getSheet("Overview"), first));
    }

    /** A figure of the headline table; an area of the health table can have the same name. */
    private void figure(String name, long expected) {
        Sheet sheet = book.getSheet("Overview");
        for (int r = Workbooks.row(sheet, "Headline figures").getRowNum(); r <= sheet.getLastRowNum(); r++) {
            List<String> line = Workbooks.values(sheet.getRow(r));
            if (!line.isEmpty() && name.equals(line.get(0))) {
                assertEquals(String.valueOf(expected), line.get(1), name);
                return;
            }
        }
        throw new AssertionError("No figure " + name);
    }

    private void overview() {
        // the list of contents: one line for each other sheet, with its rows
        for (int i = 1; i < book.getNumberOfSheets(); i++) {
            String name = book.getSheetName(i);
            int rows = table(book, name).size();
            Row line = null;
            for (Row row : book.getSheet("Overview")) {
                if (name.equals(Workbooks.text(row.getCell(0))) && row.getCell(0).getHyperlink() != null) {
                    line = row;
                }
            }
            assertNotNull(line, name);
            assertEquals(String.valueOf(rows), Workbooks.text(line.getCell(1)), name);
        }
        figure("Sites", table(book, "Sites").size());
        figure("Components", components.size());
        figure("Unused components", components.values().stream().filter(this::unused).count());
        figure("Pages", result.pages.size());
        figure("Live pages", result.pages.stream().filter(p -> live(p.status)).count());
        figure("Templates", result.templates.size());
        figure((result.fragmentsRead ? "Unused templates" : "Templates without pages"), result.templates.stream().filter(t -> pagesOn(t.path) == 0).count());
        figure("Experience Fragments", result.fragments.size());
        figure("Unused Experience Fragments", result.fragments.stream().filter(this::unused).count());
        figure("Components with an identical copy",
                table(book, "Duplicates").stream().filter(r -> "Identical".equals(r.get("Match"))).count());
        figure("Components with a near-identical copy", (long) metric(Metric.NEAR_DUPLICATES));
        figure("Components with a similar copy", result.components.duplicates.stream().filter(d -> d.similarity < 80)
                .flatMap(d -> java.util.stream.Stream.of(d.componentA, d.componentB)).distinct().count());
        figure("Missing components used in content", (long) metric(Metric.UNRESOLVED_TYPES));
        figure("Rows on the Issues sheet", table(book, "Issues").size());
        health();
    }

    /** The score arithmetic, from the ratings the Metrics sheet shows. */
    private void health() {
        Map<String, List<Integer>> points = new LinkedHashMap<String, List<Integer>>();
        Map<String, BusinessSummary.Value> byLabel = new LinkedHashMap<String, BusinessSummary.Value>();
        for (BusinessSummary.Value value : summary.metrics) {
            byLabel.put(value.label, value);
        }
        for (Map<String, String> row : table(book, "Metrics")) {
            List<Integer> area = points.computeIfAbsent(row.get("Area"), k -> new ArrayList<Integer>());
            String rating = row.get("Rating");
            if (!"For information".equals(rating)) {
                // the workbook says the colour; what it adds to the score follows the colour and the distance from the limit
                BusinessSummary.Value value = byLabel.get(row.get("Measure"));
                assertEquals(rating.toLowerCase(java.util.Locale.ROOT), value.status, row.get("Measure"));
                int added = com.dept.addons.core.audit.summary.SummaryCalculator.points(Metric.fromId(value.id), value.value, value.status);
                assertEquals(String.valueOf(added), row.get("Points"), row.get("Measure"));
                area.add(added);
            }
        }
        double sum = 0;
        int areas = 0;
        for (Map.Entry<String, List<Integer>> area : points.entrySet()) {
            if (area.getValue().isEmpty()) {
                continue;
            }
            long score = Math.round(area.getValue().stream().mapToInt(Integer::intValue).average().getAsDouble());
            List<String> line = overviewRow(book, area.getKey());
            assertEquals(String.valueOf(score), line.get(1), area.getKey());
            assertEquals(words(score), line.get(2), area.getKey());
            sum += score;
            areas++;
        }
        long overall = Math.round(sum / areas);
        assertEquals(Integer.valueOf((int) overall), summary.overallScore);
        List<String> line = overviewRow(book, "Overall health score (0 to 100)");
        assertEquals(String.valueOf(overall), line.get(1));
        assertEquals(words(overall), line.get(2));
    }

    private static String words(long score) {
        return score >= 80 ? "Good" : score >= 50 ? "Needs attention" : "At risk";
    }
}
