# Architecture and strategy

Audience: AEM developers who will contribute to this project, and the owner reviewing the direction.

Status: design plus a compiling walking skeleton. Phase 0 (runtime proof) is **done for AEM as a Cloud Service on the
local SDK** ([PHASE0-AEMAACS.md](PHASE0-AEMAACS.md)) **and for AEM 6.5 LTS on a local quickstart**
([PHASE0-AEMLTS.md](PHASE0-AEMLTS.md)). It has **not** run on classic AEM 6.5.x or on a real Cloud Service or AMS
environment. Statements are marked **Verified** (checked, with the evidence) or **To verify**.

## 1. Decisions taken

| Topic | Decision |
| --- | --- |
| Product | A strong base setup with the features below. Teams add project-specific customisations on top and deploy. |
| VS Code extension | **Retired and removed.** Its source survives only as a git archive; [context.md](context.md) records how it implemented each feature and is the reference for what to build. |
| Names | Organisation `dept`; Maven groupId and Java package `com.dept.componentcatalog`. |
| Repositories | **Three**: two private development repositories, one per platform (AEMaaCS, flavour `aemaacs`; AEM 6.5 and 6.5 LTS, flavour `aemams`), and one public distribution repository. A project that customises the product works on a **branch named after the project** (org standard). GitHub Actions in the private repositories publish the built package and bundle, with the change log, to the public one (section 3). |
| Platforms | AEM as a Cloud Service (`aemaacs` repository) and AEM Managed Services (`aemams` repository), where `aemams` covers **AEM 6.5.x and AEM 6.5 LTS**. |
| Consoles | **Two separate Author consoles**: *Component Audit* and *Component Catalog Setup* (micro-site). |
| Data source | The live Author repository through the session. No content-package or offline analysis. |
| Micro-site delivery | The micro-site reads a **pre-generated JSON snapshot**, so Publish does no scanning and carries no load. |
| Report format | Excel (`.xlsx`) with open-source Apache POI; fallback **CSV plus a Markdown summary**. |
| Notification | Always implemented: Inbox notification (verified on the Cloud SDK), with a workflow fallback for runtimes where it does not work (section 5.4). |
| "Where used" in the Publish snapshot | **Published pages only**, decided by the `cq:lastReplicationAction` property (section 5.3). |
| Customisation model | **Embed and extend**: teams embed the base package and extend it through small versioned APIs and overlays; forking stays possible. |
| Build order | Shared scan core, then the Setup console, then the Audit console. |
| Phase 0 order | AEM as a Cloud Service (done), AEM 6.5 LTS (done); classic AEM 6.5.x still needs a runtime. |

## 2. Scope

**Covered**

1. **Component Catalog Setup console.** Choose which `/apps`, `/conf` and `/content` paths feed the library, taxonomy and
   branding, site domains and feature toggles; generate and refresh the snapshot; activate it to Publish.
2. **Component library micro-site** as ordinary source (Java, HTL, JS, CSS, OSGi config), served from the snapshot: catalog
   with fuzzy search and filters (including the "N more" menu for 40+ groups), detail views for business, authors and
   tech, "where used", duplicates and quality score, README and dialog fields.
3. **Component Audit console.** Choose *overall*, *templates*, *components with pages*, *components with templates*, or
   individual components and templates; a background Sling job reads the live repository; the report lands in a
   restricted DAM folder and the requester is notified. Full parity with the extension's report: component inventory
   and classification, duplicates (exact and near, same-site and cross-site, which copy to keep, how to fix), usage per
   component (pages, templates, Experience Fragments; used, used via proxies, unused), pages, templates (used and
   unused, policies), Experience Fragments, Content Fragments and models, unresolved references, cross-site reuse,
   recommendations and the summary. Report rules: one item per row, merged parent cells, nothing truncated.
   **Unused and duplicate sections are an option the requester is asked about when generating the report**, per asset
   type: Components, Templates, Experience Fragments, Content Fragments (all ticked by default). Unused means referenced
   by nothing. Duplicate detection exists today only for components; for templates, Experience Fragments and Content
   Fragments it is **new analysis** (proposed: structural fingerprint ignoring titles, ids and dates; for Content
   Fragments the same model with identical element values), so it has no reference result in the extension and its
   definitions must be confirmed before it is built.
