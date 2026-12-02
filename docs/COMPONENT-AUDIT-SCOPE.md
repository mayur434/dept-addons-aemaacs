# Component Audit: scope and technical workflow (add-on 2, AEM as a Cloud Service and AEM 6.5 LTS)

Status: **v6, phases A to F built and then changed by the owner**, 2026-11-30. **Section 19 describes the product as it is
now** and applies over every earlier section, which is kept as history; after it, section 18 applies over the plan.
Since 2026-12-02 (owner): a run of the same question reads only the pages that changed (`fullReadEveryDays`, section 19 and
the user manual, "Limits"); derived runs and the reuse of results (section 15.3) were removed; the health score follows how far
a measure is beyond its limit; duplicates lead with the components involved. Checks that need a client environment or a client review are open
([BACKLOG.md](BACKLOG.md)). Replaces the parked "Content Analysis" placeholder (ARCHITECTURE.md sections 2 and 5.4).
Where this file and ARCHITECTURE.md disagree, this file wins.

Owner requirements (2026-11-26 / 27):
1. **Two analyses per run**: a **Technical Audit** (developers, architects) and a **Business Summary** (account managers,
   project managers, business owners: metrics).
2. **Nothing real-time.** All processing in AEM back-end features (Sling Jobs, scheduled jobs, Inbox notifications).
3. **No impact on the instance**; built once for every DEPT client.
4. **Run cap per environment in OSGi config, enforced in the back end** (Production 1 per 3 days; since 2026-11-30 Stage and test environments 10 per day, section 17).
5. **Admin console**: every field self-explanatory, same layout as the Component Library Setup console, every validation
   handled in the console, no functional error ever shown.
6. **Housekeeping job** for every node the add-on stores, so the repository stays healthy.
7. **VERY STRICT: every query backed by an index, and no processing of any kind on Publish.**

## 1. Name and platform

- **Component Audit** (console tile *Component Audit*; Java package `com.dept.addons.core.audit`; job topics
  `dept/addons/audit/*`).
- **AEM as a Cloud Service and AEM 6.5 LTS** (owner, 2026-11-30; replaces "AEMaaCS only"), built from identical sources
  (section 18.7). Developed on branch `feature/component-audit` in `dept-addons-aemaacs`. Classic AEM 6.5 (not LTS) has
  not been run.

## 2. The two reports

| | Technical Audit | Business Summary |
| --- | --- | --- |
| Readers | Developers, architects, tech leads | Account managers, project managers, business owners |
| Language | AEM terms: resource types, paths, classifications | Plain words; no paths or resource types |
| Content | Section 3 | Section 4 |
| File | `Technical-Audit-<projects>-<yyyy-mm-dd>.xlsx` (CSV + Markdown zip if POI cannot load) | `Business-Summary-<projects>-<yyyy-mm-dd>.xlsx` (same fallback) + the same view in the console |
| Notified group | `dept-addons-audit-tech` | `dept-addons-audit-business` |
| Source | `analysis.json.gz` of the run | `summary.json.gz` of the run (same analysis, so the numbers always agree) |

## 3. Technical Audit

Ported 1:1 from context.md Part 3; the extension's engine is the oracle (context.md Part 7): same content, same numbers.

| Area | Detail |
| --- | --- |
| Component inventory | Every component, group, title, path, dialog type (Touch UI, classic, inherited, none), HTL/JSP, quality score |
| Classification | `ootb`, `proxied`, `proxied-customized`, `custom`; super-type chain (max 10, cycle-safe); overlays; Core Components version hint; legacy foundation |
| Usage | Per component: instances, pages, templates (structure / initial), XF variants; used / via proxies / unused; Heavy / Moderate / Light |
| Component-Page map | Every page, template and fragment each component is on |
| Pages | Template, components, fragments, unresolved components; **new from AEM:** published, last modified, live copy, language |
| Templates | Editable and static, status, policies, allowed components, pages per template, unused, draft/disabled with pages, pages with no template |
| Experience Fragments | Fragments, variants, where used, unused |
| Unresolved references | Resource types and templates used by content but defined nowhere; legacy components in content |
| Duplicates, cross-site reuse | **Kept** (owner, 2026-11-27; section 5.1) |
| Recommendations | **No sheet**; one fixed action sentence per metric in the Business Summary (owner, 2026-11-27; section 5.2) |

## 4. Business Summary

**4.1 Metrics matrix** (one row per metric): Area · Metric · Value (count and %) · Status (Green / Amber / Red) ·
Benchmark · Trend vs previous run · Business impact · Action · Effort (S / M / L). "Action" and "Effort" are fixed text
per metric (section 5.2).

| Area | Metrics | Default Amber / Red |
| --- | --- | --- |
| Component health | Total components; custom vs proxy vs OOTB share; average quality score; no dialog; no group | quality < 80 / < 60 |
| Usage | Unused custom components; components on < 3 pages; top 10 most used | unused > 10% / > 25% |
| Duplication | Exact duplicate pairs; near duplicates ≥ 80%; same component in several sites | > 0 / > 5 exact |
| Templates | Templates; unused; static in use; pages without a template | static in use > 0 = Red |
| Experience Fragments | Fragments; unused | > 20% / > 40% |
| Cloud readiness | JSP components; classic dialogs; /libs overlays; deprecated foundation; old Core versions | any > 0 = Red (old Core = Amber) |
| Content risk | Unresolved resource types; missing templates; disabled templates with pages | any > 0 = Red |
| Governance | Unused components still allowed by policies; inheritance deeper than 3 | > 0 = Amber |

**4.2 Site matrix**: rows = sites, columns = headline metrics. **4.3 Health score**: 0-100 per area and overall.
Benchmarks are defaults, editable per client in the console.

## 5. Duplicates and recommendations (decided 2026-11-27)

Owner decisions: **duplicate detection and cross-site reuse are kept**; **the Recommendations sheet is dropped**, and
each Business Summary metric carries one fixed action sentence. The logic is recorded below for reference.

### 5.1 Duplicate detection (and cross-site reuse)

**Logic (extension, `src/audit/duplicateDetector.ts`, context.md Part 3 section 6.2):**
1. For each component, list its files (`.content.xml`, `.html`, `.jsp`, `.js`, `.css`, `.less`, `.scss`, `.json`), the
   whole folder including dialogs and clientlibs.
2. Normalise each file (line endings; in `.content.xml` drop titles, descriptions, group, super type, icon, dates, users,
   namespaces) and take a SHA-256 fingerprint.
3. Candidate pairs only, not every pair: components with the same folder name, or with an identical HTL/JSP script
   (groups larger than 25 ignored). A component and its own versioned child are never paired.
4. Similarity = files with the same fingerprint / all files of the pair. 100% = exact, ≥ threshold (50) = near;
   same-site or cross-site. The copy to keep is the one used more.
5. Cross-site reuse: components with the same name in several sites, and the share of identical files.

**Cost:** reads only `/apps/<project>/components` (on Cloud Service `/apps` is part of the deployed code image, not the
content store) and never reads content. For a project of about 50 components that is a few hundred small files: a
fraction of a second of hashing. Pair comparison is bounded by step 3. **No measurable load; the content walk is where the
cost is.**

**Value:** it is the only source of the consolidation numbers (the most direct cost saving for a client) and of the
Duplication row of the Business Summary.

**Recommendation: keep it.** If dropped: no Duplicate Analysis or Cross-Site Reuse sheets, no Duplication area in the
summary, and the "file fingerprint" read in stage 2 goes away.

### 5.2 Recommendations

**Logic (extension, `generateRecommendations`, context.md Part 3 section 6.3):** 24 fixed rules. Each is a filter over
data the analysis already has (for example "classification is custom AND usage is unused"); when the filter matches at
least one item it emits one row: category, impact (high / medium / low), finding with the count, a fixed recommendation
text, and the affected items. No repository read, no learning, no weighting: a static rule table.

**Cost:** none worth measuring (in-memory filters over the analysis).

**Recommendation: drop the Recommendations sheet** (it repeats generic advice, as you say), **but keep one fixed "Action"
sentence per metric in the Business Summary**, because account and project managers need to know what a Red means.
That sentence lives in the metric definition; there is no rule engine. Rule 22 (Sling Model) is gone either way.

## 6. End-to-end technical workflow

### 6.1 Rules that hold at every step

- **Request threads never analyse.** A request may only validate and enqueue a job, read a stored run record, or stream
  a stored file.
- **Author only** (section 9). Service user reads `/apps`, `/libs`, `/conf`, `/content`, `/var/workflow/models`; writes only `/var/dept-addons/audit`, Inbox tasks and `/var/workflow/instances` (16.2).
- **Each stage is its own job topic** in one queue; it reads the previous stage's stored output, writes its own and
  enqueues the next. A failure or a pod restart retries only that stage. Every stage is idempotent.
- **Every stage checks** the kill switch and `JobExecutionContext.isStopped()` between batches.
- **Every query uses an index**, enforced with `OPTION(TRAVERSAL FAIL)` (section 9).

### 6.2 Sequence

```mermaid
sequenceDiagram
    autonumber
    actor Admin as Audit admin (console)
    participant Servlet as Audit API servlet (Author)
    participant Sched as Sling scheduled job (cron)
    participant Queue as Sling Job queue "dept-addons-audit"<br/>ordered, 1 thread, MIN priority
    participant Jobs as Stage jobs (JobExecutor)
    participant Repo as Oak repository (read-only)
    participant Var as /var/dept-addons/audit
    participant Inbox as AEM Inbox (TaskManager)
    actor Biz as Account / PM / business
    actor Tech as Developers / architects

    Admin->>Servlet: POST run (project, options)
    Sched-->>Queue: or: scheduled run in the off-peak window
    Servlet->>Servlet: validate (same validator as the console), permission, kill switch
    Servlet->>Var: run-cap pre-check (read quota ledger)
    alt cap reached
        Servlet-->>Admin: 429, "next run allowed at ..." (nothing queued)
    end
    Servlet->>Var: create run record (QUEUED)
    Servlet->>Queue: add job audit/prepare
    Servlet-->>Admin: 202 Accepted, runId (no waiting)

    Queue->>Jobs: 1. prepare
    Jobs->>Var: AUTHORITATIVE run-cap check + quota ledger entry (one atomic save)
    alt cap reached or lock held
        Jobs->>Var: status REJECTED
        Jobs->>Inbox: Notification to requester: rejected, next allowed time
    end
    Jobs->>Var: take lock, freeze settings + benchmarks, status RUNNING
    Jobs->>Queue: add audit/components

    Queue->>Jobs: 2. components
    Jobs->>Repo: read /apps/<project>/components (ComponentManager, cq:dialog, files)
    Jobs->>Var: stage-data/components.json.gz
    Jobs->>Queue: add audit/content

    Queue->>Jobs: 3. content (throttled, index-driven)
    Jobs->>Repo: facet query: every sling:resourceType used under each site root + counts (custom index)
    loop each resource type, each site partition
        Jobs->>Jobs: rate limit + JVM load/heap back-off, stop check
        Jobs->>Repo: sling:resourceType = $rt query (custom index), OPTION(TRAVERSAL FAIL)
        Jobs->>Var: append stage-data/usage.ndjson.gz, checkpoint
    end
    Jobs->>Repo: cq:template and fragmentVariationPath queries (custom index)
    Jobs->>Repo: page list (OOTB cqPageLucene) + page properties (jcr:content node only) + /conf templates
    Jobs->>Var: stage-data/pages.ndjson.gz
    Jobs->>Queue: add audit/analyse


    Queue->>Jobs: 5. analyse (no repository read)
    Jobs->>Var: analysis.json.gz

    Queue->>Jobs: 6. report (no repository read)
    Jobs->>Var: summary.json.gz, Technical-Audit.xlsx + Business-Summary.xlsx (POI streaming)

    Queue->>Jobs: 7. finalise
    Jobs->>Var: status SUCCEEDED, delete stage files, release lock
    Jobs->>Inbox: Notification to requester + business group, and to tech group (task ids stored on the run)

    Biz->>Servlet: console run page / download summary (stored file)
    Tech->>Servlet: download technical report (stored file)

    Note over Sched,Var: Daily: audit/housekeeping on the same queue (section 8)
```

