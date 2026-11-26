# Component Audit: scope and technical workflow (add-on 2, AEMaaCS only)

Status: **DRAFT v3 for discussion**, 2026-11-26. Replaces the parked "Content Analysis" placeholder (ARCHITECTURE.md
sections 2 and 5.4) once confirmed. Where this file and ARCHITECTURE.md disagree, this file wins.

Owner goals (2026-11-26):
1. **Two analyses per run**: a **Technical Audit** (the extension's depth, for developers and architects) and a
   **Business Summary** (metrics, for account managers, project managers and business owners).
2. **Nothing real-time.** No analysis ever runs in a request thread. Everything is delegated to AEM back-end features
   (Sling Jobs, Sling scheduled jobs, Inbox notifications, service users, repository storage); people get notified when it
   is ready.
3. **No impact on the instance.** Performance outranks speed of the report. Built once, used by every DEPT client.

## 1. Name and platform

- **Component Audit** (console tile *Component Audit*; Java package `com.dept.addons.core.audit`; job topics
  `dept/addons/audit/*`).
- **AEMaaCS only**, built on branch `feature/component-audit` in `dept-addons-aemaacs`. `main` of both repositories is
  untouched, so `tools/check-parity.sh` keeps passing. Nothing is merged into or verified on 6.5 until the owner decides.

## 2. The two reports

| | Technical Audit | Business Summary |
| --- | --- | --- |
| Readers | Developers, architects, tech leads | Account managers, project managers, business owners |
| Language | AEM terms: resource types, paths, classifications | Plain words; no paths or resource types |
| Content | Everything in section 3 (extension parity) | Metrics matrix, site matrix, health scores, trend, top actions (section 4) |
| File | `Technical-Audit-<project>-<yyyy-mm-dd>.xlsx` (CSV + Markdown zip if POI cannot load) | `Business-Summary-<project>-<yyyy-mm-dd>.xlsx` + the same view in the console |
| Notified group | `dept-addons-audit-tech` | `dept-addons-audit-business` |
| Source | `analysis.json.gz` of the run | `summary.json` of the run (computed from the same analysis, so the numbers always agree) |

Both are produced by the same job run from the same data snapshot: there is no second read of the repository.

## 3. Technical Audit (parity with the extension)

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
| Content Fragments | By model, where referenced, unreferenced. **Opt-in** (section 6) |
| Duplicates | File-hash similarity (threshold 50), exact / near, same-site / cross-site, which to keep, remediation text |
| Cross-site reuse | Same component name across sites and how far they differ |
| Unresolved references | Resource types and templates used by content but defined nowhere; legacy components in content |
| Recommendations | The extension's 24 rules with verbatim text, minus rule 22 (Sling Model: no repository source, context.md D8) |

## 4. Business Summary

**4.1 Metrics matrix** (one row per metric): Area · Metric · Value (count and %) · Status (Green / Amber / Red) ·
Benchmark · Trend vs previous run · Business impact · Recommended action · Effort (S / M / L).

| Area | Metrics | Default Amber / Red |
| --- | --- | --- |
| Component health | Total components; custom vs proxy vs OOTB share; average quality score; no dialog; no group | quality < 80 / < 60 |
| Usage | Unused custom components; components on < 3 pages; top 10 most used | unused > 10% / > 25% |
| Duplication | Exact duplicate pairs; near duplicates ≥ 80%; same component in several sites | > 0 / > 5 exact |
| Templates | Templates; unused; static in use; pages without a template | static in use > 0 = Red |
| Experience Fragments | Fragments; unused | > 20% / > 40% |
| Content Fragments (opt-in) | Fragments; unreferenced; models with no fragments | > 20% / > 40% |
| Cloud readiness | JSP components; classic dialogs; /libs overlays; deprecated foundation; old Core versions | any > 0 = Red (old Core = Amber) |
| Content risk | Unresolved resource types; missing templates; disabled templates with pages | any > 0 = Red |
| Governance | Unused components still allowed by policies; inheritance deeper than 3 | > 0 = Amber |

**4.2 Site matrix**: rows = sites, columns = headline metrics. **4.3 Health score**: 0-100 per area and overall.
**4.4 Top 10 actions**: the highest-impact recommendations in plain words. Benchmarks and weights are defaults, editable
per client in the console.

## 5. End-to-end technical workflow (for discussion)

### 5.1 Rules that hold at every step

- **Request threads never analyse.** A request may only: validate and enqueue a job, read a stored run record, or stream a
  stored file. Everything else is a Sling Job.
- **Jobs run on Author only**, under a service user with read on `/apps`, `/conf`, `/content` and write only on
  `/var/dept-addons/audit`.
- **Each stage is its own job topic** in one queue. A stage reads the previous stage's stored output, writes its own, and
  enqueues the next stage. A failure or a pod restart retries **only that stage**, not the whole run.
- **Every stage is idempotent**: it overwrites its own output, so a retry is always safe.
- **Every stage checks** the kill switch and `JobExecutionContext.isStopped()` between batches.

### 5.2 Sequence

```mermaid
sequenceDiagram
    autonumber
    actor Admin as Audit admin (console)
    participant Servlet as Audit API servlet (Author)
    participant Sched as Sling scheduled job (cron)
    participant Queue as Sling Job queue "dept-addons-audit"<br/>ordered, 1 thread, MIN priority
    participant Jobs as Stage jobs (JobExecutor)
    participant Repo as Oak repository (read-only walk)
    participant Var as /var/dept-addons/audit/<project>/<runId>
    participant Inbox as AEM Inbox (TaskManager)
    actor Biz as Account / PM / business
    actor Tech as Developers / architects

    Admin->>Servlet: POST run (project, type, options)
    Sched-->>Queue: or: cron fires in the off-peak window
    Servlet->>Servlet: validate request, check permission, kill switch
    Servlet->>Var: create run record (QUEUED)
    Servlet->>Queue: add job audit/prepare
    Servlet-->>Admin: 202 Accepted, runId (no waiting)

    Queue->>Jobs: 1. prepare
    Jobs->>Var: take lock, snapshot settings + benchmarks, status RUNNING
    Jobs->>Repo: preflight: roots exist, rough size
    Jobs->>Queue: add audit/components

    Queue->>Jobs: 2. components
    Jobs->>Repo: read /apps/<project>/components (ComponentManager, cq:dialog, nt:file hashes)
    Jobs->>Var: stage/components.json.gz
    Jobs->>Queue: add audit/content

    Queue->>Jobs: 3. content walk (throttled)
    loop batches of pages
        Jobs->>Jobs: rate limit + JVM load/heap back-off, stop check
        Jobs->>Repo: walk cq:Page tree, read jcr:content only (+ /conf templates, XFs)
        Jobs->>Var: append stage/pages.ndjson.gz, checkpoint
    end
    Jobs->>Queue: add audit/fragments (only if CF opt-in) else audit/analyse

    Queue->>Jobs: 4. fragments (opt-in)
    Jobs->>Repo: partitioned queries on the OOTB DAM index
    Jobs->>Var: stage/fragments.ndjson.gz

    Queue->>Jobs: 5. analyse (no repository read)
    Jobs->>Var: read stage files, write analysis.json.gz + summary.json
    Jobs->>Queue: add audit/report

    Queue->>Jobs: 6. report (no repository read)
    Jobs->>Var: Technical-Audit.xlsx + Business-Summary.xlsx (POI streaming)
    Jobs->>Queue: add audit/finalise

    Queue->>Jobs: 7. finalise
    Jobs->>Var: status SUCCEEDED, counters, delete stage files, apply retention, release lock
    Jobs->>Inbox: Notification task to requester + business group (summary link)
    Jobs->>Inbox: Notification task to tech group (technical report link)

    Biz->>Servlet: open console run page / download summary (stored file)
    Tech->>Servlet: download technical report (stored file)
```

### 5.3 Steps in detail

| # | Step (job topic) | Reads | Writes | AEM feature | Load on Author | On failure / stop |
| --- | --- | --- | --- | --- | --- | --- |
| 0 | **Trigger**: console "Run" (POST) or scheduled | Request + settings | Run record `QUEUED` | Sling servlet (Author-only), `JobManager.addJob`; **Sling scheduled jobs** `JobBuilder.schedule().cron(...)` for recurring runs | Milliseconds | Invalid request rejected with the reason; nothing queued |
| 1 | **Prepare** `audit/prepare` | Settings, run modes, roots | Lock node, frozen copy of settings/benchmarks in the run, status `RUNNING` | Service user (repoinit), `SlingSettingsService` | Tiny | Another run holds the lock: this run ends `REJECTED` and the requester is notified |
| 2 | **Components** `audit/components` | `/apps/<project>/components` incl. `cq:dialog` and `nt:file` children | `stage/components.json.gz` | `ComponentManager`, JCR API; reuses Inventory's scanner | Small (`/apps` only) | Retry this stage |
| 3 | **Content walk** `audit/content` | `cq:Page` tree under the project's content roots, `jcr:content` only; templates and policies under `/conf`; XFs under `/content/experience-fragments` | `stage/pages.ndjson.gz` + checkpoint (last page path) | JCR tree walk (no query, no index); JDK MXBeans for back-off | **The only heavy step**: rate-limited, batched, paused, lowest priority | Retry **resumes from the checkpoint**; stop ends `STOPPED` and notifies |
| 4 | **Fragments** `audit/fragments` (opt-in) | Content Fragments by folder | `stage/fragments.ndjson.gz` | `QueryBuilder`/JCR-SQL2 on the OOTB DAM index, partitioned so each query stays under 100,000 nodes | Medium, opt-in | Retry this stage |
| 5 | **Analyse** `audit/analyse` | Stage files only | `analysis.json.gz` (technical), `summary.json` (business) | none (pure Java, Gson) | CPU only, **no repository read** | Retry; pure function of stored input |
| 6 | **Report** `audit/report` | `analysis.json.gz`, `summary.json`, previous run's `summary.json` (trend) | `Technical-Audit-*.xlsx`, `Business-Summary-*.xlsx` | Apache POI SXSSF (bundle shipped with AEM) | CPU + temp disk, **no repository read** | Retry; POI missing → CSV + Markdown zip |
| 7 | **Finalise** `audit/finalise` | Run record | Status `SUCCEEDED`, counters, stage files deleted, old runs deleted beyond retention, lock released | JCR writes in one save | Tiny | Retry |
| 8 | **Notify** (inside 7) | Group settings | Inbox tasks | `TaskManager` Notification task (verified on the Cloud SDK), payload = run page | Tiny | Fallback order from ARCHITECTURE.md 5.4 (default task, then workflow) |
| 9 | **Consume** | Stored run record and files | none | Granite UI console page; download servlet checks the reader group and streams the file | Reads one file | n/a |
| 10 | **Housekeeping** `audit/purge` (weekly) | Run folders | Deletes expired runs, clears stale locks of dead runs | Sling scheduled job | Tiny | Next week |

### 5.4 Job queue and stage chaining

- OSGi factory config `org.apache.sling.event.jobs.QueueConfiguration~dept-addons-audit` (in `config.author` only):
  `queue.topics=dept/addons/audit/*`, `queue.type=ORDERED`, `queue.maxparallel=1`, `queue.priority=MIN`,
  `queue.retries=3`, `queue.retrydelay=60000`. The ordered queue keeps one stage at a time; the lock node in `/var` also
  guarantees one run at a time across several Author pods.
- The run's state machine, stored on the run record: `QUEUED → RUNNING (stage n of 7) → SUCCEEDED | FAILED | STOPPED |
  REJECTED`. Progress per stage through `JobExecutionContext.initProgress/incrementProgress`, mirrored on the run record
  so the console never has to ask the job engine.
- Stop: console "Stop" → `JobManager.stopJobById` on the current stage job; the stage stops at the next batch, the run
  ends `STOPPED`, the lock is released and the requester is notified.

### 5.5 Run folder (the contract between stages)

```
/var/dept-addons/audit/<project>/<runId>/          run record: status, stage, requestedBy, options, times, counters
    settings.json                                  frozen copy of settings and benchmarks used by this run
    stage/components.json.gz                       deleted on success
    stage/pages.ndjson.gz  + checkpoint            deleted on success
    stage/fragments.ndjson.gz                      opt-in, deleted on success
    analysis.json.gz                               technical result (kept: re-render a report without re-reading AEM)
    summary.json                                   business metrics (kept: trend for the next run)
    Technical-Audit-<project>-<date>.xlsx
    Business-Summary-<project>-<date>.xlsx
/var/dept-addons/audit/lock                        held by the running run
```

Stored as plain `nt:file` in `/var`, **not the DAM**, so no asset processing, renditions or metadata workflows run.

### 5.6 AEM back-end features used, and those deliberately not used

| Feature | Use |
| --- | --- |
| Sling Jobs (`JobManager`, `JobExecutor`, queue config) | All processing, stage chaining, retries, progress, stop |
| Sling scheduled jobs | Recurring audits in an off-peak window; weekly purge. Persisted and cluster-aware, replaces our own cron code for this add-on |
| Granite `TaskManager` Notification | "Your audit is ready" to the requester and the two groups |
| Service user + repoinit | Least-privilege read and `/var` write |
| Granite UI (Coral) console | Configure, run, watch status, read the Business Summary, download |
| Apache POI (bundle in AEM) | Both Excel reports, streaming |
| OSGi config with `$[env:...]` | Kill switch, rate limit, max run time per environment, no deployment needed to change |
| AEM Workflow | **Not used** for processing: heavier, keeps its own history and is meant for content approval. Kept only as the last notification fallback |
| Oak query / custom index | **Not used** for pages (tree walk instead); no new index. Only the opt-in CF step queries the OOTB DAM index |
| DAM | **Not used** for reports (no asset processing) |
| Resource change listeners / real-time events | **Not used**: nothing is real-time |
| Email (Day CQ Mail Service) | **Optional** for business readers without an AEM login; needs SMTP egress through Cloud Manager advanced networking (decision 4) |

## 6. Performance: zero-impact design

| Risk on AEMaaCS Author | Mitigation |
| --- | --- |
| Oak aborts queries that read > 100,000 nodes | No content queries; one tree walk (measured 50,135 pages / 2.65 M nodes in 4.7 s on the local SDK); no new Oak index |
| Walking content evicts hot author data from the node-store cache (Cloud Author uses a remote store) | Rate limit on nodes per second, batches with pauses, `jcr:content` only, needed properties only, never into child pages from `jcr:content` |
| Competing with authors | Single thread at minimum priority; back-off when JVM load or heap is above the limit; off-peak schedule; "Run now" in working hours asks for confirmation |
| Long runs vs deployments / pod replacement | Per-stage retry with checkpoint resume; max run time; stop between batches |
| Heap | Compact structures; stage data streamed to gzip files, not kept in memory between stages; POI streaming (100k rows in 0.8 s measured) |
| Writes | Only stage files, two reports and a run record per run, in `/var` |
| Misbehaving at a client | Kill switch per environment; running stage stops at the next batch |
| Publish | Nothing registered there (`config.author` only, run-mode guard); no Dispatcher change |

Faster later without more load: **incremental runs** (re-read only pages whose `cq:lastModified` changed; full run weekly
because programmatic writes do not always set the date).

**Proof (acceptance):** on the local SDK and then a client Dev environment on Cloud Service, run the audit while a script
loads the Author (page editor, Sites console, search); Author p95 response time stays within an agreed margin of the
baseline (proposed +10%). The real per-node speed on a Cloud Author is unknown until measured there; that measurement sets
the default rate limit. Then Stage, then Prod.

## 7. Out of scope

AEM 6.5 / AMS; anything on Publish or the Dispatcher; content-package or offline input; Sling Model detection; duplicate
detection for templates, XFs and CFs; SEO, accessibility or page performance audits; automatic fixes.

## 8. Phases

| Phase | Delivers | Done when |
| --- | --- | --- |
| A | Branch, queue config, run record + state machine, lock, kill switch, stage chaining with empty stages, Inbox notification, console run list | An empty run goes QUEUED → SUCCEEDED on the local SDK, notification arrives, stop/restart/kill switch proven, console screenshot checked |
| B | Stage 2 components + analysis of components, duplicates, cross-site reuse | Matches the oracle |
| C | Stage 3 throttled walk with checkpoint, usage, pages, templates, XFs, unresolved | `overall` matches the oracle on one real project |
| D | Technical Audit workbook + CSV fallback, recommendations | Report downloaded and opened |
| E | Business Summary workbook + console view, site matrix, health scores, trend, top actions | Owner reviews it with an account/PM user |
| F | Load proof (local + client Dev), CF opt-in, scheduled runs, purge, incremental runs | Footprint within margin; owner sign-off |

## 9. Decisions for discussion

1. Stage-per-job chaining with checkpoint resume (recommended) or one job per run that restarts from scratch.
2. Reports in `/var` (recommended) or the DAM.
3. Who receives what: requester + `dept-addons-audit-business` (summary) + `dept-addons-audit-tech` (technical).
4. Business readers without an AEM login: give them AEM accounts in the business group, or add email (needs SMTP
   egress set up per client).
5. Business Summary format: Excel + console view (recommended); PDF later if needed.
6. Usage counts all Author pages with "published" as a column and filter (recommended), or published pages only.
7. Duplicates included (recommended); Content Fragments opt-in (recommended).
8. Acceptance margin for Author response time during a run (proposed p95 within +10%).
9. Default benchmarks (4.1) and retention (last 10 runs per project).