4. **Extension points** so project teams customise without forking (section 5.6).

**Not covered**

- Package-based or offline analysis (the session already sees the content).
- Any scanning, query or JCR read on Publish: Publish only serves static files.
- AI or Python: **nothing in the audit uses either**. It is deterministic, rule-based code (parsers, rules, hashing),
  so it ports to Java one to one. The "summary" is the Executive Summary sheet built from those rules.

## 3. Repositories, branches and publishing

```
 private: AEMaaCS repository (flavour aemaacs)  --+
                                                  |  GitHub Actions: build, test, publish
 private: AEM 6.5 repository (flavour aemams)   --+------------------------------------+
                                                                                       v
                                         public: distribution repository
                                           <flavour>/<project>/<version>/  bundle, package, SHA256SUMS, RELEASE.json
                                           <flavour>/<project>/CHANGELOG.md, CONTEXT.md, LATEST
```

**Two private repositories, same functionality.** Each is a complete project at its root (`pom.xml`, `core/`, `docs/`,
`tools/`). The AEM 6.5 repository started as a copy of the AEMaaCS repository's history, so shared changes merge across.
Their `main` branches differ only in `<name>`, `<flavour>` and the `aem.api.*` properties of the root `pom.xml`
(`CHANGELOG.md` is per repository). `tools/check-parity.sh <other repository>` compares the committed trees and fails on
any other difference; CI runs it on `main` when the sibling repository is configured. Both compile the same source, so a
call that exists on one platform only breaks the other build.

**Branches.** `main` is the shared base. A project works on a branch named exactly like the project (lower case, digits,
`.`, `_`, `-`, no `/`); names with a `/` are working branches and are never published. Rules and the sync workflow are in
[../CONTRIBUTING.md](../CONTRIBUTING.md).

**Publishing.** The *Release* workflow is run by hand on a branch. It builds and tests, then `tools/publish-artifacts.sh`
copies the bundle and (once the module exists) the content package into the public repository under
`<flavour>/<project>/<version>/`, with checksums, `RELEASE.json`, the change log and `docs/PUBLIC-CONTEXT.md`.
The public repository receives binaries as committed files, which is simple and browsable; if it grows too large the
same script can attach the files to GitHub Releases instead.

**Verified locally:** the parity check passes on the real pair and on a changelog or platform-line difference, and fails
for a differing shared file and for a `pom.xml` line outside the platform lines. The publish script, run against a
throw-away public repository, produced the layout above for both flavours, for `main` and for a named project, pushed it,
wrote checksums that verify, published the content package only by its exact name, and refused an invalid project name, a
dirty working tree and a missing required package. A shared change merged from the AEMaaCS repository into the AEM 6.5
repository without a conflict. **Not verified:** the two workflows themselves (no remote exists yet), the parity job, and
a release from a real project branch (only `main` and `--project` were run).

The Phase 0 runtime probes are kept as the tag `phase0-probe` in each repository (not product code).

## 4. Compatibility: what is verified

### 4.1 Why each repository compiles against its own API

Package versions differ between platforms (**Verified**, `Export-Package` of `aem-sdk-api 2026.10` against `uber-jar 6.5.21`):

| Package | Cloud Service SDK | AEM 6.5.21 |
| --- | --- | --- |
| `org.apache.sling.settings` | 1.4.0 | 1.3.1 |
| `org.apache.sling.event.jobs.consumer` | 1.3.0 | 1.2.1 |
| `com.adobe.granite.taskmanagement` | 1.3.0 | 1.2 |
| `com.day.cq.dam.api` | 1.37.1 | 1.28.1 |
| `com.google.gson` / `jackson.databind` | 2.14.0 / 2.22.2 | 2.8.9 / 2.16.2 |

A bundle's `Import-Package` ranges come from the API it was compiled against. The skeleton built against the cloud SDK
imports `org.apache.sling.settings;version="[1.4,2)"`, which 6.5.21 (1.3.1) does not satisfy. Built against
`uber-jar 6.5.0` it imports `[1.3,2)`, which both 6.5.21 and Cloud Service satisfy.