### 6.3 Steps in detail

| # | Step (job topic) | Reads | Writes | AEM feature | Load | On failure / stop |
| --- | --- | --- | --- | --- | --- | --- |
| 0 | **Trigger**: console "Run" or scheduled run | Request, settings, quota ledger | Run record `QUEUED` | Sling servlet (Author only), `JobManager.addJob`; Sling scheduled jobs (`JobBuilder.schedule()`) | ms | Invalid → the console never sends it (section 7); cap reached → 429 + next allowed time; nothing queued |
| 1 | **Prepare** `audit/prepare` | Settings, run modes, quota ledger | Quota entry (atomic, 6.7), lock, frozen settings, `RUNNING` | Service user, `SlingSettingsService`, OSGi `AuditRunCap` | Tiny | Cap reached / lock held → `REJECTED` + Inbox notification |
| 2 | **Components** `audit/components` | `/apps/<project>/components` | `stage-data/components.json.gz` | Sling API reads; the shared readers of `common.component` | Small (code image) | Retry this stage |
| 3 | **Content** `audit/content` | Index results only (section 9.2): resource types used and their counts (facets), the nodes of each resource type, template and fragment references; page list; each page's `jcr:content` **node** (not its subtree); templates and policies under `/conf` | `stage-data/usage.ndjson.gz`, `stage-data/pages.ndjson.gz` + checkpoint | Oak queries on the custom index and OOTB indexes, traversal forbidden; JDK MXBeans for back-off | **The heaviest step**, but reads index hits instead of whole content trees; rate-limited, batched, lowest priority | Retry resumes from the checkpoint; stop → `STOPPED` + notification |
| 5 | **Analyse** `audit/analyse` | Stage files only | `analysis.json.gz`, kept data (15.3); `summary.json.gz` is written by the report step | Pure Java, Gson | CPU only | Retry |
| 6 | **Report** `audit/report` | Analysis, summary, previous summary (trend) | Two `.xlsx` | Apache POI SXSSF (shipped with AEM) | CPU + temp disk | Retry; POI missing → CSV + Markdown |
| 7 | **Finalise + notify** `audit/finalise` | Run record | `SUCCEEDED`, stage files deleted, lock released, Inbox tasks (ids kept on the run), email workflow started when allowed (7.3) | `TaskManager` Notification (verified on the Cloud SDK) | Tiny | Retry; a notification that cannot be created is recorded on the run |
| 8 | **Consume** | Stored run record and files | none | Granite UI console; downloads served by Sling's **default GET servlet** for `nt:file`, access controlled by repository ACLs on the run folder (no download servlet of ours) | One file | n/a |
| 9 | **Housekeeping** `audit/housekeeping` (daily) | Known paths only | Deletes expired data | Sling scheduled job (section 8) | Tiny, capped | Next day |

### 6.4 Job queue

OSGi factory config `org.apache.sling.event.jobs.QueueConfiguration~dept-addons-audit`, **only in `config.author`**:
`queue.topics=dept/addons/audit/*`, `queue.type=ORDERED`, `queue.priority=MIN`, `queue.retries=3`,
`queue.retrydelay=60000`, `queue.keepJobs=false`. The ordered queue runs one stage at a time
(housekeeping included, so it never overlaps a run); the lock node also guarantees one run across Author pods.
States: `QUEUED → RUNNING (stage n of 6) → SUCCEEDED | FAILED | STOPPED | REJECTED`; progress mirrored on the run record
so the console never asks the job engine. Stop marks the run record and the stage job checks the mark, effective at the
next batch (`stopJobById` is not used: see slice 2 below).

### 6.5 Run folder (the contract between stages)

As built (2026-11-30):

```
/var/dept-addons/audit/
    gate                          one node: active-run lock and run-cap ledger (6.7)
    control, access, access-technical, access-business
                                  marker nodes: who may do what (18.5)
    incidents/                    details of pauses (17.3)
    storage                       storage used, measured by the clean-up
    runs/<runId>/                 run record: state, stage, request, times, step log, counts, Inbox task ids, email outcome,
                                  source run of a derived run, add-on version
        settings.json.gz                    frozen console settings of this run
        stage-data/                         removed when the run ends, whatever the outcome
            components.json.gz
            content-state.json.gz           checkpoint
            templates.json.gz
            usage-<nnnnn>.ndjson.gz, pages-<nnnnn>.ndjson.gz, references-<nnnnn>.ndjson.gz
        reuse-data/                         what a run that read the repository keeps for later runs (15.3);
            components.json.gz              removed if the run does not succeed, otherwise with the run
            content-state.json.gz, templates.json.gz
            pages.ndjson.gz, usage.ndjson.gz, references.ndjson.gz
            facts.json.gz                   written last: the kept data is complete
        analysis.json.gz                    technical result
        summary.json.gz                     business metrics (trend for later runs)
        Technical-Audit-<projects>-<date>.xlsx    or .zip
        Business-Summary-<projects>-<date>.xlsx   or .zip
```

A run holds only the files its focus and settings produce. Plain files in `/var`, **not the DAM**: no asset processing,
renditions or metadata workflows, never replicated.

### 6.6 AEM back-end features used, and deliberately not used

| Feature | Use |
| --- | --- |
| Sling Jobs (`JobManager`, `JobExecutor`, queue config) | All processing, stage chaining, retries, progress, stop |
| Sling scheduled jobs | Scheduled audits in an off-peak window; daily housekeeping |
| Granite `TaskManager` Notification | "Your audit is ready / was refused" |
| Service user + repoinit (Author only) | Least-privilege read and `/var` write |
| Granite UI (Coral) console | Configure, run, status, Business Summary view, download |
| Apache POI (bundle in AEM) | Both Excel reports, streaming |
| OSGi config per run mode | Run cap (fixed in git); speed limit, max run time, housekeeping limits |
| Cloud Manager environment variable via `$[env:...]` | **On/off switch** `DEPT_ADDONS_AUDIT_ENABLED` (7.6) |
| Custom Oak index `dept.componentAudit-custom-1` | Usage, templates, Experience Fragment references, resource types in use (section 9.2) |
| OOTB Oak index `cqPageLucene` | Page lists (section 9.1) |
| AEM Workflow | **Email delivery only**: transient model `dept-addons-audit-email` with one process step (7.3). Not used for the audit processing itself (heavier, meant for content approval) |
| DAM | **Not used** for reports |
| Resource change listeners / real-time events | **Not used** |
| Day CQ Mail Service (`MessageGatewayService`) | Sends the workflow email with the Business Summary attached (7.3); needs SMTP egress via Cloud Manager advanced networking per client |

### 6.7 Run cap per environment (enforced in the back end)

The cap limits **frequency**; the lock limits **concurrency**. Together: one run at a time, and only a few per period.

| Environment | Max runs | Rolling window | Config folder |
| --- | --- | --- | --- |
| Production | **1** | **72 h** | `config.author.prod` |
| Stage | **10** | **24 h** | `config.author.stage` |
| Dev, RDE, local SDK | **10** | **24 h** | `config.author.dev`, `.rde`, `.sdk` |
| No environment run mode (fallback) | **1** | **72 h** | `config.author` |

OSGi config `com.dept.addons.core.audit.AuditRunCap` (`maxRuns`, `windowHours`), committed in git with **fixed values,
not `$[env:...]` placeholders**: a change needs a code review and a pipeline. The fallback is the production value, so an
unknown run mode **fails closed**.

1. **Rolling window**, not calendar day.
2. **Authoritative check in the `audit/prepare` job** (the servlet check is a courtesy). Jobs from the scheduler, retries,
   replays after a restart or other code all pass through `prepare`; no later stage runs without a ledger entry.
3. **Atomic across Author pods**: one ledger node, one multi-value property of `runId@startTime`; read, prune, check,
   append, save in one save. Concurrent saves conflict in Oak; the loser ends `REJECTED`. No in-memory counter.
4. **A started run counts whatever its outcome**; stage retries and `prepare` re-runs of the same `runId` count once; a
   refused run does not count.
5. **Scheduled runs use the same cap**; the console refuses a schedule that would exceed it.
6. **Hard limits in code**: `maxRuns` 1-24, `windowHours` 1-720; anything else falls back to 1 in 72 h and logs an error.
7. **Tamper resistance**: only the service user writes the ledger; repoinit denies `jcr:write` on
   `/var/dept-addons/audit` to `everyone` and `administrators`; CRXDE Lite is not available on Stage and Production;
   no override button in v1.
8. **Clock**: server UTC of the pod running `prepare`.

Console: "Runs left: *n* of *max* in the last *h* hours; next run allowed at *time*". Tests with a fixed clock: window
boundary, exactly `maxRuns`, retries not double counted, failed runs counted, invalid config falls back, concurrent save
conflict rejects one run.

**Packages (2026-11-29).** The audit is `com.dept.addons.core.audit`; everything it shares with Component Inventory is in
`com.dept.addons.core.common` (CONTRIBUTING.md, "Where code goes"). Where this document says the audit reuses an Inventory
class, that class moves to `common` when the audit first needs it; the audit never imports `inventory`.

**As built (2026-11-29).** The content step of 6.2 and 6.3 is three stages, `usage`, `templates` and `fragments`, so that a
focus queues only what it needs (15.1). Run folders are `runs/<runId>` because a run can cover several projects. The lock
and the run-cap ledger are properties of **one** node, `/var/dept-addons/audit/gate`, saved in one commit (replaces the
separate `quota` and `lock` nodes in 6.7 and 8). That a concurrent commit from a second Author pod is rejected is still
**to prove on an instance**.

**Phase A, slice 2 (2026-11-29): the run framework, proven on the local AEMaaCS SDK Author with empty stages.**

| Proven | How |
| --- | --- |
| Off after install: status says "not available", start answers 503, no clean-up schedule | SDK |
| A run goes QUEUED → SUCCEEDED through its stages; lock freed; run counted; Inbox tasks to the requester and both groups | SDK, Inbox screenshot |
| Second run refused: 429 with the next allowed time; 409 while one is queued | SDK |
| Stop of a waiting run → STOPPED, not counted | SDK, queue paused |
| A waiting run survives a bundle restart and finishes; one clean-up schedule afterwards | SDK (no JVM restart) |
| Switching off stops a waiting run, frees the lock, removes the schedule | SDK |
| Ordinary users get 404 on the endpoint and on `/var/dept-addons/audit` | SDK, temporary user |
| Two runs passing the gate at once: only one saves | `AuditGateConcurrencyTest` (in-memory Oak, two sessions) |

Changes to the plan found while building:
- **Administrators cannot be denied** (replaces 6.7 rule 7 in part): Oak ignores deny entries for the `administrators` group.
  The ledger is protected because nobody else is granted access; CRXDE Lite is not available on Stage and Production.
- **Stop** marks the run record; the stage job checks the mark. `stopJobById` is not used: stopping a job that is still
  waiting could leave a run that no job ever picks up.
