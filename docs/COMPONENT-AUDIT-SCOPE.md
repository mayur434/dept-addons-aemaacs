# Component Audit: scope (add-on 2, AEMaaCS only)

Status: **DRAFT for owner sign-off**, 2026-11-26. Replaces the parked "Content Analysis" placeholder (ARCHITECTURE.md
sections 2 and 5.4) once confirmed. Where this file and ARCHITECTURE.md disagree, this file wins.

## 1. Name

**Recommended: "Component Audit"** (console tile: *Component Audit*; Java package `com.dept.addons.core.audit`; job topic
`dept/addons/audit/run`).

| Candidate | Verdict |
| --- | --- |
| **Component Audit** | Recommended. "Audit" is the enterprise term for a read-only, point-in-time, evidence-based report with findings and recommendations (as in Adobe's Best Practices Analyzer, Sonar, ISO audits). It is what the extension called it (`runAudit`, "DEPT Audit Report") and what the parked code already uses (`AuditRequest`). |
| Component Analysis | Reads as ad-hoc exploration, not a deliverable with findings. |
| Content Analysis | The parked name; promises Pages / Templates / XF / CF analysis that v1 only covers as far as components use them. |
| Component Health Check | Good for a dashboard, but the output here is a report document, not a live status. |

Report title kept from the extension: *Enterprise Component Analysis & Recommendations Report*.

## 2. AEMaaCS only (how no tokens go to the 6.5 repository)

- Built **only in `dept-addons-aemaacs`, on branch `feature/component-audit`** (a `/` in the name, so it cannot be mistaken
  for a project branch). `main` of both repositories stays as it is, so `tools/check-parity.sh` keeps passing and Component
  Inventory work continues on `main` as before.
- Nothing is merged into `dept-addons-aemams`, built against `uber-jar`, or verified on 6.5 until the owner unparks 6.5 for
  this add-on. No 6.5 compatibility probes, no 6.5 notes in this document.
- The branch is rebased on `main` whenever Component Inventory changes the shared code it reuses (section 4).
- Java 8 bytecode and the existing portability rules stay (they cost nothing and keep a later 6.5 merge cheap).
- When the add-on ships, the owner chooses: merge to AEMaaCS `main` and let `check-parity.sh` compare against a tag, or
  port to 6.5 then.

## 3. What already exists (fetched)

| Source | What it holds | Use |
| --- | --- | --- |
| `docs/context.md` Part 3 (Audit engine) | Data model, `runAudit` pipeline, classification (`ootb`, `proxied`, `proxied-customized`, `custom`), usage and "indirect via proxy" rules, unused rules, duplicate algorithm (file-hash similarity, G1/G2 candidate pairs, threshold 50), 24 recommendation rules with verbatim text, dialog analysis | **The specification to port** |
| `docs/context.md` Part 5 (Excel report) | 14-sheet workbook, shared rules (one item per row, merged parents, nothing truncated), formatting, limits, CSV + Markdown fallback | Report writer spec |
| `docs/context.md` Part 7 | How to build and run the extension's engine from the archive | **Oracle**: same content in both, numbers must match |
| `docs/context.md` Part 6, D1 to D14 | Port decisions; D14 (who owns component analysis) | Answered by this file: Component Audit owns it |
| ARCHITECTURE.md 4.3, 5.2, 5.4 | Verified APIs (job, POI SXSSF 100k rows in 0.8 s, Inbox `Notification` task, DAM write), Oak 100k-node limit, page-walk benchmark (50,135 pages in 4.7 s), job/report/notification design | Runtime design, already proven on the Cloud SDK |
| `core/.../contentanalysis/` | `AnalysisType` (overall, templates, components-pages, components-templates), `AuditRequest` (validated job properties, threshold 50, 50-entry and 2048-char caps) + tests | Kept and renamed into `core/.../audit/`; analysis types trimmed to section 5 |

### Reused from Component Inventory (no new code)

| Piece | Reuse |
| --- | --- |
| `ComponentScanner`, `DialogReader`, `ResourceTypes` | Component discovery from `/apps/<project>/components` via `ComponentManager#getComponent`, dialog fields |
| `UsageCollector` + shipped Oak index `dept.componentUsage-custom-1` | Per-component page usage without the 100k-node abort |
| `Quality` | Quality score column |
| `ProjectDiscovery`, `ProjectResolution`, `RepositoryCheck`, `SettingsValidator` | Project picker and strict folder validation in the console |
| `RefreshJob`, `RunRecords`, `RunBudget`, `SnapshotStore` (DAM write) | Job, run history, stop/timeout, writing the report asset |
| Console shell (tabs, sticky Save bar, `data-tip` tooltips, live `validate` endpoint) | Same look and behaviour for the audit console |

## 4. In scope (v1)

**Console** (Tools > DEPT Addons > *Component Audit*, Author only): pick project(s) (same picker as Inventory), analysis
type, optional individual components, duplicate threshold, which "unused" and "duplicate" sections to include, format;
Run / Stop; list of runs with status, progress and Download.

**Job**: one Sling job at a time, restart-safe (re-runs from scratch, overwrites its own output), progress per step,
stop check between pages, maximum run time. Service user read-only on `/apps`, `/conf`, `/content`; write only to the
report folder.

**Analysis** (ported 1:1 from context.md Part 3, against the live repository instead of source files):

1. Component inventory and classification, super-type chain (max 10, cycle-safe), Core Components version hint,
   overlay detection, dialog analysis (Touch UI, classic, inherited).
2. Usage per component: pages, template structure/initial content, Experience Fragment variants; `used`, `indirect`
   (via proxies), `unused`.
3. Duplicate detection between components (exact / near, same-site / cross-site, which copy to keep, remediation text),
   hashing the component's `nt:file` children in JCR instead of files on disk.
4. Cross-site reuse by component base name.
5. Templates **as they relate to components**: which templates contain or allow each component (policies), unused
   templates, pages without a template.
6. Experience Fragments **as they relate to components**: components inside XF variants, unreferenced XFs.
7. Unresolved references (resource types used in content but defined nowhere) and legacy foundation usage.
8. Recommendations: the extension's 24 rules (context.md Part 3 section 6.3), minus the ones in section 6.

**Report**: Excel via POI SXSSF (default), automatic CSV + `SUMMARY.md` zip fallback. Sheets: Cover, Executive Summary,
Component Inventory, Classification Detail, Duplicate Analysis, Usage Analysis, Component-Page Map, Pages, Templates,
Experience Fragments, Unresolved References, Cross-Site Reuse, Recommendations. Stored under
`/content/dam/dept-addons/audit/<run-id>/`, readable only by the requester's group.

**Notification**: Inbox `Notification` task to the requester with the report as payload (verified on the Cloud SDK).

**Acceptance**: run the extension engine (context.md Part 7) on a content package exported from the owner's local SDK
for one project (e.g. `pidilitecorporatewebsite`), run Component Audit on the same instance, every count and row matches
or the difference is explained by a recorded decision. Plus `mvn clean verify` green including the Cloud analyser, and the
console checked by browser screenshot.

## 5. Analysis types (trimmed)

| Id | Includes |
| --- | --- |
| `overall` | Everything in section 4 |
| `components-pages` | Inventory, classification, usage, Component-Page Map, unused, recommendations |
| `components-templates` | Inventory, templates containing/allowing each component, unused templates |
| `duplicates` | Inventory, Duplicate Analysis, Cross-Site Reuse, consolidation recommendations (no content read, fast) |

The parked `templates` type folds into `components-templates`.

## 6. Out of scope (v1)

- AEM 6.5 / AMS (section 2).
- Content Fragments and CF models (DAM is too large to walk; headless use is invisible to a content scan). Candidate v2.
- Duplicate detection for templates, XFs or CFs (new analysis with no oracle; definitions not agreed).
- Sling Model detection: the repository has no source for it (context.md D8). Drops the `[sling-model]` duplicate pseudo-file,
  the "HTL component has no Sling Model" rule (22) and the "Core model override" column.
- Page-level analysis beyond component usage (SEO, accessibility, metadata, performance).
- Anything on Publish; any Dispatcher change; content-package or offline input.
- Automatic fixes. The report recommends; nothing in the repository is changed.
- Scheduling recurring audits (v2; the Inventory cron code makes it cheap later).

## 7. Open decisions for the owner

1. **Name**: "Component Audit" (recommended) or another.
2. **Usage source**: reuse Inventory's index query per component (fast, already shipped) or walk the page tree (needed for
   the Pages sheet and template-per-page anyway; 4.7 s per 50k pages locally). Recommended: **one page walk** that fills
   both, so pages, templates and XFs come from the same pass; the index stays Inventory's.
3. **Usage counting**: all pages on Author, or only activated pages (Inventory's default where-used mode)?
4. **Duplicates in the audit**: Inventory parked them for the micro-site; the audit report is where they belong. Include?
5. **Report access**: which group may read `/content/dam/dept-addons/audit` (default: `administrators` plus a new
   `dept-addons-auditors` group).
6. **Retention**: keep the last N reports per project (default 10) or keep all.
7. **Format**: Excel default with automatic CSV fallback, as recorded, or offer CSV in the console as well.

## 8. Phases

| Phase | Delivers | Done when |
| --- | --- | --- |
| A | Rename parked code to `audit`, branch, console skeleton + validation, job with run history | Console runs an empty job on the local SDK, browser screenshot checked |
| B | Component inventory, classification, dialogs, duplicates, cross-site reuse (no content read) | `duplicates` type matches the oracle |
| C | Page walk: usage, Component-Page Map, Pages, Templates, XFs, unresolved | `overall` matches the oracle on one real project |
| D | Excel + CSV fallback, recommendations, executive summary, DAM write, Inbox notification | Report downloaded from the console and opened |
| E | Hardening: run budget, stop, restart, large project run, Cloud analyser | Owner sign-off |