### 4.2 One AMS bundle for 6.5.x and 6.5 LTS

**Verified** by simulating resolution: take the oldest 6.5 API as the floor for every package the audit will use and
compare against 6.5.12, 6.5.25, 6.5 LTS (6.6.0, 6.6.3) and Cloud Service (2025.8, 2026.10). Every package keeps its major
version and meets the floor: Sling API and resource, jobs, settings, scheduler, service-user mapping, Granite task
manager and workflow, replication, DAM and WCM APIs, `javax.json`, slf4j and the POI packages.
Findings that shape the code:

- `org.apache.sling.api.request.builder` is **absent in 6.5.0**, so shared code must not use it.
- The JCR API labels differ per platform build (`javax.jcr.query` is 1.1 on 6.5.x and 2.0 on LTS and cloud) **but the
  runtime is fine**: on the SDK runtime the `org.apache.sling.jcr.jcr-wrapper` bundle exports every `javax.jcr*` package
  at both 1.1 and 2.0. **To verify** on the 6.5 runtimes.
- The Sling servlet API is **`javax.servlet` on every platform tested**, including Cloud Service and 6.5 LTS (jakarta
  classes are present but unused by Sling's API), so servlets can be shared as they are.
- AEM 6.5 LTS runs on Java 17 or newer (per Adobe's requirements, not checked here); our bytecode is Java 8, which runs there.

### 4.3 Platform API surface the audit needs

**Verified** by compiling one probe (not committed) with `--release 8` against Cloud Service SDK 2025.8 / 2026.7 /
2026.10 and `uber-jar` 6.5.0 / 6.5.12 / 6.5.21 / 6.5.25 / 6.6.0 / 6.6.3: all of it compiles everywhere.

| Need | API | Note |
| --- | --- | --- |
| Background job, progress, stop | `JobExecutor`, `JobExecutionContext`, `JobManager.createJob(...)`, `stopJobById` | identical |
| Inbox notification | `TaskManager.createTask`, `TaskManagerFactory.newTask("Notification")` | identical. **Verified on the Cloud SDK and on 6.5 LTS**: appears in the Inbox and the header bell. **To verify** on classic 6.5.x |
| Workflow fallback | `WorkflowSession.getModel / startWorkflow`, `WorkflowData` | identical |
| Activate to Publish | `Replicator.replicate(Session, ACTIVATE, path)` | identical. **Verified on the Cloud SDK and on 6.5 LTS** with a running Publish (anonymous GET returns the JSON). **To verify** on classic 6.5.x |
| Write to the DAM | `AssetManager.createOrUpdateAsset(path, Binary, mime, autoSave)` | exists everywhere, **deprecated on Cloud Service**. **Verified on the Cloud SDK and on 6.5 LTS**: it works, as does writing `dam:Asset` nodes directly; both give processed assets. One `DamWriter` class hides the choice (default `AssetManager`, node fallback) |
| Excel | POI `xssf.streaming`, `Sheet.addMergedRegionUnsafe`, `createFreezePane`, `setAutoFilter`, `SXSSFWorkbook.dispose` | identical signatures. **Verified on the Cloud SDK** (bundle `com.adobe.granite.poi` 2.1.0; 100,000 rows with 60,000 merged regions in 0.8 s) **and on 6.5 LTS** (bundle 2.1.2; 1.0 s). **To verify** on classic 6.5.x |
| Author-only guard | `SlingSettingsService.getRunModes()` | identical |
| Service access | `ResourceResolverFactory.getServiceResourceResolver` | identical |

A call that does differ: `Task.getUUId()` exists on Cloud Service and not on 6.5, so a probe using it compiles against
the SDK and fails against `uber-jar 6.5.0`. Such differences surface as compile errors.

**Bundle manifest rule (found in Phase 0).** The OSGi annotations library must stay at R6 and come first on the
classpath. With the 1.5 annotations that the SDK pulls in, bnd writes a requirement for a DS 1.5 runtime, which an older
AEM 6.5 SCR cannot satisfy: the bundle would not resolve there although everything compiled. `ManifestCompatibilityTest`
fails the build if a DS requirement above 1.3, a Java above 8 or a `jakarta` import appears.

Portability rules: Java 8 bytecode and API; no dependence on library versions the platforms disagree on (Gson and
Jackson are avoided: JSON is written by a small streaming writer in our own code); no deprecated call unless recorded
above; Sling API only through types present in the 6.5.0 floor.

## 5. Runtime design

### 5.1 Author only, twice
Every audit and setup component uses `configurationPolicy = REQUIRE`, and its configuration exists only under
`config.author`, so nothing is registered on Publish. `RunModes.isAuthor` is the second guard. The consoles live under
`/apps` but are linked only from the Author Tools menu and are not exposed by the Dispatcher.

### 5.2 Reading content efficiently (the Oak question)
Principle: **never run one huge query**. **Measured on the Cloud SDK and, with identical numbers, on 6.5 LTS:** Oak aborts a query that reads or traverses more
than 100,000 nodes ("The query read or traversed more than 100000 nodes"). One query for every component node aborted
at 99,118 rows; even an equality query on one resource type (about 63,000 matches) aborted, because nothing indexes
`sling:resourceType`. Listing 50,135 pages through the page index took 183 ms (276 ms on LTS). **To verify** on classic 6.5.x.

- **Pages** are found by walking `cq:Page` children through the repository API, not by a query. Tree walking is not
  subject to the query limit and needs no index.
- **Per page**, only `jcr:content` is read, in one pass, collecting `sling:resourceType`, the template and the
  fragment references; the walk never descends into child pages from inside `jcr:content`.
- **No custom Oak index in version 1.** Usage and template counts come from the same walk, so nothing has to be
  deployed to Oak (on Cloud Service an index change needs a full deployment and a reindex). An index stays an optional
  accelerator if measurements show it is needed.
- **Content Fragments** live under `/content/dam`, which is too large to walk; they are found with a query on the
  OOTB DAM index, partitioned by folder so that each query stays under the limit, and a query that is aborted is split
  automatically.
- **Hot loop** uses the JCR node API where it measurably beats the Resource API (benchmarked in Phase 0).
- **Throttling and safety:** one audit at a time, configurable pause between pages and optional parallelism (default 1),
  a maximum run time, progress per page and a check for a stop request between pages.
- **Memory:** compact structures only (page and component indexes as integers, strings stored once); the report is
  written row by row.
- **Incremental refresh** (re-read only pages whose modification date changed) is a later optimisation. The audit
  defaults to a full scan, because "no assumptions" outranks speed.
- **Benchmark (measured):** 50,135 pages and 2.65 million nodes were walked in 4.7 s with the JCR API (about 560k
  nodes/s) and 6.5 s with the Resource API (about 410k nodes/s) on the Cloud SDK, and in 6.2 s and 8.1 s on 6.5 LTS, so
  the hot loop uses the JCR API. Both are local stores; Cloud Service Author uses a clustered remote store, so real
  times will be longer and these are lower bounds. The benchmark still has to run on a real Cloud Service Author and on
  classic 6.5.x.
- **Restart behaviour (measured on both runtimes):** after the JVM was killed mid-job, the job came back and re-ran
  from its first step (its persisted counter looked stale for about 15 s first), so a run must be safe to repeat from
  scratch.

### 5.3 Component Catalog Setup console and the Publish snapshot
Console under Tools. The admin sets:
component roots (`/apps/...`, auto-discovered and selectable), optional `/conf` roots (templates, policies, Content
Fragment models), optional `/content` roots (pages for usage), exclusions, group taxonomy, branding, site domains,
feature toggles, what "where used" shows (counts only, **published pages only** (decided, the default), or all pages) and an
optional schedule. Settings live in mutable content under `/conf/dept-component-catalog` (shipped with merge-mode so a
deployment does not overwrite admin edits; **To verify**).

A background job then writes the snapshot: `catalog.json` plus shards for usage and duplicates, into a DAM folder, and
optionally activates the snapshot and the library page to Publish with the replication API (the service user needs the
replicate privilege on those paths).

**Published** means `cq:lastReplicationAction_publish` (or, where only the generic property exists,
`cq:lastReplicationAction`) on the page's `jcr:content` is `Activate`. **Verified on the Cloud SDK and on 6.5 LTS**: it is
set on activation, a never-activated page has no such property, and Publish serves the activated pages and returns 404
for the others. **Caveat found on LTS:** the status is written when replication is *requested*; with a broken agent
Publish returned 404 for a page the Author already marked `Activate`, and LTS wrote only the generic properties. So the
snapshot lists pages whose replication was requested, not pages proven to be on Publish; the job reports the publish
agent's queue and warns when it is not empty.

On Publish the micro-site reads only those static files: no servlet, no query, no repository scan. **Verified on the
Cloud SDK:** a JSON asset written on Author and activated is served by Publish to an anonymous request, with missing
parent folders created automatically. The Dispatcher
allows and caches the snapshot path (a snippet ships with the project); re-activation flushes the cache. The same page
works on Author. The extension already worked this way (a generator service wrote the catalog JSON into the DAM), so
this keeps the proven shape and removes the Oak index and per-request overlay.
**To verify:** the Dispatcher serving the snapshot path, and a real Cloud Service environment (the SDK needed its
replication agent pointed at the local Publish).

### 5.4 Component Audit console, job, report and notification
Console under Tools: choose the analysis type, the roots, optional individual items, **which asset types get unused and
duplicate sections** (Components, Templates, Experience Fragments, Content Fragments), the duplicate threshold and the
**format**; a list of runs with status, progress, stop and download.

**Job.** Topic `dept/componentcatalog/audit/run`; one dedicated queue (single job at a time, minimum thread priority,
small retry count). The job carries a validated `AuditRequest`; every job node is re-validated because it is repository
content. It is **restart-safe**: Sling re-runs a job after a failure or restart (and Cloud Service pods are replaced
during deployments), so a run starts from scratch and overwrites its own output.

**Report.**
- **Excel (default):** Apache POI streaming (`SXSSF`), provided by AEM, so it is open source and memory-bounded. Merged
  parent cells and one-item-per-row lists, as the extension's report does today; sheets continue as `(2)` past the
  row limit. POI imports are optional, so the bundle still starts if POI is missing.
- **Fallback (automatic if POI cannot be loaded, or chosen in the console):** a zip with **one CSV per sheet plus
  `SUMMARY.md`**. CSV cannot merge cells, so parent values repeat on every row, which also makes the data easy to
  filter.
- The summary (Executive Summary sheet or `SUMMARY.md`) is generated from the same rules as the rest of the report.

**Notification: implemented. Verified on the Cloud SDK:** both a `Notification` task and a default task, created by the
service user for another user, appear in the Inbox list and in the header bell, with a **Payload** action for the
content path. The `Notification` type is used. On runtimes where that fails, the order is:
1. `TaskManager` task of type *Notification* (the standard Inbox notification);
2. a default `TaskManager` task assigned to the requester;
3. a workflow started on the report path (payload = the report asset) with a participant step for the requester, as
   proposed. It needs the model deployed (design-time and runtime copies), so it is the last resort.
All three APIs compile on every platform. The first one that appears in the Inbox on the SDK and on 6.5 LTS is used.

### 5.5 Security
Console, report folder and setup settings are restricted to an auditors group (ACL). Jobs run as a **service user**
(created by RepoInit under `config.author`) with read on `/apps`, `/libs`, `/conf`, `/content`, write on the report,
snapshot and job-state folders, and the privileges to create tasks and replicate. The snapshot folder is intentionally
readable on Publish, so **the snapshot never contains more than the Setup console is set to expose** (default: no page
paths beyond published pages). RepoInit use is **to verify** on the 6.5 runtimes.

### 5.6 Extension points (project customisation)
Teams embed the base `all` package in their own project and extend it, instead of forking:
- OSGi services implementing small, versioned API interfaces (for example an `AuditContributor` that adds checks and
  sheets, and a `CatalogEnricher` that adds fields to catalog entries), exported with semantic versions;
- Sling Resource Merger overlays for the console and micro-site UI, clientlib categories for styling;
- configuration through OSGi and `/conf`.
Forking stays the escape hatch. The API set is kept deliberately small; it is defined in Phase 1.

## 6. Which paths are read

| Path | Used for | Needed |
| --- | --- | --- |
| `/apps/<app>/components` | component definitions: title, group, dialog, scripts, super type | yes (selected in the console) |
| `/libs/**` | resolving super types to classify OOTB, proxy and overlay components | automatic, read-only |
| `/conf/<site>/settings/wcm/templates`, `.../policies` | templates, policies, allowed components, unused templates | for template analyses |
| `/apps/<app>/**/templates` | static (legacy) templates | optional |
| `/conf/<site>/settings/dam/cfm/models` | Content Fragment models | optional |
| `/content/<site>` | pages: component and template usage | for usage |
| `/content/experience-fragments/<site>` | Experience Fragment usage | optional |
| `/content/dam/<site>` | Content Fragments | optional |
| `/content/dam/dept-component-catalog/...` | snapshot and reports (written) | always |
| `/var/dept-component-catalog/...` | job state (written) | always |

## 7. Porting the audit, with the extension as the oracle

The extension's TypeScript audit (about 5,300 lines) is ported to Java. [context.md](context.md) specifies its rules, the
report layout and the generated runtime, with the source file and function to open for each. To keep the "100% accurate,
no assumptions" bar, the extension's engine stays the **reference**: the same content is analysed by both and the numbers
must match (pages, templates, usage counts, unused components, duplicate pairs, unresolved references).

The engine is no longer in the working tree. It is built from the git archive, and `docs/reference/oracle-sample/` holds a
small project and content package with the expected JSON, so the Java port has a first acceptance fixture. The real
content the extension analysed earlier (7,081 pages, 71 templates, unresolved templates) is the larger one and is not in
any repository. How to run the engine: [context.md](context.md), last part.

## 8. Phases

| Phase | Content | Exit criterion |
| --- | --- | --- |
| 0 | **Runtime proof and benchmark.** Cloud SDK: **done** ([PHASE0-AEMAACS.md](PHASE0-AEMAACS.md)). AEM 6.5 LTS: **done** ([PHASE0-AEMLTS.md](PHASE0-AEMLTS.md)). Classic AEM 6.5.x: **pending**, no runtime on hand | checklist green on each runtime; classic 6.5.x sign-off needs a real AMS environment |
| 1 | **Shared scan core**: component discovery and classification, page-centric traversal, templates, Experience and Content Fragments, duplicates | numbers match the extension on the acceptance fixture |
| 2 | **Catalog Setup console**, snapshot generation, micro-site source, Publish delivery | library works from the snapshot on Author and Publish |
| 3 | **Audit console**, job, XLSX and CSV plus Markdown output, notification | end to end in both repositories |
| 4 | Hardening: large-repository run, restart behaviour, CI matrix, extension points, docs, licence | budgets met |

## 9. Open decisions

1. **Who may open the Publish micro-site** (public, SSO or IP-restricted). The snapshot is safe by default (published
   pages only), but the audience decides the Dispatcher and CDN rules.
2. **Duplicate analysis for templates, Experience Fragments and Content Fragments** is new work; confirm the
   definitions in section 2 before it is built.
3. **Licence, ownership and contribution model.** Apache-2.0 with DCO sign-off is the usual fit for the AEM ecosystem,
   but it needs DEPT legal agreement before the distribution repository is made public (it has no licence file yet, so
   by default all rights are reserved). The retired extension's `LICENSE` is MIT with the copyright line "Pidilite
   Industries Limited"; the Java port re-implements that extension's logic (see [context.md](context.md)), so who owns that
   logic, and whether it may be reused and published under DEPT's name, has to be settled first.
4. Confirm the package spelling `com.dept.componentcatalog` (the request read `componentctalog`).
5. **A classic AEM 6.5.x runtime** (quickstart jar and licence, or an AMS development environment). AEM 6.5 LTS has been
   run; classic 6.5.x has an older Felix SCR, Sling API and POI, so the AEM 6.5 repository still needs its own run there.
6. **Names of the three repositories** and the organisation they live in (folders are named
   `dept-component-catalog-aemaacs`, `dept-component-catalog-aemams` and `dept-component-catalog` as placeholders).
7. **Whether the distribution repository carries binaries as committed files** (current choice) or as GitHub Releases.
8. **Who may run the Release workflow** and whether project branches may publish to the public repository, or only
   `main`, since a project's build may contain project-specific content.