- The clean-up component must be `immediate`, or its schedule is never created.
- The local SDK has the run mode `sdk`, so it gets the Production run limit (1 in 3 days).
- The endpoint is `/apps/dept-addons/consoles/audit-api` (`runs`, `start`, `stop`). It checks a request with the **caller's**
  session. **Decided (owner, 2026-11-29): the client gives audit admins read access** to the audited projects' code and
  content (documented in the manual); the add-on grants none.
- **Decided (owner, 2026-11-29): the audit service user uses principal-based access control**, as Adobe's SDK advises.
  Principal-based rules cannot deny, so `/content/dam` is readable to it; the audit never reads it.
- For the email workflow (7.3): the service user mapping lists principals only, so membership of
  `workflow-process-service` has to be given by naming that principal in the mapping, not by group membership. (As built,
  it is not needed: 7.3.)
- Not yet done from phase A: audit index and query checks, console, the `/var` full-text check, a check that nothing
  registers on a Publish instance (only the build guard covers it).

**Phase A, slice 3 (2026-11-29): audit index, query checks and console.**

| Proven on the local AEMaaCS SDK | Result |
| --- | --- |
| Every audit query | Oak plans the intended index; page list on `cqPageLucene`, the others on `dept.componentAudit-custom-1` |
| Isolation | Untagged queries keep their own indexes (Inventory's, `ntBaseLucene`); the audit index is never picked for them |
| Facets | Without `topChildren` only 10 values came back; with it 209 types / 21,339 nodes, equal to a direct count |
| Guard | A query run before the index was built was refused (`TRAVERSAL FAIL`) |
| Report storage | AEM's full-text index (`pathReference`) excludes `/var`; no other full-text rule covers `nt:file` there |
| Console | Browser screenshots: off panel, form, 4-project limit, fields per focus, per-field errors, run, stop, limit reached, narrow window; no script errors |
| Roles | Author: no tile, "you cannot use" panel. Author + audit admin: tile and 8 projects. User in no group: 404 |
| Publish (local) | All audit components "no config"; no audit user, groups, storage, queue or schedule; only the index is there. Library page works |
| Library console | All six tabs pixel-identical after the style move |

Changes to the plan found while building:
- **Folder paths cannot be bound** (replaces "bind variables only" for that one place): Oak rejects a bind variable in
  `ISDESCENDANTNODE`. The folder is written into the statement only after it passed the shared path rules, which allow no
  quote; every other value is bound. Statements exist only in `audit.query` (build test).
- The index needs `facets/topChildren`; the `cq:PageContent` rule comes first.
- Replacing an index definition under the same name on an instance does not rebuild it (`reindex` had to be set), one more
  reason for a new version name on any change.
- **Page limit (owner, 2026-11-29):** 50,000 pages per run across the selected folders, counted in prepare.
  Prepare also refuses a run while a needed index is still building.
- Console tabs at the time of this slice: **New audit** and **Reports** (the tabs as built: 18.5). Not yet built then: the
  working-hours confirmation of "Run now" (dropped, section 17.5) and "Delete run" (built, section 17.4).
- On the local SDK, `content-authors` can already read `/apps` and `/content`, so an author added to the audit admin group
  sees the projects without further rights.
- Styles both consoles share are in `dept-addons.common.console`.

**Phase B (2026-11-30): component analysis, proven on the local AEMaaCS SDK Author and against the extension.**

The `components` and `analyse` stages now work for Component usage, Code health and Complete content usage; the other
stages are still empty. The run stores `analysis.json.gz` (components, duplicates, shared names, totals) and shows the
totals on the run in **Reports**.

| Proven | Result |
| --- | --- |
| Same code, four real projects: components | 314 in both; all compared fields equal except the edit configuration below |
| Duplicates | 616 pairs in both (586 exact, 30 near): same pairs, similarity, matching and differing files |
| Component names shared by projects | 64 in both: same projects, similarity, differences and order |
| Time and reading | 314 components, 5,482 nodes read; components stage about 0.1 s, analyse under 0.1 s (local SDK) |
| Tests | Unit tests, including one on a real repository (in memory) for the run files |

The comparison needs the same code on both sides: the extension reads only the source it is given, so the shared component
library the four projects build on was added to its input. Without it, the extension calls 187 of their components
"custom" that are in fact proxies of Core Components.

Deliberate differences from the extension:
- **A component's own edit configuration counts as a change** (the extension did not see that file): 20 of the 314 have one;
  13 gain "custom editConfig", 7 of them move from unchanged to changed proxy.
- **Super types are followed through any component under `/apps`**, also of a project that was not selected, up to the first
  one that ships with AEM.
- **"Exact" means no differing file** (the extension rounds 99.5% up to exact; no pair in the comparison was affected).
- Files are fingerprinted from repository nodes, grouped as AEM writes them to files; the order of properties and XML
  layout therefore cannot make two copies differ.
- No Sling Model detection (decision D8). Duplicates are looked for by Code health and Complete content usage only.
- A component filter limits what is reported; duplicates are still compared against every component of the selected projects.
- Stage files are removed when a run ends, **also after a failure or stop** (replaces "24 h" in section 8): a finished run
  is never resumed.

Found only on the instance: the stage file folder first had the name of a property of the run record (`stage`); in the
repository both are child resources. It is `stage-data`.

Open at the end of phase B and built in phase C (section 18): which copy of a duplicate to keep (it depends on usage
counts), and the reading speed limit and back-off.

## 7. Admin console

### 7.1 Layout (same as the Component Library Setup console)

Tools > DEPT Addons > **Component Audit**, Author only. Same shell and components as the Inventory console: Coral tabs,
plain-English labels, a one-line help text under every field, a tooltip with an example, a bar at the bottom (**Run** on
New audit, **Save** on Delivery and Benchmarks), unsaved-changes warning, the same tokens and spacing. Settings stored at
`/conf/dept-addons/component-audit/settings` through the settings store both add-ons share (`common.settings`; owner
decision, 2026-11-28: Inventory's existing store, not Context-Aware Configuration). Its `version` number only stops two
people overwriting each other; no history is kept. Step-by-step setup in Author is in the user manual. Checked by browser
screenshot at every phase, never only by mocks.

### 7.2 Fields

| Tab | Field | Purpose | Validation in the console |
| --- | --- | --- | --- |
| New audit | What do you want to know? | Focus (section 15) | One of five |
| | Projects (1-4) | Up to 4 projects per run; several show cross-project use | **Strict, section 15.7**: 1-4, no duplicates; each has `/apps/<project>/components` with at least one component; component total within the limit |
| | Site folders | Pages under these folders are read; filled from the selected projects | 1-20 folders in total, under `/content` (not `/content/dam` or `/content/experience-fragments`), existing, no duplicates or overlaps |
| | Include Experience Fragments + folders | Checkbox for Complete content usage, ticked by default; folders also for the Experience Fragments focus | Inside `/content/experience-fragments`, existing |
| | Filters: components, templates, page status | Section 15.2 | Only those the focus accepts |
| | When: Run now (urgent) or Schedule once | Scheduling keeps the load away from busy hours | Date and time in the environment's zone, 2 minutes to 30 days ahead, inside the allowed hours (section 17) |
| | Results already available | "Use results from *date*" or a new analysis (15.3) | Run is disabled with the reason: something is invalid or unsaved, the cap is used up, a run is active, audits are paused |
| Delivery | Technical Audit / Business Summary | Which reports a run produces | At least one ticked |
| | Notify technical readers / business readers | AEM group told in the Inbox when the report is ready | Group exists |
| | Keep the last runs / no longer than (days) | Retention (default 10 / 90) | N 1-20, D 7-365, whole numbers |
| | Allow email notification + addresses | Business Summary to people without an AEM login (7.3) | Off with the reasons while email is not set up; 1-20 valid addresses in allowed domains when ticked |
| | This environment (read only) | Run limit, runs left, scheduling hours, speed limit, longest run, reuse days, email ready or not, storage used | Values come from OSGi; not editable |
| Benchmarks | Amber / Red per metric | When a metric turns amber or red | 0-100 for shares and scores, 0 or more for counts; amber before red in the metric's direction; empty = never coloured; "Reset to defaults" |
| Reports | Every kept run, newest first | Section 7.4 | Stop, cancel schedule, delete and resume: audit admins only |
| Help | The user manual from Assets | Section 15.5 | Read only |

### 7.3 Email to business readers (through an AEM workflow)

Owner decision, 2026-11-28: the email goes through **AEM's workflow engine and AEM's own mail service**, with the Business
Summary attached.

**Why a small process step of ours:** AEM's built-in workflow email (participant step + Day CQ Workflow Email
Notification Service) sends a templated message with a link only; Adobe documents no attachments for it. The built-in
"Send Email" step that can attach files belongs to the AEM Forms add-on, which most clients do not license. So the
workflow model is standard, and its one process step sends through the OOTB `MessageGatewayService` (Day CQ Mail Service).

**Sent only when both are true** (checked in the console and again in the back end):
1. **Console**: "Allow email notification" is ticked (Delivery tab), with 1-20 valid addresses ("Email the Business
   Summary to"; help: "For people without an AEM login.").
2. **Server**: the add-on's OSGi switch `email.enabled` is on for that environment (`config.author.<env>`),
   `email.allowedDomains` names at least one domain, AEM's mail service is configured (a gateway for HTML email exists)
   **and** the workflow model is synced. If not, the console shows "Email is not set up on this environment" with the
   reasons and email cannot be switched on.

**Flow:**
1. When a run ends successfully, the audit starts the workflow model `dept-addons-audit-email` with the run folder as
   payload (`WorkflowSession.startWorkflow`, service user).
2. Process step **"DEPT Addons: Email Business Summary"** checks everything again and builds the email: subject, health
   scores and up to 20 headline metrics as HTML tables (plus a text part), the run's `Business-Summary-*` file attached
   (the `.zip` if no Excel file could be made; at most 10 MB), and sends it through `MessageGatewayService`. It is sent
   once, to the addresses frozen with the run that are still in an allowed domain. The Technical Audit is never emailed.
3. The step writes the outcome on the run record ("emailed to *n* addresses" or "email not delivered: *reason*").
4. A failed email never fails the run; the requester gets an Inbox notification about it. The clean-up closes an email
   that never reports back.

**Workflow details (per Adobe's `aem-workflow` skills):**
- Only the design-time model ships (`/conf/global/settings/workflow/models`, `mode="merge"` filter); **nothing under
  `/var` is shipped**. The runtime copy comes from the model **Sync** (documented setup step per environment); the console's
  "email is set up" check includes "model synced".
- Started with `WorkflowSession.startWorkflow` by the audit service user (access granted by repoinit; it is not made a
  member of `workflow-process-service`), with the runtime model id and a `workflowTitle` ("Component Audit email:
  *projects* *runId*"). No launcher. Author only.
- **Transient** model. The process step **never throws**: it catches everything, records the outcome on the run record
  through its own service resolver (never `save()` on the workflow session) and returns normally, so a failure causes no
  retry (no duplicate emails) and no persisted FAILED instance. Should one still be persisted, the OOTB **Workflow
  Purge** (`com.adobe.granite.workflow.purge.Scheduler`, limited to the audit's two models) removes **completed**
  instances older than 30 days.
- The SMTP call must not hang a workflow thread: the step sets the timeouts on each message (10 s to connect, 30 s for an
  answer). Per client: SMTP host and credentials in the Day CQ Mail Service OSGi config (on Cloud Service with
  `$[env:...]` / `$[secret:...]` and SMTP egress through Cloud Manager advanced networking). Documented as a setup step.

### 7.4 Reports section (all kept runs, full detail)

Owner request, 2026-11-28: one **Reports** tab that lists every run still kept by retention and shows **everything about
each run in the same place**, read from the stored run record and run files (nothing recomputed):

| Shown per run | From |
| --- | --- |
| Status in plain words, started / finished, duration, requested by or "scheduled" | Run record |
| Steps: each stage with its time and outcome; stop or refusal reason | Run record |
| Question asked (projects, filters; folders and picked items for technical readers) | Run record |
| Settings used: reports, changed benchmarks, email; groups and retention for admins | `settings.json.gz` (frozen copy) |
| Volume: components, pages, resource types, search results read; back-off pauses | Run record counts and `analysis.json.gz` |
| Business Summary: metrics, health scores, site matrix, most used components, use across projects, trend | `summary.json.gz` |
| Downloads: Technical Audit, Business Summary | Run folder (Sling default GET, ACL-protected) |
| Delivery: Inbox notifications sent, email outcome and recipients count | Run record |
| Delete run | Removes the run folder (audit admins only, confirmation) |

A run removed by housekeeping disappears from the list. A trend is worked out once, when a run writes its reports (18.3).

### 7.5 Validation and errors

- **One set of rules**, used by the console (live, while typing, through the `validate` and `check` endpoints, including
  repository checks) **and** by every back-end entry point. Save and Run stay disabled until everything is valid, so a
  user never reaches a back-end refusal through the console.
- A request that bypasses the console gets the **same plain message**, never a stack trace.
- An unexpected server fault shows one friendly line ("Something went wrong on the server; nothing was changed.
  Reference: *id*") and the details go to the log under that id.
- Job outcomes are shown in plain words (`REJECTED` → "Not started: the limit of 1 run in 3 days is reached; next run
  allowed on ...").

### 7.6 On/off switch (Cloud Manager environment variable)

Owner decision, 2026-11-28: the add-on is **off after deployment** and is switched on or off **per environment with a
Cloud Manager environment variable**, without a code deployment.

- Variable: `DEPT_ADDONS_AUDIT_ENABLED` (`true` / `false`; missing = `false`), read through one OSGi config in
  `config.author`: `enabled="$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]"`. Set in Cloud Manager > Environments >
  *environment* > Configuration, applied by Cloud Manager to that environment (no pipeline run).
- **Off means completely off**: every component that does work (servlets, job executors, scheduled audits, housekeeping,
  the email process step) checks one `AuditStatus` service and does nothing; a running stage stops at its next batch and
  the run ends `STOPPED (switched off)`; scheduled runs are paused, not deleted; no new job can be queued. Stored reports
  and settings are left untouched (removal is a separate, documented procedure, 16.6).
- `AuditStatus` is the only part that stays active: it does no work, it only tells the console whether the add-on is on.
- **The console when off**: every tab is replaced by one panel, "Component Audit is not available on this environment",
  with the steps to enable it for administrators: (1) Cloud Manager > the program > Environments > this environment >
  Configuration; (2) add `DEPT_ADDONS_AUDIT_ENABLED` = `true` (type *Variable*, service *Author*); (3) save and wait for
  the environment update to finish; (4) reload this page. Users who are not audit admins see only the first sentence and
  "contact your AEM administrator".
- The steps above are for Cloud Service. On AEM 6.5 the panel names the environment variable of the Java process or the
  OSGi configuration `com.dept.addons.core.audit.AuditStatus`; where an instance does not read environment variables into
  configurations, only the OSGi configuration (18.7).
- The same steps are in the user manual (administrator section).
- Local SDK: set the variable in the shell that starts the SDK.

## 8. Housekeeping (repository health)

Everything the add-on stores, and what removes it:

| Stored | Where | Kept | Removed by |
| --- | --- | --- | --- |
| Run record, reports, analysis, summary, kept data | `/var/dept-addons/audit/runs/<runId>` | At most D days, and the newest N of each kind: successful runs that read content, successful derived runs, unsuccessful runs (console; OSGi values until settings are saved). Cleaned up whenever a run ends | Housekeeping |
| Stage files | `.../<runId>/stage-data/` | While the run is active | Whatever ends the run (success, failure, stop) |
| Kept data of a run that did not succeed | `.../<runId>/reuse-data/` | While the run is active | Whatever ends the run |
| Run-cap ledger and lock | `/var/dept-addons/audit/gate` | Window length; lock stale after max run time + 1 h | The gate prunes the ledger; finalise and housekeeping free the lock |
| Pause details | `/var/dept-addons/audit/incidents` | D days | Housekeeping |
| Inbox notifications | `/var/taskmanagement/tasks` | With a deleted run: removed with it; otherwise the client's policy | Delete run; **OOTB Ad-hoc Task Purge** maintenance task (`TaskPurgeMaintenanceTask`), a **global** setting for all of the client's Inbox tasks, so the add-on **documents it and never ships it** (16.4) |
| Sling job nodes | Sling's job storage | While queued or running | Sling itself (`queue.keepJobs=false`) |
| Scheduled job definitions | Sling's scheduled-job storage | Until fired or cancelled | Cancel; the clean-up job replaces its own schedule when it activates |
| POI temp files | Local temp disk | During the report step | The report step, after storing the file |
| Workflow instances | `/var/workflow/instances` | 30 days after completion | **OOTB Workflow Purge**, limited to the audit's two models |
| Settings | `/conf/dept-addons/component-audit/settings` | Permanent (configuration) | Not purged |

**Housekeeping job** `audit/housekeeping`: Sling scheduled job, daily (OSGi, default 03:30), also queued when a run is
deleted, on the same ordered queue (never overlaps a run), Author only. Reads **only known paths** (no queries). It removes
runs marked for deletion, closes runs and emails that stopped reporting, frees a lock left behind, removes expired runs and
incidents (at most 100 records per call, saved every 20) and records the storage used, in total and per project, for the
console. A run that a queued or running run still needs is kept (15.3). A warning shows in the console when the add-on's
storage passes a limit (OSGi, default 200 MB).

## 9. Indexes and Publish isolation (VERY STRICT)

**Owner decisions, 2026-11-27:** the audit uses **custom Oak indexes**; Component Inventory's existing index is **kept**.

### 9.1 Every query is index-backed

Every query carries `OPTION(TRAVERSAL FAIL)`, so Oak **refuses** to run it instead of traversing; results are partitioned
by sub-folder so no query reads more than 100,000 nodes (a query that hits the limit is split). A unit test fails the
build if any query in the audit package lacks the option. Phase A records the `explain` plan of every query on the local
SDK. Anything that is not a query is a direct read of a known path (`/apps` components, a page's `jcr:content` node,
`/conf` templates and policies, `/var` run data).

| Need | Query (JCR-SQL2, all with `OPTION(TRAVERSAL FAIL)`) | Index |
| --- | --- | --- |
| Resource types used under a site, with counts | `SELECT [rep:facet(sling:resourceType)] FROM [nt:unstructured] AS n WHERE ISDESCENDANTNODE(n, $root) AND [sling:resourceType] IS NOT NULL` | custom (facets) |
| Nodes of one resource type (usage, page map, unresolved types, legacy) | `... FROM [nt:unstructured] AS n WHERE ISDESCENDANTNODE(n, $root) AND n.[sling:resourceType] = $rt` | custom |
| Pages per template | `... FROM [cq:PageContent] AS c WHERE ISDESCENDANTNODE(c, $root) AND c.[cq:template] = $template` | custom |
| Experience Fragment references | `... FROM [nt:unstructured] AS n WHERE ISDESCENDANTNODE(n, $root) AND n.[fragmentVariationPath] IS NOT NULL` | custom |
| Pages of a site; XF pages | `SELECT [jcr:path] FROM [cq:Page] AS p WHERE ISDESCENDANTNODE(p, $root)` | OOTB `cqPageLucene` (50,135 pages in 183 ms measured) |

With the index the audit **no longer reads whole `jcr:content` subtrees**: the page-to-component map is built from index
hits (the page is the path before `/jcr:content`), and only each page's `jcr:content` node is read for its properties
(published, last modified, live copy, language). Far fewer reads on Author than the tree walk.

### 9.2 The index

**A separate audit index** (owner, 2026-11-27): `dept.componentAudit-custom-1`, next to Inventory's untouched
`dept.componentUsage-custom-1`. The two add-ons stay independent (either can ship, change or be removed alone). Cost,
accepted by the owner: `sling:resourceType` under `/content` is indexed by both, so that part of the indexing work is
done twice on Author and on Publish.

| Setting | Value | Why |
| --- | --- | --- |
| `type`, `compatVersion` | `lucene`, `2` | Cloud Service requirements |
| `async` | `[async]` only, **no `nrt`/`sync`** | Background lane only, no per-save work, no near-real-time copies on each pod |
| `includedPaths` = `queryPaths` | `[/content]` | Must match (Adobe skill: a mismatch silently returns fewer results) |
| `evaluatePathRestrictions` | `true` | Per-site queries and facet counts stay inside the site root (Adobe index guide: unapplied constraints are filtered after facet counting) |
| `tags` | `[componentAudit]`; every audit query adds `OPTION(INDEX TAG componentAudit, TRAVERSAL FAIL)` | The planner can never pick Inventory's overlapping index for audit queries, or the audit index for Inventory's |
| `excludedPaths` | `[/content/dam]` | The DAM is the largest tree and holds none of these properties; keeps the index small on both tiers |
| Index rules | `nt:unstructured`: `sling:resourceType` (property index, `facets=true`), `fragmentVariationPath`; `cq:PageContent`: `cq:template` | Every query names the node type, as the rules require |
| Every property | `analyzed=false`, `propertyIndex=true`, no `nodeScopeIndex`, no aggregates, no full text | Exact lookups only; smallest possible index |
| Facets | `secure` (Oak default: counts respect read permissions) | No count can reveal content a querying user may not read (16.1); costs an ACL check per hit, acceptable in a background job |
| `selectionPolicy` | `tag` | Oak uses this index **only** for queries that name its tag: no existing client or AEM query can change plan because of it (16.3) |

**To verify in phase A:** the facet query **run for real** (an `explain` of a facet query does not throw even when execution would), that it returns correct counts (Adobe's skill warns facets are strict about
node-type scoping), that Oak picks the audit index (not Inventory's) for the audit queries, and the index size on the local SDK.

### 9.3 What this means for Publish (accepted by the owner)

On AEM as a Cloud Service, index definitions are deployed to **both Author and Publish**; there is no Author-only index.
So, with this decision:

- **No audit code ever runs on Publish** (9.4).
- **Oak itself maintains the index on Publish**: the async indexer updates the few indexed properties when a page is
  replicated. This is Oak's own background work, not audit processing; it already happens today for Inventory's index,
  and the audit index adds a second, similar one. The initial build happens during the Cloud Manager deployment, **before** the
  blue-green switch, so serving is not affected.
- The settings in 9.2 (async only, DAM excluded, exact-match fields, no full text) keep that work as small as it can be.

### 9.4 No audit processing on Publish: the guards

1. **Every OSGi config of the add-on lives only in `config.author*`** and every component uses
   `configurationPolicy = REQUIRE`: servlets, jobs, scheduler, housekeeping, queue config are not registered on Publish.
2. **Run-mode guard in every entry point** (`RunModes.isAuthor`): if one were ever active on Publish it logs and does
   nothing.
3. **Service user and its mapping only on Author**.
4. **Nothing replicated** (`/var` data is never activated; no `Replicator` use in the audit package), **no Dispatcher
   rule**, console and servlets not reachable through the Dispatcher.
5. **Build-time test**: fails the build if an audit PID appears outside `config.author*`, if the audit code references
   `Replicator`, or if any `_oak_index` definition other than the two approved ones appears or breaks a rule in 9.2
   (`async` not `[async]`, analysed property, full text, `includedPaths` ≠ `queryPaths`, `compatVersion` not 2).
6. **Author-side indexing of the reports**: AEM's OOTB full-text index is expected to exclude `/var`, so report binaries
   are not text-extracted; **to verify in phase A**.

## 10. Performance: zero-impact design

| Risk on AEMaaCS Author | Mitigation |
| --- | --- |
| Queries traversing or reading > 100,000 nodes | Only the queries in 9.1, all indexed, traversal forbidden, partitioned |
| Reading content evicts hot author data from the node-store cache | Index hits instead of whole content trees; one `jcr:content` node per page; rate limit, batches with pauses |
| Competing with authors | One thread, minimum priority; back-off on JVM load or long-lived (old generation) memory; scheduling once in the quiet hours (section 17) |
| Frequency | Run cap per environment (6.7) |
| Long runs vs deployments / pod replacement | Per-stage retry with checkpoint; max run time; stop between batches |
| Heap | Compact structures; stage data streamed to gzip files; POI streaming (100k rows in 0.8 s measured) |
| Repository growth | Housekeeping (section 8) |
| Misbehaving at a client | On/off switch per environment (7.6) |
| Publish | No audit code (9.4); Oak maintains one lean audit index (9.3) |

**Proof (acceptance):** local SDK, then a client Dev environment on Cloud Service, the audit running while a script loads
the Author; Author p95 response time stays within an agreed margin (proposed +10%). The real speed on a Cloud Author is
unknown until measured there; that sets the default speed limit. Then Stage, then Prod. **Incremental runs** (re-read
only pages whose `cq:lastModified` changed, full run weekly) are a later optimisation.

## 11. Out of scope

Any audit code on Publish or the Dispatcher; content-package or offline input; Sling
Model detection; Content Fragments and their models (owner, 2026-11-27: not in v1); duplicate detection for templates and XFs; SEO, accessibility or page performance audits; automatic
fixes.

## 12. Phases

| Phase | Delivers | Done when | State 2026-11-30 |
| --- | --- | --- | --- |
| A | Branch; queue config; run record and states; lock; run cap and ledger; kill switch; stage chaining with empty stages; Inbox notification; housekeeping job; Publish guards and build-time test; console shell (tabs, Save bar, validator, Runs tab); audit index + `explain` of every query + facet check; `/var` full-text check | An empty run goes QUEUED → SUCCEEDED on the local SDK, notification arrives, stop / restart / cap / kill switch proven, nothing registered on Publish, console screenshot checked | Built (section 6) |
| B | Components stage and analysis (classification, dialogs; duplicates if kept) | Matches the oracle | Built (section 6) |
| C | Content stage: throttled read with checkpoint, usage, pages, templates, XFs, unresolved | Matches the oracle on one real project | Built; four real projects compared (18.8) |
| D | Technical Audit workbook + CSV fallback | Report downloaded and opened | Built (18.3) |
| E | Business Summary workbook + console view, site matrix, health scores, trend; focus picker, filters, reuse and derived runs (15); manual in the DAM + Help tab | Owner reviews it with an account/PM user | Built; review with an account or project manager open |
| F | Load proof (local + client Dev); email workflow; schedules; incremental runs | Footprint within margin; owner sign-off | Email and schedules built; load proof open (18.9); incremental runs not built |

## 13. Decisions

All decided by the owner:

| # | Decision | Date |
| --- | --- | --- |
| 1 | Name "Component Audit", branch `feature/component-audit` (platform: decision 26) | 2026-11-26 |
| 2 | Two reports per run: Technical Audit and Business Summary | 2026-11-26 |
| 3 | Nothing real-time; one Sling job **per step**, checkpoint resume | 2026-11-26 / 28 |
| 4 | Run cap in OSGi, enforced in the back end (values replaced by decision 21) | 2026-11-26 / 28 |
| 5 | Duplicates kept; Recommendations sheet dropped, one action sentence per metric | 2026-11-27 |
| 6 | Custom indexes used, as a **separate** audit index; Inventory's index untouched | 2026-11-27 |
| 7 | Usage counts all Author pages, "published" as a column and filter | 2026-11-27 |
| 8 | Content Fragments not in v1 | 2026-11-27 |
| 9 | Business Summary: Excel + console view (PDF later if needed) | 2026-11-28 |
| 10 | Email through an AEM workflow + Day CQ Mail Service, summary attached, only when allowed in the console and set up on the server | 2026-11-28 |
| 11 | Load acceptance: Author p95 within +10% while an audit runs | 2026-11-28 |
| 12 | Retention 10 runs / 90 days; Reports section shows every kept run in full (7.4) | 2026-11-28 |
| 13 | Focus + filters; reuse of kept results (derived runs do not use the cap); freshness 7 days on every environment (15) | 2026-11-28 |
| 14 | At most 4 projects per run; 2,000 components and 1,000,000 index results per run (code maximum 2,000,000) (15.7) | 2026-11-28 |
| 15 | Email only to allow-listed domains (OSGi per environment) (16.1) | 2026-11-28 |
| 16 | Off after deployment; on/off per environment with the Cloud Manager variable `DEPT_ADDONS_AUDIT_ENABLED`; off = completely off, console shows "not available" + steps (7.6) | 2026-11-28 |
| 17 | Settings in Inventory's existing settings store; setup steps in the user manual | 2026-11-28 |
| 18 | The client gives audit admins read access to the audited projects; the add-on grants none | 2026-11-29 |
| 19 | Cloud Service: audit service user with principal-based access control (can read, never uses, `/content/dam`); 6.5: decision 26 | 2026-11-29 |
| 20 | At most 50,000 pages per run | 2026-11-29 |

Remaining defaults (change on request): Inbox notifications kept 30 days; storage warning at 200 MB.

## 14. Adobe best practice and reuse of built-in AEM features

Checked 2026-11-28 against Adobe's skills in this workspace (`.agents/skills`: `code-assessment` and its sub-skills,
`aem-workflow`, `tuning-oak-query-indexes`) and Adobe's AEMaaCS maintenance documentation. Rule: **use or configure the
built-in feature; write code only for what AEM does not provide.**

### 14.1 Built in, so configured or reused, not rebuilt

| Need | Built-in feature used |
| --- | --- |
| Background processing, retries, stop, progress | Sling Jobs (`JobManager`, job queue config) |
| Schedules (runs, housekeeping) | Sling scheduled jobs (`JobBuilder.schedule()`); per the `scheduler` skill, existing schedules of a topic are removed before a new one is added |
| "Ready" / "refused" notifications | Granite `TaskManager` Notification tasks; purged by the client's **OOTB Ad-hoc Task Purge** maintenance task (documented, not shipped: 16.4) |
| Email | AEM Workflow (transient model) + Day CQ Mail Service (`MessageGatewayService`); completed instances purged by **OOTB Workflow Purge** |
| Excel | Apache POI bundle shipped with AEM |
| Page language, live copy, publish status | WCM APIs: `Page.getLanguage`, `LiveRelationshipManager`, `ReplicationStatus`. Components, templates and policies are read as repository nodes through the Sling API |
| Finding content | Oak queries on OOTB `cqPageLucene` and one custom index; facets from Oak (`rep:facet`) |
| Download of reports | Sling default GET servlet for `nt:file` + repository ACLs |
| Console, forms, lists | Granite UI / Coral; field checks are answered by the console's API (7.5) |
| Least privilege | Service users and ACLs via **repoinit**, service-user mapping (`amended` config) in `config.author` only |
| Environment-specific values | OSGi config per run mode and `$[env:...]` / `$[secret:...]` |

### 14.2 Written by us (no built-in equivalent found)

| Piece | Why custom | Kept small by |
| --- | --- | --- |
| Run cap and ledger | Sling Jobs has no "N runs per window" limit | One node, one property, one atomic save |
| Cross-pod lock | Sling has no distributed lock API; `resource-change-listener` skill: "Author-only does not mean single execution… distributed locking, idempotent processing" | One node; idempotent stages |
| Speed limit and back-off | No platform throttle for job reads | JDK MXBeans; a few lines |
| Audit analysis (classification, usage, duplicates, metrics) | The product itself | Port of the extension's engine, oracle-tested |
| Email process step | OOTB participant email has no attachments; the attachment-capable step needs AEM Forms | One process step calling `MessageGatewayService` |
| Housekeeping of `/var/dept-addons/audit` | AEMaaCS maintenance documentation lists no customer-defined maintenance tasks | Known paths only, capped deletes |

### 14.3 Security and best-practice rules applied (from the skills)

| Rule (skill) | How the plan follows it |
| --- | --- |
| No request input may switch a control off (`request-controlled-security-bypass`) | No `force` / `skip` parameter anywhere; cap, lock and validation always run in the back end |
| Validation must not leak what the requester cannot see | The `validate` endpoint answers repository checks with the **requester's own session**, not the service user |
| Service resolver with a sub-service, provisioned through repoinit (`code-assessment` references) | One sub-service; principal-based rules on Cloud Service (Adobe's style, under `system/cq:services`), resource ACLs on 6.5 (18.7): read `/apps`, `/libs`, `/conf`, `/content`, `/var/workflow/models`; write `/var/workflow/instances` (17.3); read/write/delete `/var/dept-addons/audit`; write `/var/taskmanagement` |
| Exactly once across the cluster: Sling Jobs, never `@SlingScheduled` (`scheduler`) | All work is Sling Jobs; ordered queue + lock |
| Blocking calls need timeouts (`scheduler`, `outbound-call-timeouts`) | SMTP timeouts (7.3); no HTTP calls |
| Never ship `/var` content; Sync the model (`workflow-model-design`) | Only `/conf` model ships; Sync is a setup step |
| Process steps never `save()` the workflow session (`workflow-development`) | Own service resolver for the run record |
| Bounded queries, stable sort when paging (`unbounded-query`) | Partitioned queries, `ORDER BY [jcr:path]` when paging, never `setLimit(-1)` |
| Index rules: `compatVersion` 2, matching `includedPaths`/`queryPaths`, one cohesive index per node type or tags (`tuning-oak-query-indexes`) | 9.2, with `tags` and `evaluatePathRestrictions` |
| No resource change listeners or `Replicator` in new code (`event-migration`, `replication`) | None used |

### 14.4 To confirm on the SDK in phase A

The job queue factory PID (`org.apache.sling.event.jobs.QueueConfiguration` vs the name the workflow skill uses); the
index name rules in Adobe's Cloud Service indexing documentation; POI streaming temp files on a Cloud Dev pod; which Day
CQ Mail Service properties set SMTP timeouts; how a workflow model is marked transient in the shipped XML.

## 15. Focused analyses, filters and reuse of results

Owner request, 2026-11-28: let users drill down to the question they have, run **only** the work that question needs,
and **never re-run** an analysis whose results already exist, while still allowing a fresh run when the user asks for one.

### 15.1 Focus: what the run answers, and what it reads

The pipeline is assembled per run: `prepare` turns the focus and filters into a **plan** (the list of stages), and each
stage enqueues the next stage **of that plan**. Stages a focus does not need are never queued.

| Focus | Answers (Business Summary and Technical Audit) | Reads | Stages in the plan |
| --- | --- | --- | --- |
| **Component usage** | Components used on pages; per component the pages that are **live** and **not live**; unused components | `/apps` components; `sling:resourceType` queries; publish status of the pages found | prepare, components (no file fingerprints), usage, analyse, report, finalise |
| **Template usage** | Templates by status (**enabled / draft / disabled**); pages created per template; of those **live / not live**; unused templates; pages without a template | `/conf` templates and policies; `cq:template` queries; publish status | prepare, templates, analyse, report, finalise |
| **Experience Fragments** | Fragments and variants; where used; live / not live; unused | XF pages; `fragmentVariationPath` queries | prepare, fragments, analyse, report, finalise |
| **Code health** (duplicates and Cloud readiness) | Duplicates, cross-site reuse, JSP, classic dialogs, overlays, deprecated foundation, old Core versions | `/apps` only, **no content read** | prepare, components (with fingerprints), analyse, report, finalise |
| **Complete content usage** | Everything in sections 3 and 4 | Everything above | all stages |

"Live" means the page's last replication action on Author is *Activate* (`ReplicationStatus`); a live page changed since
then is shown as **live, changed since publishing** in the Technical Audit. Publish is never contacted.

### 15.2 Filters (drill-down)

| Filter | Applies to | Effect on the work |
| --- | --- | --- |
| Site / content folder (one or more sub-folders of the project's folders) | all content focuses | **Narrows every query path**: fewer index hits read |
| Components (by group, by classification custom / proxy / OOTB, or picked one by one) | Component usage, Code health | **Only those resource types are queried / fingerprinted** |
| Templates (picked) | Template usage | **Only those `cq:template` values are queried** |
| Page status: all / live only / not live only | all content focuses | Applied to the results (status is read anyway). Page lists, and numbers taken from them (site matrix, components on fewer than 3 pages), cover only the chosen pages; whether something is used still covers every page read |

Every filter is validated in the console like any other field (section 7.5); an empty filter means "everything in the
project".

### 15.3 Reuse: never re-run what already exists

**Removed 2026-12-02 (owner; backlog A6, A10).** Derived runs, the derive stage, the coverage rules below and the `reuse-data/`
files no longer exist; the console had stopped offering them. What replaced them: a successful run keeps its pages and the nodes
it found (`read-base/`, class `audit.content.ReadBase`); a later run of the *same* question (same projects, folders and
focus, no component or template filter, no sampled folders, same add-on version, last full read no older than
`fullReadEveryDays`, default 7, 0 = off) reads every page, but looks inside only the pages that are new or whose
`cq:lastModified` differs, and takes the records of the others over. The index's numbers per folder and resource type must move by exactly what the
records moved by; where they do not, that folder and type are asked for in full. More than a fifth of the pages changed (and at
least 50), or more than 5,000: everything is read. The result equals a full read, except for a change that leaves every date and
every total alone, which the next full read picks up. The class `IncrementalUsage` does this; `IncrementalReadTest` proves equality with a
full read, including a stage cut short at any point. The text below is kept as history.

As built (2026-11-30). A successful run that read the repository keeps what it read (`reuse-data/`, 6.5). A **derived run**
analyses those records again for the new question, with the same code as a new run; it does not filter the stored
`analysis.json.gz`, because counts, duplicates and templates are drawn from everything read. Its stages are prepare,
`derive`, report, finalise.

A kept run is offered only when the derived result would equal what a new run would give from the same content:

| Condition | Rule |
| --- | --- |
| Source | Succeeded, not marked for deletion, read the repository itself (a derived run is never a source), same add-on version, content read no longer ago than the freshness limit |
| Data | It ran every reading stage the focus needs, with file fingerprints if the focus compares files |
| Projects | Content questions: exactly the same projects. Code health may choose some of them, unless a project left out holds a component named like one of AEM's |
| Filters | A component or template filter of the kept run must be as wide as the request's; picked templates must be among those it found. Page status is no condition |
| Folders | Each folder equals one of the kept run's or is below it. A folder below must be a page the run read, as must every folder between, at most four levels down, and no template may hold a type under `/libs` that is not known to ship with AEM |
| Narrowing | Leaving out folders, fragments or components requires that every configuration the content named belongs to the projects; leaving out site folders or components requires the same of every template found (neither applies to picked templates) |
| Warnings | A run whose reading produced a warning answers only the same folders, stages and filters |

| Situation | What the console offers | Repository read | Uses the run cap |
| --- | --- | --- | --- |
| A kept run covers the question | **"Use results from *date*"** (default): a derived run | **None** (stored files only) | **No** (15.6) |
| A kept run covers it, but the user wants current data | **"Run a new analysis"** | Yes, only the focus's stages | Yes |
| No kept run covers it | A new analysis | Yes, only the focus's stages | Yes |
| The same question is already queued or running | Nothing new starts; the console points to that run | n/a | No |

- A derived run is a normal run in the Reports section, marked **"Based on the analysis of *date*"**, with its own two
  reports; it runs on the same queue, holds the same lock, is refused while audits are paused or another run is active, and
  cannot be scheduled.
- Every report states **"Content read on *date*"**, so nobody mistakes reused data for current data.
- The back end applies the same coverage rule at start, in prepare and in the derive stage (the console cannot be
  bypassed).
- Housekeeping never deletes a run that an unfinished run names as its source, nor, while a run is queued or running, a
  successful run that shares a project with it.

### 15.4 Use cases (as they appear in the user manual)

| Question | Focus | Filters | Result |
| --- | --- | --- | --- |
| "How many components are on live pages, and on pages that are not live?" | Component usage | optional site / components | Business: counts and % per component, live vs not live; Tech: component-page map with status per page |
| "How many templates are live, how many pages use each, how many are drafts?" | Template usage | optional site / templates | Business: templates by status, pages per template, live vs not live; Tech: templates, policies, pages per template with status |
| "Show me complete content usage" | Complete content usage | none | Everything: both reports in full |
| "Which components are duplicated or not Cloud-ready?" | Code health | optional components | No content read; fastest run |

### 15.5 User manual (shipped with the add-on, replaceable in the DAM)

The manual is a Markdown file that comes with the add-on and that the client may replace with its own.

- **Shipped inside the bundle** (`docs/COMPONENT-AUDIT-MANUAL.md`, copied at build time). Found by the Publish check on
  2026-11-30: a content package installs on Publish too, where any visitor can read Assets, so the manual is no longer
  installed under `/content/dam`. A build test keeps the audit out of `/content`.
- **Client's own version**: `README.md` uploaded in Assets, on Author, to `/content/dam/dept-addons/component-audit/manual`
  (the folder is created by the Author-only repoinit); pictures only from that folder or below it.
- Shown in the console's **Help** tab, and through a "?" link next to the focus picker (opens the manual at "Ask a focused
  question"). The server reads a client's file with the **caller's** permissions (at most 512 KB), turns it with CommonMark
  into a tree of allowed elements, and the console builds those; HTML in the file stays text. Read live, never copied into a
  run.
- Author only: never activated, nothing on Publish.

### 15.6 Decisions for this section (owner, 2026-11-28)

1. A **derived run does not count** against the run cap (no repository read); it shares the one-at-a-time queue.
2. **Freshness limit** for reuse: **7 days on every environment** (owner: keep it consistent with Production). One OSGi
   value in `config.author`. Older runs are still listed in Reports but no longer offered as "Use results from *date*".

### 15.7 Projects per run: at most 4 (strict)

Owner rule, 2026-11-28: **never analyse the whole of `/apps`.** Reading every project's components, and looking up the
usage of all of them, can exhaust the Author's memory. A run covers **1 to 4 projects**. Picking several projects is also
how multi-tenant clients see **cross-project use**: one project's components used on another project's sites.

**Limits (hard maximums in code; OSGi may lower them, never raise them):**

| Limit | Maximum | Why |
| --- | --- | --- |
| Projects per run | **4** | Owner rule; bounds components, queries and memory |
| Component folders read | Only `/apps/<project>/components` of the selected projects | Never `/apps` itself, never another project, never a scan of `/libs` |
| Super-type resolution | Only the nodes on each component's chain, depth ≤ 10 | Classification needs the parent, not a `/libs` scan |
| Components per run | **2,000** (OSGi default 2,000) | Bounds lookups and the in-memory model |
| Site content folders per run | **20** | Bounds query partitions |
| Component types on pages (page and type pairs) | **500,000** (OSGi `maxPageComponentPairs` may lower it) | Bounds the memory of analyse and report: measured about 250 bytes a pair while analysing (synthetic data, 2026-11-30); such a run stops as "too large" |
| Index hits read per run | **2,000,000** (OSGi default 1,000,000) | A run that would exceed it stops cleanly as "too large: narrow the filters" before reading more |

**Where each limit is checked (all three, the same validator):**
1. **Console**, live: the project picker refuses a fifth project; component totals come from the `validate` endpoint (a
   child count of each `components` folder, no query); Run stays disabled with the reason in plain words.
2. **Servlet** for every request (a call that bypasses the console gets the same message and nothing is queued).
3. **`prepare` job**, authoritative: re-checks everything, then counts the pages in each content folder with the page
   index and refuses with the same plain message if a limit would be exceeded. No later stage runs.

**Memory safety while running:**
- Before analyse, derive and report start, the run waits while long-lived memory is above the limit, and stops as too large if it stays high.
- Stages process **one project, then one component, then one content folder at a time**, and stream index hits straight
  to the gzip stage file; nothing holds all hits in memory.
- The analyse stage builds compact counters (integer ids, strings stored once) from the stage files.
- The back-off (section 6) also watches heap: above the limit it pauses; if heap stays high it stops the run as
  `FAILED: too large for one run, select fewer projects or narrow the filters`, releases the lock and notifies.

**Cross-project results:**

| Report | What it shows |
| --- | --- |
| Business Summary | **Use across projects**: one row per owning project and using site, with components used and pages (live / not live) |
| Technical Audit | Per component: owner project, and the pages of each selected project that use it, with status |

Only the selected projects' sites are searched: to know whether project A's components are used on project B's sites,
select both A and B.

The same limit applies to every focus that reads `/apps` or `/conf` (Component usage, Template usage, Code health,
Complete content usage) and to Experience Fragments (fragment folders of the selected projects).

## 16. Guardrails: nothing else exposed, nothing else impacted

Owner request, 2026-11-28. Every guardrail says what it protects, how it is enforced and where it is proven. "Build test"
means a unit test that fails `mvn clean verify`; "Phase" means it is proven on the local SDK in that phase.

### 16.1 Data exposure

| Guardrail | Protects against | Enforced by | Proven |
| --- | --- | --- | --- |
| `everyone` denied on `/var/dept-addons/audit` and `/conf/dept-addons/component-audit`; each reader group may read only its own report files (18.5); run records reach readers only through the console API; settings only for audit admins | Authors or other users reading reports or recipient lists | Repoinit ACLs, group check in the API | Phase A: a normal author gets 404 on a report path |
| **No personal data in reports**: no user ids, names or emails (`cq:lastModifiedBy` and similar are never read into the analysis) | Personal data leaving AEM in a report or an email | Fixed field list in the stage files (as Inventory's `Redactor`), build test on the report columns | Phase D |
| Business Summary contains no paths or resource types; only it may be emailed, never the Technical Audit | Site structure leaving AEM by email | Report builder; email step accepts only the summary file | Phase F |
| **Email recipient domain allowlist** (OSGi per environment, e.g. the client's and DEPT's domains); any other address refused in the console and the back end | Reports emailed to private or unknown addresses | Shared validator | Phase F |
| Facet counts respect read permissions (`secure`) and the index is used only with its tag | Counts revealing content a user may not read | Index definition, build test on the definition | Phase A |
| Logs contain no content values, report data or email addresses (masked); a reference id links a console message to the log | Data leaking into Cloud Manager logs | Logging helper, code review checklist | Phase A |
| `validate` endpoint checks paths with the **requester's** session, never the service user's | The console confirming paths the requester cannot see | Servlet design (section 14.3) | Phase A |
| Excel cells written as text; CSV fallback escapes values starting with `= + - @` | Formula injection when a report is opened | Report writer, unit test | Phase D |

### 16.2 Access and input

| Guardrail | Protects against | Enforced by | Proven |
| --- | --- | --- | --- |
| Three groups: `dept-addons-audit-admins` (configure, run, delete), `dept-addons-audit-tech`, `dept-addons-audit-business` (read); the Tools tile and console render only for them | Anyone else seeing or using the console | ACL on the console and tile nodes, `granite:rendercondition`, group check in every servlet | Phase A |
| Every POST goes through AEM's CSRF protection (never excluded), only the needed HTTP methods are bound | Cross-site request forgery, unexpected methods | Granite CSRF filter (OOTB), servlet registration | Phase A |
| Paths normalised and allowed only under the selected projects' roots; no `..`, no `/libs`, no `/apps` root; resource types and template paths matched against strict patterns | Path traversal, reading outside scope | Shared validator | Phase A, unit tests |
| **Query values are bound**; the folder of `ISDESCENDANTNODE` (which Oak cannot bind) is written only after the shared path rules | Query injection | `AuditQueries`; unit tests; build test keeps statements in `audit.query` | Phase A (done) |
| No request parameter can disable a check (`force`, `skip`, ...) | Bypassing the cap, lock or limits | Design rule (section 14.3), code review | Phase A |
| Manual and any stored text shown as text or as allowed elements only (15.5); `everyone` denied writing in the DAM manual folder, which audit admins may change | Stored script injection into the console | Server-side element tree, console inserts text only (build test), ACL | Phase E |
| Service user: read only; no write outside `/var/dept-addons/audit`, Inbox tasks and `/var/workflow/instances` (needed to start the workflows); no `crx:replicate`. Cloud Service: principal-based rules, so it can read `/content/dam`, which the audit never does (owner, 2026-11-29). 6.5: resource ACLs that deny it `/content/dam` | The add-on changing or publishing content | Repoinit, build test on both variants | Phase A |

### 16.3 Instance load and other queries

| Guardrail | Protects against | Enforced by | Proven |
| --- | --- | --- | --- |
| Run cap per environment, lock, 1-4 projects, component / folder / index-hit limits | Overload, out-of-memory | Sections 6.7 and 15.7 | Phases A, C |
| One background thread at minimum priority; speed limit; back-off on load and long-lived memory; off-peak schedule; max run time | Competing with authors | Queue config, stage loop | Phase F load test (p95 within +10%), open |
| **Index `selectionPolicy=tag`**: Oak never uses the audit index for other queries | Existing client or AEM queries changing plans or slowing down | Index definition, build test | Phase A (`explain` of a few OOTB queries before / after) |
| Index async only, DAM excluded, exact-match fields only, no full text | Indexing cost on Author and Publish | Index definition, build test | Phase A (index size) |
| Nothing heavy at bundle start or on configuration change | Slow deployments, slow restarts | Code rule: activators only register | Phase A |
| **Pause after 2 failed runs in a row**: no run starts, urgent included, until an audit admin resumes; admins told through a workflow (section 17) | A broken setup failing again and again | Gate node, `AuditPause` | Phase A (done) |
| On/off switch per environment (7.6); switching off stops a running stage at the next batch | Any unexpected behaviour at a client | Cloud Manager environment variable | Phase A |

### 16.4 Isolation from the client's code and settings

| Guardrail | Protects against | Enforced by | Proven |
| --- | --- | --- | --- |
| Everything namespaced: package `com.dept.addons.core.audit`, topics `dept/addons/audit/*`, paths `/var/dept-addons/audit`, groups `dept-addons-audit-*`, clientlib category `dept-addons.audit.*`, index tag `componentAudit` | Clashes with client code | Build test on names | Phase A |
| **No Sling filters, no overlays of `/libs`, no resource decorators, no global clientlib categories, no authoring dialog changes** | Changing AEM behaviour for authors or visitors | Build test (no `Filter` classes or `/apps` overlays of `/libs` paths in the audit) | Phase A |
| **Client-owned global settings are documented, never shipped** (no build check, owner 2026-11-30): Day CQ Mail Service, Ad-hoc Task Purge, maintenance windows, advanced networking | Overwriting the client's mail or purge settings for everything else | Review | Phase A |
| Only configurations scoped to the add-on ship (job queue for our topics, Workflow Purge instance filtered to our model, our OSGi configs) | Side effects on other workflows or jobs | Config review, build test | Phase A |
| No new third-party bundles; only the AEM SDK, POI provided by AEM and libraries embedded privately in our bundle | Dependency conflicts with client bundles | Bundle manifest test (as `ManifestCompatibilityTest`) | Phase A |
| Shipped content uses **merge** filters only where clients may edit (manual, settings); our own nodes use replace filters scoped to our paths | Deleting client content on deployment | `filter.xml` review, build test | Phase A |

### 16.5 Publish, Dispatcher and CDN

| Guardrail | Protects against | Enforced by | Proven |
| --- | --- | --- | --- |
| Section 9.4 guards (configs only in `config.author*`, run-mode checks, no `Replicator`, no Dispatcher rule) | Audit code on Publish | Build tests | Phase A: nothing registered on the local Publish |
| **Nothing written under `/content`**; run data lives in `/var`, which tree or page activation never carries | Audit data reaching Publish through a user's "publish tree" | Service user has no write on `/content` | Phase A |
| `crx:replicate` denied to everyone but administrators on `/content/dam/dept-addons/component-audit` | The manual being published by accident | Repoinit | Phase E |

### 16.6 Deployment, upgrade and removal

| Guardrail | Protects against | Enforced by | Proven |
| --- | --- | --- | --- |
| **Off after deployment**: `enabled=$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]`; each environment enables it with a Cloud Manager variable (7.6) | A deployment changing a client's instance before anyone decides | OSGi config + environment variable | Phase A |
| Index changes only as a new version (`-custom-2`), never edits; release notes warn that the first build lengthens the deployment on large content | Failed or slow deployments | Adobe naming rule, release checklist | Phase F |
| **Removal procedure** documented: switch off, remove schedules, release removing the index, delete `/var/dept-addons/audit`, groups and the workflow models | Leftover schedules firing jobs with no consumer, orphaned data | Procedure in the release notes (housekeeping does not remove orphaned schedules) | Phase F |

### 16.7 Accountability

| Guardrail | Protects against | Enforced by |
| --- | --- | --- |
| Every run records who started it (or "scheduled"), what it covered, every stage outcome and every notification and email sent | Not knowing what ran and who received what | Run record (section 7.4) |
| Settings changes keep the last modifier and time; deleting a run is logged with the user | Untraceable changes | `jcr:lastModifiedBy` on settings, log entry |

## 17. Starting, scheduling, pausing and deleting (owner, 2026-11-30)

These rules replace anything above that differs.

### 17.1 Limits and hours per environment

| Environment (run mode) | Runs allowed | Scheduled start times |
| --- | --- | --- |
| Production (`prod`) and any environment without its own settings | 1 in 72 hours, urgent runs included | 00:00 to 09:00 |
| Stage (`stage`) | 10 in 24 hours | Any time |
| Dev, RDE, local SDK (`dev`, `rde`, `sdk`) | 10 in 24 hours | Any time |

Hours are in **IST** by default; an environment can set another zone with `DEPT_ADDONS_AUDIT_TIMEZONE`. Hours and limits are
fixed in git per run mode.

### 17.2 Run now or schedule once

- **Run now (urgent)** starts at once, at any hour, with no extra confirmation. The run limit and one-at-a-time rule apply.
- **Schedule once** (like publishing a page later) starts at a chosen date and time, 2 minutes to 30 days ahead, inside the
  allowed hours. It exists to keep the audit's load away from the busy hours of the instance (authoring, bulk image
  processing). One run can be scheduled at a time. It is a Sling scheduled job (`schedule().at(date)`), state `SCHEDULED`.
  The limit is checked when scheduling (for that moment) and again when it starts. A run that could only start outside
  the allowed hours (instance down at its time) is refused. Cancelling closes it in the background.
- Replaces the recurring schedules planned earlier.

### 17.3 Pause after two failures

- A **failure** is a run that started and could not finish (error after retries, lost lock, too long, lost job, could not be
  queued). A refused run ("Not started": selection, index, limit, busy, pause) and a stopped run are not failures; a
  successful run starts the count again.
- After **2** in a row **all** runs are paused, urgent and scheduled included, until an audit admin presses **Resume audits**
  in the console. The gate enforces it in the same save that would let a run in.
- Administrators are told through the AEM workflow `dept-addons-audit-failure` (one participant step for
  `dept-addons-audit-admins`). Its payload is a node under `/var/dept-addons/audit/incidents` with the error details, also
  given as workflow title and start comment. Only the `/conf` model ships; **Sync** it once per environment. If the
  workflow cannot start, a plain Inbox task with the same details is sent instead. Completed instances are purged after 30
  days by a Workflow Purge configuration limited to this model.

**Access needed to start a workflow (found on the instance):** the audit service user needs to read `/var/workflow/models`
and to write under `/var/workflow/instances`, where AEM stores every workflow record. It was granted as `jcr:read` and
`rep:write` together; **whether a smaller set of rights is enough has not been tested**. As granted, the user could change
or remove any workflow record, not only the audit's (the audit code only starts its own workflow). **Left as built (owner,
2026-11-30); check with the client's security review before a client rollout.**

**Proven on the local SDK (2026-11-30):** before the model is synced the Inbox task arrives instead; after Sync the workflow
runs with the incident node as payload and the errors as title, start comment and metadata; a full administrator and an
ordinary author who is an audit admin both see the item, and the latter can open the details but not the run records.
Also proven: pause blocks "run now" and scheduling; Resume lifts it; a run scheduled three minutes ahead started on time;
only one can be scheduled; cancel removes the schedule; delete removes record and Inbox task; Production hours put on the
SDK allow 00:00 and 08:59 and refuse 09:00 to 23:59. The purge configuration removes **completed** instances only, so
administrators should complete the item rather than terminate the workflow.

### 17.4 Delete a run

**Delete** (finished runs, with AEM's confirmation dialog) marks the run and queues the clean-up job, which removes the
record and its Inbox notifications in the background.

### 17.5 Dropped

Versioning of saved settings; a build check for client-wide settings; the working-hours confirmation.

| # | Decision | Date |
| --- | --- | --- |
| 21 | Limits: Production 1 in 72 h; Stage, Dev, RDE, local SDK 10 in 24 h | 2026-11-30 |
| 22 | Run now (urgent, same limit) or schedule once; Production schedules 00:00-09:00 IST, other environments any time | 2026-11-30 |
| 23 | Pause all runs after 2 failures in a row, resume by an audit admin; workflow notification with the error details | 2026-11-30 |
| 24 | Delete a run through the clean-up job | 2026-11-30 |
| 25 | No settings versioning; no build check for client-wide settings | 2026-11-30 |
| 26 | The add-on targets AEM as a Cloud Service and AEM 6.5 LTS (replaces "AEMaaCS only"); the audit repoinit exists per flavour, with resource ACLs on 6.5 (18.7) | 2026-11-30 |

## 18. As built: phases C to F (2026-11-30)

### 18.1 Delivered

| Phase | Built |
| --- | --- |
| C | The `usage`, `templates` and `fragments` stages with speed limit, back-off and checkpoints |
| D | Technical Audit workbook; CSV zip where Excel cannot be made |
| E | Business Summary (workbook and console view), metrics, health and quality scores, site matrix, trend; console settings; reuse and derived runs (15.3); manual in the DAM; report downloads per group |
| F | Email through the workflow (7.3); schedules came with section 17. **Not built:** incremental runs (a later optimisation) |

### 18.2 Content stages

| Topic | As built |
| --- | --- |
| `usage` | Resource types per folder (facets), then the nodes of each wanted type, then pages, then templates and policies |
| `templates` | Pages, then templates and policies |
| `fragments` | Components inside the fragments (unless `usage` read them), pages, templates, then the places that include a fragment |
| Complete content usage | Includes Experience Fragments unless unticked in the console (an API request has to ask for them) |
| Pages | Only `cq:Page` nodes; of each, `jcr:content` is read: title, template, last modified, publish status, live copy, language, fragment references, configuration |
| Language | Asked of the page; empty when neither a page above it nor its path names one |
| Query size | At most 20,000 rows per query; a larger folder is split into its sub-folders |
| Too large | More pages than the limit is refused in prepare. While reading, the run ends as failed with a plain message for too many pages, more search results than the limit (checked against the facet counts before the nodes are queried) or memory that stays high |
| Resume | Checkpoint about every 5,000 records or search results; a repeated stage goes on from it |

Speed and run settings, `com.dept.addons.core.audit.AuditRuntime`:

| Property | Shipped | Range | Meaning |
| --- | --- | --- | --- |
| `maxReadsPerSecond` | 500 | 10-5000 | Index results, pages and template nodes together |
| `maxLoadPercent` | 90 | 20-1000 | Pause while the load average per processor is above this |
| `maxHeapPercent` | 85 | 50-95 | Pause while long-lived (old generation) objects fill more than this share of the largest heap; the whole heap where there are no generations |
| `pauseSeconds` | 5 | 1-60 | One pause |
| `heapPatienceSeconds` | 300 | 30-1800 | Memory still high after this: the run fails as too large |
| `maxRunMinutes` | 120 | 10-720 | Longest run |
| `reuseDays` | 7 | 1-30 | Freshness limit of reuse (15.6) |

### 18.3 Reports and Business Summary

| Topic | As built |
| --- | --- |
| Technical Audit sheets | Cover, Executive Summary, Component Inventory, Classification Detail, Duplicate Analysis, Usage Analysis, Component-Page Map, Pages, Templates, Experience Fragments, Unresolved References, Cross-Site Reuse. A sheet or column whose data the run did not read is left out |
| Business Summary sheets | Summary, Metrics, Sites, Most used components, Use across projects (the last three where the run has the data) |
| File names | `Technical-Audit-<projects>-<yyyy-mm-dd>` and `Business-Summary-...`; the day the content was read, else the run's |
| Without Excel | Apache POI is an optional import. If it cannot be used: a zip with one CSV per table and `summary.md` |
| Metrics | The areas of 4.1; a metric appears only when the run read what it is computed from. "Top 10 most used" is its own table. Near duplicates count from 80%; low use is fewer than 3 pages; deep inheritance is a chain longer than 3 |
| Default thresholds | As in 4.1. A metric with neither threshold has no status |
| Status | Red beyond the red threshold, else amber beyond amber, else green. A console benchmark replaces both thresholds of its metric |
| Health score | Since 2026-12-02: each rated measure adds 100 (green), 79 to 50 (amber, falling from the amber to the red limit) or 49 to 0 (red, falling the further beyond the limit; the distance counts for half at 5 items, 10 percentage points or 10 score points); area = average of its measures, overall = average of the areas. Before: green 100, amber 50, red 0 |
| Component quality score | Authoring dialog (own or inherited) 40, component group 30, README 20, description 10. Not the Component Library's score |
| Site matrix | Per site: pages, live pages and the headline metrics of what its pages use |
| Trend | Against a successful kept run of the same projects, folders and filters (page status included) that read at least what this one reads: the one with the newest content older than this run's (for code only: the newest created before). `same`, `better` / `worse`, or `up` / `down` without a status |
| Personal data and paths | The Business Summary holds no repository paths or resource types |

### 18.4 Console settings

| Setting | Default | Allowed |
| --- | --- | --- |
| Reports | Both | At least one |
| Notified groups | `dept-addons-audit-tech`, `dept-addons-audit-business` | An existing group |
| Keep runs / days | 10 / 90 | 1-20 / 7-365 |
| Email, addresses | Off, none | Business Summary ticked; 1-20 addresses in allowed domains |
| Benchmarks | Per metric | Only changed ones are stored |

A run freezes a copy when it starts. A save sends back the version it loaded; if someone else saved meanwhile it is refused.

Server side (OSGi, `config.author*`): `AuditStatus` (switch), `AuditRunCap` (6.7), `AuditScheduleRules` (hours, zone),
`AuditRuntime` (18.2), `job.AuditHousekeepingJob` (cron `0 30 3 * * ?`, retention until settings are saved, storage warning
200 MB), `mail.EmailSetup` (`email.enabled`, shipped `false`; `email.allowedDomains`, shipped empty).

### 18.5 Console tabs and access

| Group | Tabs | Downloads | Also |
| --- | --- | --- | --- |
| `dept-addons-audit-admins` | New audit, Reports, Delivery, Benchmarks, Help | Both reports | Run, stop, cancel, delete, resume, change settings and the manual |
| `dept-addons-audit-tech` | Reports, Help | Technical Audit | Sees paths and resource types; reads the Business Summary on screen |
| `dept-addons-audit-business` | Reports, Help | Business Summary | No paths, resource types or Technical Audit; messages that could name a path are replaced |

Each group is recognised by a marker node it is granted. Anyone else gets no tile and no console, and the API refuses
them. Downloads are Sling's default GET on the run folder, limited by repository access to the group's own files.

### 18.6 Fixed after the first live runs

| Found | Fix |
| --- | --- |
| AEM's language service logged a warning for every page | The language is asked of the page (18.2) |
| The memory back-off paused although the server was healthy | It measures long-lived memory, not the whole heap |
| A "Complete content usage" audit left Experience Fragments out unless asked | Included by default |

### 18.7 Two platforms from one source

| Topic | AEM as a Cloud Service | AEM 6.5 LTS |
| --- | --- | --- |
| Build | Flavour `aemaacs` | Flavour `aemams`; the root `pom.xml` differs only in its platform lines (CONTRIBUTING.md) |
| Audit repoinit | `...~dept-addons-audit-author-aemaacs` | `...~dept-addons-audit-author-aemams`. `ui.config` packages only the one of the flavour; the build fails if it is missing |
| Service user | `system/cq:services/dept-addons`, principal-based rules | `system/dept-addons`, resource ACLs (principal-based access is not enabled there); `/content/dam` denied; named read access to the settings folder |
| Switching on | Cloud Manager variable `DEPT_ADDONS_AUDIT_ENABLED` | The same environment variable for the Java process, or OSGi `com.dept.addons.core.audit.AuditStatus` |
| Instance without environment placeholders (classic 6.5) | n/a | Stays off until the OSGi value is set; time zone defaults to Asia/Kolkata |

### 18.8 Verified (local AEMaaCS SDK Author and local AEM 6.5 LTS Author, 2026-11-30)

Through the endpoint and a real browser.

| Proven | Result |
| --- | --- |
| Counts on an invented test project | Equal to the retired extension on both platforms |
| Four real projects on the SDK (1,360 pages) | About 70 seconds, no pauses, no add-on warnings; pages, usage, fragments and unresolved types equal the extension. Expected differences: only `cq:Page` nodes are pages; a shared library that was not selected is not listed |
| Questions | Every focus and filter |
| Reuse | A derived run equals a new one |
| Runs | Run limit; schedule once and cancel; stop; switch-off during a run; delete; retention |
| Settings and delivery | Validation and conflicts; benchmarks; report choice |
| Email (local test mail server) | Sent; "not delivered" when the server is down |
| Failures | Pause after two failures, workflow notice, resume |
| Access | Each group, an ordinary author and anonymous |

**To be recorded:** Publish isolation.
**To be recorded:** Component Inventory regression.
**To be recorded:** local load measurement.

### 18.9 Known limits and open items

| Known limit | Detail |
| --- | --- |
| Recent changes | Content changed in the last minutes may not be counted yet (asynchronous index) |
| Narrow windows | The page can be swiped sideways into empty space, as the Component Library console does too (AEM page shell) |

| Open (cannot be done on a local machine) |
| --- |
| Load test on a client's Cloud environment (done locally 2026-12-02: p95 -1% with 1 client and -4% with 4 while a complete audit of 6,060 pages read 102,000 search results in 227 s; `tools/e2e/check_load.py`) |
| Review of the Business Summary with an account or project manager |
| Real mail through a client's mail server |
| A classic AEM 6.5 (non-LTS) instance |
| Client security review of the write access to workflow instances (17.3) |

Not built: incremental runs (section 10).

## 19. Owner changes 2026-11-30 (as built)

These replace anything above that differs. User documentation: [website/docs/component-audit](../website/docs/component-audit/overview.md).

| Topic | Now | Replaces |
| --- | --- | --- |
| What a run answers | Always one full report: components, usage, templates, Experience Fragments (when a fragment folder is given) and duplicates. No question choice and no filters | 15.1, 15.2, 15.4 |
| Reuse | Not offered; every run reads the content again. Unused reuse code remains ([BACKLOG.md](BACKLOG.md), A6) | 15.3, 15.6 |
| Console | Tabs **Run audit** (up to 4 projects, site and fragment folders with checks and suggestions, now or schedule once), **Reports** (latest, earlier, unfinished) and **Settings**. No Benchmarks tab, no Help tab | 7.1, 7.2, 18.5 |
| Report | One workbook, `Component-Audit-<projects>-<yyyy-mm-dd>.xlsx` (CSV zip without Excel): Overview, Metrics, Sites, Components, Component usage, Pages, Templates, Experience Fragments, Duplicates, Issues. A sheet whose data was not read is left out | 2, 18.3 |
| Access | Audit admins and `-tech` download the workbook; `-business` reads the results on screen only | 2, 18.5 |
| Settings | Reports kept, days kept, email. No report choice, notified groups or benchmarks; the thresholds are fixed in code | 7.2, 18.4 |
| Inbox | Exactly one notification per run, to the person who started it. One separate alert to the audit admins when audits pause after two failures | 2, 6, 18.4 |
| Email | The summary in the message, no attachment | 7.3 |
| Manual | Not part of the product; `COMPONENT-AUDIT-MANUAL.md` is deleted. The documentation site replaces it | 15.5 |

Verified on 2026-11-30, local instances only: 810 unit tests (Cloud Service build); counts equal to the retired reference
tool on an invented test project on both platforms; on a content set of 1,360 pages and 314 components the workbook agreed
row by row with the stored result and the reference, with the expected differences (only `cq:Page` nodes are pages; a
component's own edit configuration counts as a change; templates used only by fragment variations are not unused), in
about 70 seconds; browser checks (administrator on both platforms; developer, business reader and switched off on 6.5
LTS); stop, switch-off and bundle restart during a run; schedule and cancel; run limit; pause and resume; retention; email
delivery and failure with a local test server; access per group, ordinary author and visitor; nothing registered, stored or
readable on Publish.

Not verified: server load test, a client's Cloud environment, a real mail server, classic AEM 6.5, saving Component Library
settings after the storage code moved.

