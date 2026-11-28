# Component Inventory: confirmed plan

Status: **confirmed by the owner on 2026-11-22.** Where this file and [ARCHITECTURE.md](ARCHITECTURE.md) disagree, this file
wins; section 9 lists the places that were reconciled. Statements are **Decided** (owner), **Verified** (checked, with the
evidence in the PHASE0 files) or **To verify** (the walking skeleton must prove it).

Audience: AEM developers building the add-on, and the owner reviewing it.

## 1. Goal

One add-on that works unchanged for every DEPT project (100+): install it, open one console, and the project gets a
component library micro-site. AEM as a Cloud Service and AEM 6.5 / 6.5 LTS behave **the same**; only the implementation
differs (the two repositories differ only in the platform lines of the root `pom.xml`).

## 2. What the add-on ships

| Piece | Decided |
| --- | --- |
| Console | Tools, section **DEPT Addons**, tile **Component Library Setup**. Author only. |
| Template and page | One editable template and one page component, delivered as default content. Teams upgrade them when they choose (see 5). |
| Micro-site | Fixed code (HTL, JS, CSS) that reads the generated JSON. The JSON is **not authored**. |
| Theme | Standard CSS and JS shipped with the add-on, driven by `--dept-lib-*` tokens. A project's own clientlibs are assigned in the template policy to follow its brand guideline. |
| Authoring | Entirely the template and normal Sites page creation. |
| Logic | Everything from generating the JSON to showing it is part of the add-on. The console only configures it and switches it on or off. |

## 3. Console fields

Yours (decided): page title, description, projects discovered from `/apps/*` (read through a read-only service user) with
default paths `/content/<app>`, `/content/dam/<app>`, `/conf/<app>`, and an automatic refresh schedule.

- **Schedule:** a Sling scheduled job (Quartz cron grammar). Validation is Sling's own (`ScheduleBuilder.add(errors)`);
  the **next three run times** come from an evaluator we own, because no Quartz API is exported (**Verified**: scheduled-jobs
  API present on 6.5.0, 6.6.0 and the Cloud SDK; `org.quartz` exported nowhere). Show the server time zone beside the
  browser time. Off by default, a nightly preset, minimum interval one hour.
- **Missing settings added (your item 5):** library page parent path and name; per-project root overrides with an
  exists-and-readable check; component exclusions (`.hidden` stays excluded unless removed on purpose); category labels;
  "where used" mode (published pages by default) and a page cap; README and dialog-field toggles; component image folder;
  site domain per environment; maximum run time and throttle; Run now with last-run status, duration and counts; enable /
  disable (publish / unpublish).
- **Dropped:** nine settings the old extension validated but never used (font, background, dark mode, fallback icon and so on).
- **Readiness panel:** service user, roots, template, page, replication queue and a Publish URL probe, each shown as
  ready, not ready or "cannot verify".
- Settings export and import (never carrying the enabled state between environments).

## 4. Data flow and the Publish rule

1. A job on **Author only** scans the selected projects and writes a versioned snapshot into the DAM.
2. When the micro-site is enabled, the page and the snapshot are replicated to Publish.
3. **Publish does no heavy work.** No job consumer, no scan, no query, no index, no service user. It only renders the
   library pages (HTL and a read-only Sling Model, as the anonymous visitor, by path) and the whole response is cacheable
   (**TTL 25 hours**, decided by the owner). The site-level access control (basic auth on the micro-site domain) belongs
   to the project's infrastructure and is **parked**: not built, not blocked.
4. The job runs on Author only, so cluster behaviour is the Author cluster's scheduling (**To verify** with two Author nodes).

Rules: a stopped, timed-out or failed run never replaces the last good snapshot; if any project fails, the snapshot is kept as it was
(the other projects are still scanned and reported, so one broken project is visible but never removes components from Publish); the
library page's own components are excluded from "where used"; nothing in the Publish JSON reveals unpublished paths, user
ids, `/apps` paths or cron expressions.

## 5. Default content and upgrades

The template, its policy and the page ship as mutable content (`/conf`, `/content/dept-addons`) in merge mode, so a project's
edits survive a redeploy. Upgrading template structure is an explicit action ("Update template"), never silent. The page
component extends the Core Components page (`core/wcm/components/page/v3/page`), as the AEM project archetype does, with proxy
components for container, title, text and image in the group "DEPT Addons". The template's page policy therefore has Adobe's own
dialog to assign a project's client libraries (the brand guideline), and authors may add the DEPT Addons group above the library.
On Cloud Service the Core Components are part of the platform; on AEM 6.5 they are a prerequisite (a project that has a website
already ships them), so `all` does not embed them. **To verify:** the policy dialog and the allowed components in the template editor,
that Publish reads `/conf/dept-addons` policies (no ACL is shipped; the default is assumed), and the Cloud Manager content validation
of these paths in a real pipeline (only possible in a Cloud Manager environment).

## 6. Delivery without Dispatcher changes

**Decided:** the micro-site must work **without any new Dispatcher rule**, and all URLs are relative to the page so URL
rewrites keep working. This is a design constraint, not yet a fact: a default Cloud Service filter set may not allow a raw
`.json` path. The walking skeleton tests the delivery options against the Dispatcher SDK's filters, in this order:
(a) JSON stored as a DAM asset under an extension the default filters allow, (b) the index inlined in the page with details
loaded lazily, (c) everything inlined. The first one that passes unchanged is used; if none does, the owner decides before
more is built.

## 7. Distribution (open)

Signed, versioned artifacts from the public repository, consumed by each project's `all` package. Most projects use `main`
unchanged; a branch named after the project is for code-level changes only. **Open:** where Cloud Manager and AMS fetch the
artifacts (decision 7 of the review); the owner's answer so far concerned the Dispatcher only.

## 8. Use cases and tiers

**v1** is built. **hook** is not built but the design leaves a place for it, so adding it later is not a rewrite.
**out** is not planned.

| Area | v1 | hook | out |
| --- | --- | --- | --- |
| Discovery | project list from `/apps` minus platform folders, editable roots with checks, several content roots per project, overlay flagged, throttled walk for 1000+ components | | |
| Console | optimistic save version, dedicated group with the caller's own rights, export / import, dry run, change audit | OSGi seed for defaults | |
| Generation | explicit empty state, single-flight run, stop, restart-safe, per-project failure isolation, whole-snapshot replace, dialog defaults not exported | incremental scan | |
| Publish | enable / disable (disable also removes the Publish copy), queue check, per-agent status, one `library.json` plus one usage file per project, each overwritten in place and replicated with the library last | | closed-user-group mode |
| Micro-site | **every feature of the extension's micro-site (owner: all v1, end to end)**: fuzzy search, category pills with the "N more" menu, favourites, sort, quality score, scope filter, deep links, "where used" with the filterable page list, stale banner, empty and error states, preview carousel with lightbox, relationships and inheritance chain, HTL and Content XML snippets, README, keyboard shortcuts, accessibility; plus noindex, no external CDN, no inline script | translated UI text | component duplicate check, Sling Model detection (both removed from the micro-site by the owner; any later return belongs to Content Analysis) |
| Authoring | page created once by the console, repair if moved or deleted, excluded from language copies, live-copy rollout, navigation and sitemap | more than one library page | |
| Theme | tokens, isolated CSS, validated client category | brand theme package | |
| Lifecycle | `schemaVersion`, tolerant front end, explicit template update, uninstall checklist, CI against the newest SDK and 6.5 LTS | | |
| Governance | signed versioned artifacts, compatibility matrix, changelog, no telemetry | adoption dashboard | |
| Security | read-only discovery user, writes only under the add-on's paths, path allow-list, CSRF token, escaped output | | |
| Operations | run history, correlation id in logs, redacted diagnostics, health check with remedies, runbook | | |
| Testing | unit, SDK, 6.5 LTS and classic 6.5.x runs, 1000-component fixture, Dispatcher validator, accessibility, upgrade test | | |

## 9. Reconciled with ARCHITECTURE.md

- Tile name: **Component Library Setup** (was "Component Inventory Setup").
- `/conf` and `/content` roots are **required** per selected project (were optional).
- The Dispatcher snippet that "ships with the project" is **not** assumed; see 6.
- The service user is read-only for discovery; it writes only under the add-on's own paths and replicates. It is **not**
  present on Publish.
- Closed-user-group mode is dropped; the Publish audience is anonymous visitors (access control parked, see 4).

## 10. Order of work

1. **Walking skeleton on the SDK and on 6.5 LTS:** tile, create page from the shipped template, write JSON, publish,
   render on Publish through the Dispatcher SDK. It settles the **To verify** items in 4, 5 and 6.
2. Scan core and snapshot format (`schemaVersion`), tested against the oracle sample in `docs/reference/oracle-sample`.
3. Console fields, schedule with the three-run preview, readiness panel.
4. Micro-site features, then theme and template policy.
5. Classic 6.5.x and real Cloud Service runs, then distribution.

## 10a. Delivery model (owner, 2026-11-22)

The add-on ships through each project's **own pipeline**: Cloud Manager for AEM as a Cloud Service, a Jenkins-style
pipeline (with Sonar and similar scans) for AEM 6.5 / AMS. It therefore has to live inside a project's multi-module repo
and build there: modules with the standard layout (`core`, `ui.apps`, `ui.content`, `all`), nothing that needs network
access beyond Maven, code that passes a Sonar quality gate, and a single `all` package that the project embeds.

## 10b. Performance, load and indexes

**Rule: Publish does no heavy work.** No job, scan, query or index runs on Publish. It renders the library pages
server-side (SSR) from content that is already there, by path, as the anonymous visitor; the complete page is cacheable with
a **25 hour TTL** (owner's decision: README and image changes are rare, so a long delay is accepted). Author and Publish run
the **same code** (owner: consistent across tiers).

**README and images (owner's decision, a change from the extension).** In the extension the README was `README.md` inside the
component folder under `/apps` (deployed with the code), read by the Author servlet through a service user (`?readme=<name>`,
256 KB cap) and turned into HTML **in the browser** by an escape-first Markdown renderer; only the images were in the DAM.
Now both live in the DAM, in `<assetRoot>/<component>/`, with `README.md` next to the images (assetRoot defaults to
`<project DAM root>/catalog`, as `/content/dam/<app>/catalog/` was in the extension). Authors publish them with the normal DAM
publish; there is no deployment, no refresh run and nothing in the snapshot. When a detail page is rendered, the server

1. reads `README.md` by path (up to 256 KB, UTF-8) and writes its raw text into the page as inert, escaped text;
2. lists the images in the folder by path (only published assets exist on Publish);
3. hides the README section, the carousel or a thumbnail when its asset is not there. Each is independent.

The browser turns the README text into HTML (CSR) with the extension's escape-first renderer, so no Markdown library runs on
the server and no extra request is needed. The extension's hostile-input tests for that renderer are ported and kept.
Author shows what exists on Author, with a small "not published" badge on Author only.

**Where lookups happen, and how each one is done**

| Lookup | Tier | Method | Index |
| --- | --- | --- | --- |
| Components of a project | Author | the folder `/apps/<app>/components` is walked and each `cq:Component` node found becomes a `Component` through `ComponentManager#getComponent(path)`; the instance's whole component list (`getComponents()`) is never loaded | none (path walk, nothing outside the configured folder is read) |
| README of a component | Author and Publish | direct path `<assetRoot>/<component>/README.md`, at render time | none (path lookup) |
| Thumbnails, carousel images | Author and Publish | the folder `<assetRoot>/<component>` by path, then its children (as the extension did) | none in the extension |
| Templates, policies | Author | direct path | none |
| "Where used" | Author | one JCR-SQL2 query per component (`ResourceResolver#findResources`), pages by `PageManager`, published by `ReplicationStatus` | `dept.componentUsage-custom-1` (below), **required** |
| Library pages, snapshot files, README, images | Publish | by path, cacheable, read-only | none |

**The one index (required).** "Where used" is an exact lookup of `sling:resourceType` under `/content`, so a Lucene property index backs it,
the shape the extension already used: `type=lucene`, `async`, `compatVersion=2`, scoped to `/content`, **not analysed** (its first
version `-custom-1` was analysed, which does not serve equality lookups; a deployed index is never edited, only superseded).
It ships in `ui.apps` as `/oak:index/dept.componentUsage-custom-1` (FileVault folder `_oak_index`; the package type setting
`immutableRootNodeNames` and `allowIndexDefinitions` are set for it). There is no fallback walk any more: if the index is not
built (on 6.5 it is built after install), Oak refuses the traversal, the project is reported as failed and the previous snapshot
stays. **To verify:** the definition on a real instance (build, name rules of Cloud Manager's index checks), that it reaches Publish
too on Cloud Service and what it costs there, and the reindex on 6.5.

**Load rules for the Author run** (`RunBudget`): one run at a time; a pause every 2000 nodes read (default 5 ms); a time limit and a node
limit; cancel at the next node. **Writes:** one library, overwritten in place (owner decision, 2026-11-24): the usage files first
(a usage file whose content is unchanged is not written again), `library.json` last. There is no manifest, no hash in a file name and no
previous generation. The usage file of a project that left the library is taken off Publish and deleted; nothing else is ever
deleted. A run that fails, is stopped or times out never touches the files. **Defaults:** run limit 60 minutes (setting),
minimum refresh interval one hour.

## 10c. Questions raised by comparing this plan with the extension

Answered by the owner on 2026-11-22 unless marked open.
1. README location: `<assetRoot>/<component>/README.md`, next to the images. **Decided.**
2. Freshness: authors publish README and images in the DAM; sections are hidden when not available on Publish; pages are
   server-rendered and cacheable (TTL 25 hours). README goes live independently of any approval. **Decided.**
3. README rendering: in the browser (CSR); the server only inlines the raw text. **Decided.**
4. Feature parity: every feature of the extension's micro-site is v1, end to end. **Decided.**
5. Author and Publish consistent: one code path. **Decided.**
6. Duplicates (context.md D4) and Sling Model detection (D8): **removed from the micro-site and parked** (owner, to keep this
   stage simple). Nothing is built for either, and the snapshot has no field for them. "Not published" badge on Author: **yes**.

## 10d. What the SDK provides, and the few things that are ours (owner, 2026-11-22: use the SDK, write custom code only for what is missing)

Checked against the AEM as a Cloud Service API (`aem-sdk-api`) and the AEM 6.5 `uber-jar` (both contain every class named here).

| Need | From the SDK / platform | Ours |
| --- | --- | --- |
| Component list, title, group, container, super component, dialog resource | `ComponentManager`, `Component` | the rules of which components the library shows (the extension's) |
| Pages of a hit, page title, published state | `PageManager#getContainingPage`, `Page`, `ReplicationStatus` | - |
| Finding the pages that use a component | JCR-SQL2 through `ResourceResolver#findResources`, backed by an Oak index | the statement and the index definition |
| Writing snapshot files, reading them back | `AssetManager`, `Asset#getOriginal`, commons-io | the file layout (`library.json` and one usage file per project, library written last) |
| Library page | `PageManager`, the Core Components page (`page/v3`) and its policy dialog | the template and the few overrides |
| Publishing, unpublishing, permission | `Replicator` (bulk `replicate`, at most 100 paths a call; `getReplicationStatus`; `checkPermission`), `ReplicationStatusProvider#getBatchReplicationStatus` | the order of activation (usage files, page, `library.json` last) |
| Background job, stop, schedule, run history | Sling Jobs: `JobExecutor`, `JobManager` scheduled jobs, the job history (result message) | - |
| JSON | Gson | - |
| Hashing | commons-codec `DigestUtils` | - |
| Cron expression, next runs | Quartz `CronExpression` (not exported by the platform, so two classes are unpacked into the bundle at build time) | the one-hour minimum |
| Console form, project list, path pickers | Granite UI components, a Granite datasource over `ComponentManager` | one script that turns the form into a request |
| Build info | the bundle's own OSGi version (`ComponentContext`); no resource files | - |
| Tests | AEM Mocks (wcm.io) and Mockito, the AEM project archetype's stack | what the mock lacks (replication status, query results) |

Replication stays on the CQ `Replicator`: Adobe's own skills disagree on whether it is supported on Cloud Service, but the SDK API contains it undeprecated, Cloud Manager's analyser passes, Phase 0 replicated with it and AEM 6.5 uses it, so both repositories share the code (owner decision, 2026-11-23). A request is "queued", not "delivered"; Sling Distribution events could confirm delivery and are a later step.

Considered and not used: Context-Aware Configuration for the settings (the console form is prefilled from one settings node and nested
persistence through `ConfigurationManager` is not verifiable without an instance; revisit after the first run) and Query Builder (JCR-SQL2
through the Sling API does the same lookup with one exact statement).

What remains our own code is only what no API does: the extension's component rules and quality score, the Granite dialog field list, the
image choice, the snapshot layout, the path allow-list and the settings validation, the refresh orchestration, and the run budget.

## 10e. Where this lives, and how roots are chosen (owner, 2026-11-22)

`/content/dept-addons` is **this add-on's own root**. No client project is kept there. The add-on ships as one module of a
project's multi-module repository, next to the real website implementation: its components, templates and content are on the
same AEM instance and are what the library describes. The library page therefore lives in the add-on's root, and the roots to
read are chosen in the console from what the instance holds:

- **Projects:** a Granite multifield. Each entry picks a custom app from a list read from `/apps` (folders that contain
  components, minus platform folders; a Granite datasource, `ProjectsDataSource`).
- **Roots per project:** three multi-select path pickers (Granite `pathfield`, `multiple`), reading `/content`, `/content/dam`
  and `/conf` of the instance. Several paths per kind. Left empty, a kind uses the naming convention for the project
  (`/content/<app>`, `/content/dam/<app>`, `/conf/<app>`), so the console never needs typed paths.
- **Granite does the form:** fields, saved values (the form's `dataPath` is the settings node; Granite fills each field from the property of the same name and the projects multifield from the child nodes) and pickers are
  standard components; `console.js` only turns the form into one JSON request and previews the schedule.
- `.hidden` components are always left out; the list in the console adds further groups.

## 10e-2. Library files and the console's component rules (changed 2026-11-24, owner)

**One library.** `library.json` holds the library's settings, the state of each project and every component with its dialog fields.
`usage-<project>.json` holds the pages that use each component of one project (kept apart because a page list can be large and only
the selected component's list is read). Both have fixed names and are overwritten by every run. This replaces the earlier
manifest, hash-named catalog and detail shards and the "current plus previous generation" retention, which existed for a browser that
fetched the files; the page now inlines the data on the server, so nothing fetches them. Publish sees the old library or the new one
as a whole, because the usage files are replicated first and `library.json` last. Between the two, Publish may briefly show page
lists from the new run next to the old library; that is harmless. A replication of the data does not flush the cached library page
(the page is not re-activated by a run): the page shows the new data when its cache entry expires (25 hours by default).

**Which components are read.** Only `/apps/<project>/components` of each selected project; nothing else on the instance.
The Setup console's "Components shown" section decides what is left out:
- the `.hidden` group is always left out, **even when pages use the component**;
- helper components (container, layout grid, parsys, page) are left out unless the box is unticked;
- more can be hidden by folder name (`section` hides every component with that folder name), by path under the component folder
  (`content/spacer` hides only that one), by super type text, and by component group;
- a component with no group is shown under **Others**.

**Component page sections.** The page has three audience sections: Business (overview, status, quality, where it is used), Authors
(the dialog options) and Tech (resource type, inheritance chain, relationships, HTL and Content XML snippets). The console chooses
which of them the library carries (default all three). A section that is not carried is left out of the page **with its data**
(dialog fields, resource and super type, the page list), so it cannot be read from the page source. Visitors can narrow what they
see with `?sections=business`, `?sections=authors,tech` and so on. The request is applied in the browser, never on the server, so
every variant is the same cacheable HTML (Dispatcher ignores or caches query strings in ways that would otherwise serve one
visitor's choice to another). A request can only narrow; it cannot show a section the library does not carry. Detail links keep
the request. Both groups of choices apply from the next refresh, because Publish has no access to the settings.

## 10e-3. The Setup console: tabs, validation, project folders (changed 2026-11-26, owner feedback)

- **Five tabs**, each short: Library (title, description, parent folder, page name), Projects, Components (what to hide), Display
  (page sections, "where used", pages per component), Refresh and publish (schedule, limit, publishing, Run now and history). The Save
  bar stays in view. Every field has a tooltip (the Granite field description).
- **Validation while editing.** `console.js` posts the form to `.validate.json` after each change (a short pause); the server
  returns every problem, each with the field it belongs to. The field is marked, the message sits under it, the tab is marked, and a
  list at the top links to each problem. Save is disabled while there is one, and Save checks again. The same check runs inside
  `save`, so the console cannot be bypassed. Besides shape (`SettingsValidator`), `RepositoryCheck` requires that each project's
  `/apps/<app>/components` exists and holds a component, and that every page, asset and configuration folder and the library's parent
  folder exist (as far as the person can read them).
- **Choosing a project resolves its folders.** `.resolve.json?project=<app>` returns the conventional folders (`/content/<app>`,
  `/content/dam/<app>`, `/conf/<app>`), whether each exists, and look-alike folders for one that is missing. The console fills the
  pickers with the folders that exist, shows a status line for each, and offers the look-alikes as one-click choices. Folders a person
  chose themselves for an entry are not overwritten when the entry is re-resolved.
- **Checked in a real browser** (headless Chrome against a local Author): the test drives all five tabs, the project change, each
  validation rule, the list of problems and Save.
- **Refresh now is limited (owner, 2026-11-28).** A refresh reads every component and counts the pages that use it, so a manual one is
  accepted at most **once every 3 hours**, to protect the performance of the instance. The rule is the server's, in `.run.json`
  (`ManualRefreshGuard`), not the button's: a refusal is a **429 with `Retry-After`**. The interval is the OSGi value
  `manualRefreshMinutes` of `InventoryConsoleServlet`, filled from `$[env:DEPT_LIBRARY_MANUAL_REFRESH_MINUTES;default=180]`, so each
  environment can set its own; an unreadable or negative value means 180 (a typo cannot switch the guard off), more than a week is
  cut to a week, and `0` means no limit, for local development, with a warning in the log. The time of the last accepted manual
  refresh is kept in `/conf/dept-addons/component-inventory/state` (written in the same locked step that checks the limit, after the
  session is refreshed, so presses at the same moment cannot both pass; read again after a restart or on another Author instance).
  Only a manual full refresh counts: the automatic refresh is not limited and does not reset the window, and the light jobs that
  follow switching publishing or updating the template are not limited. A run that was refused or could not be queued does not use
  the window up. **It explains, it does not just refuse:** the status and the refusal say that the library was refreshed recently and
  already has every change made before then, when Refresh now is available again, and when the next automatic refresh is, so the
  person knows when a change made now will appear (the earlier of the two). The console shows this before the button is pressed,
  disables the button with a countdown, and opens it by itself when the time comes.
- **Refresh when available (owner, 2026-11-28).** While Refresh now is locked, `.defer.json` takes a request for one refresh to start
  by itself when the window opens (`.defer-cancel.json` withdraws it). The request (who, when, due time, an id) is kept in the same
  record as the last manual refresh, and a one-off Sling **scheduled job** on its own topic `dept/addons/componentinventory/deferred`
  (stored by Sling, so it survives a restart; not the refresh topic, whose scheduled jobs are removed when the settings are saved)
  fires a few seconds after the window opens. `DeferredRefreshJob` then does one of three things (rules in `DeferredRefresh`): it ignores
  a request that was cancelled or replaced; it drops one when a refresh of any kind (finished, running or queued, not the light
  publish and template jobs) started after the request, because that refresh already has the person's changes; or it starts the
  refresh with the trigger `deferred` and the person's name, and records that moment as the manual refresh, so the 3 hours begin again
  from there. So it adds no load beyond the limit. Only one request waits; a manual refresh that gets accepted clears it; the
  refusal and the console say a refresh is waiting and what happened to the last one (ran, not needed, cancelled, could not start).
  It needs the rights of Refresh now (and the right to publish when publishing is on). The executor runs as the service user, which
  was given write access to the one record `/conf/dept-addons/component-inventory/state` (repoinit creates the record, because the
  access control lives on the node and goes with it if the node is deleted). A request whose job did not run is shown as overdue after
  ten minutes.

## 10f. The library page: how it renders (built 2026-11-23)

Delivery option (c) of section 6 was taken: **the whole snapshot is inlined in the page**, so nothing is requested after the
page loads and no Dispatcher rule is needed.

- **Server (same code on Author and Publish).** The `library` component's Sling Model (`LibraryModel`) reads the snapshot
  (`SnapshotReader`: `library.json`, schema major version checked, the parsed library kept in memory while the file's modification
  time and size are unchanged and for at most five minutes), builds the data
  block (`LibraryBootstrap`) and writes it into `<script type="application/json" id="dept-lib-data">` as Gson output (Gson escapes
  `<`, `>` and `&`, so authored text cannot end the script block). The listing carries every component's card fields. The
  component named in the address suffix additionally carries its pages ("where used"), its gallery and its README text.
- **Address.** `<page>.html` is the listing, `<page>.html/<project>/<component folder>` the detail. Each detail address is a
  separate cacheable response (same HTML, a different data block).
- **README and images** are read per request from `<assetRoot>/<component>/` (README capped at 256 KB). A section is simply
  absent when its asset is absent on Publish. On Author the file is shown with a "Not published" badge when `Replicator` says it
  is not activated. The README text is turned into HTML **in the browser** (`md2html`, escapes everything before adding markup).
- **Browser (`clientlibs/site`).** The extension's script and styles, ported: `pcl-` became `dept-lib-`, the Handlebars
  conditionals were resolved with every feature on, brand colours became neutral tokens plus a dark block, and the duplicate
  section and every `fetch` were removed. Cards, filters, search, favourites, detail view and modals are drawn by script, so
  **first paint needs JavaScript** (a deviation from "SSR first"; README and data are still server-side, only the markup of
  the cards is not).
- **Caching.** On Publish only, `CacheHeaderFilter` sets `Cache-Control: max-age=<n>, public` on library pages; `n` is the OSGi
  value `$[env:DEPT_LIBRARY_MAX_AGE_SECONDS;default=90000]` (25 hours; `0` switches it off). **To verify:** that the CDN and
  Dispatcher honour it (Dispatcher needs `enableTTL`).
- **Checked locally:** 211 JUnit tests (reader, data block, live assets, filter, model) and a jsdom run of the ported script against
  the Java builder's real output (listing, detail, README escaping, badges, modal, not-found, problem and unreadable data). The
  jsdom run is not part of the Maven build.
- **Not verified on an instance:** the page rendering on real Author and Publish, anonymous read access to the snapshot and DAM
  folders on Publish, the template type `/libs/settings/wcm/template-types/empty-page`, the policy dialog.

## 10f-2. The library page: authored top and footer, frozen structure (changed 2026-11-26, owner)

Owner: the top section is generated and authorable, authoring comes first (changing a title must not need a refresh), the footer
goes into the template, and the page is frozen. The quality dashboard strip and the hover tooltips are removed from the site.

- **Structure of the page** (template `structure`): `root` > `hero` (editable container), `library` (fixed), `footer` (editable
  container). Authors can change nothing else, so the page is frozen. `hero` and `footer` have their own policies (`policy_hero`,
  `policy_footer`: allowed components Title and Text, default CSS classes `dept-lib-slot dept-lib-slot--hero|footer` for the look).
- **Generated + authorable top.** The hero is a Title and a Text in the page editor. The generated part is the band under it
  (components, categories, last refreshed), drawn by the `library` component. The detail view keeps the title and hides the text
  and the band. The Title follows the page title until an author types another one (Core Components behaviour); the sticky bar
  shows the title written in the hero.
- **Written once.** `LibraryPage.ensure` creates the page when missing and calls `seed`, which writes `hero` (a Title; a Text with
  the description from the console when it is not empty) and `footer` (a default Text) only when those nodes do not exist. It never
  changes them again, so nothing an author edits or deletes is brought back, and a refresh is not needed to change them. The
  console's page title and description are used only at creation (the labels say "first time only").
- **The tag.** `hero` also holds a `badge`, a Title set to h6 (the smallest heading), styled as the pill above the title. `hero` carries
  `seedVersion`; a top area without it (written before the tag existed) gets the tag once, and is then left alone.
- **The manual.** `core/src/main/resources/.../console/README.md` is shown in the console's Manual tab. The `manual` selector returns it
  as HTML from CommonMark (`ConsoleManual`; raw HTML escaped, unsafe URLs removed; embedded in the bundle at build time).
- **Brands, theme and accessibility (2026-11-26/27, owner).** A black theme and a warm-white/gold theme were tried and rejected; after a
  preview of five directions the owner chose black and white. DEPT (default, `clientlibs/site`): near-black header, numbers band, sticky bar,
  detail header and footer (soft gradients, no hard edge), light grey page, white cards, black primary, grey chips, no colour accent
  (`--dept-lib-gold` is a light grey rule). Client (`clientlibs/site-brand-client`, category `dept-addons.site.brand-client`): cool white,
  navy, teal; it only overrides tokens and loads after the first. The choice is the page property `brandTheme` (Page Properties, tab
  Library brand, a Granite dialog merged into the Core Components page dialog), read in `customheaderlibs.html`, so authors choose it and
  it needs no refresh (activate the page). A project adds its own brand by copying the client folder. Everything comes from `--dept-lib-*`
  tokens (surfaces, text, accent, `--dept-lib-on-primary`, hero/stats/topbar/footer tokens, code background, focus ring, scrim, chips).
  Skip link, `main` landmark, focus rings, reduced motion and forced-colours rules; axe-core (WCAG 2.2 A/AA) finds no violations on the
  listing, a detail page and the console in either brand (contrast on gradients and duplicate ids in Granite's own markup are "needs
  review", not violations).
- **Component page depth (2026-11-27, owner).** `library.json` schema 1.1 adds `tech` to every component (`ComponentTech`, read by `TechnicalReader`
  at run time): the chain from the component up through `getSuperComponent` (title, origin project/app/core/platform, own dialog, design dialog,
  edit config, scripts, client libraries, unresolved super type), placement rules, editor behaviour, parts, other properties and design-dialog
  options; dialog fields gained tab, help text and choices. `LibraryBootstrap` sends it only for the viewed component and per section
  (business: `facts`; authors: field extras, `designFields`, `dialogFromTitle`; tech: `technical`). Ownership (defined here or inherited) is
  read from the component's own node, because `Component.getLocalResource` follows the super type. Users and edit dates are not read.
- **Publish.** The page content is ordinary page content: after an author edits the top or the footer, the page is activated in
  Sites like any page (the refresh publishes the page only when it was never activated).
- **Existing installs.** The content package merges and never overwrites a template or policies, so an instance that already has
  the template keeps the old structure (a `container` instead of `hero` and `footer`) until the explicit "Update template" action
  (built 2026-11-28, console Page tab). It compares the template's `templateVersion` (shipped in the template, 0 when missing) with the
  instance, asks for confirmation, saves a copy under `/conf/dept-addons/component-inventory/template-backups` (newest 5 kept), then
  replaces what is the product's (structure, initial content, policy mappings, the hero, footer, title, text and image policies) and keeps
  what a project chose (the page policy with its client libraries, the page policy the template points at, the template's status, and
  policies under other names). It runs as the signed-in person; a job then gives the existing page its new areas and, when publishing is
  on, sends the template, policies and page to Publish (the page goes with any unpublished author edit). The shipped files are the
  `ui.content` definition files, copied into the bundle at build time and read by a small reader of the package's document view; a test
  fails the build if the package gains a file the reader does not list. Raise `templateVersion` whenever the template changes in a way
  existing installs must get.
- **Owner and Status removed (owner, 2026-11-28).** Nothing reads, stores or shows a component's `catalogOwner` and `catalogStatus` any
  more: not the scan, not `library.json` (schema 1.2; an older file still reads, the fields are ignored), not the page data, and on the
  page not the Status and Owner filters (and with them the whole filter row and its Reset), the overview rows, the card attributes,
  the owner in the search text and the Deprecated banner (driven only by the status). The quality score re-weighted to dialog 35,
  README 30, thumbnail 20, version 15. `catalogVersion`, `catalogTags` and `catalogSubCategory` stay.
- **Removed.** The quality strip (Avg quality, Documented, Governed, Authorable) and `averageQualityScore` in the page data; all
  `data-tip` tooltips and "?" marks on the library page. The per-component quality score, the Quality filter and the detail row stay.

## 11. Decisions since confirmation, and what is still open

**Decided 2026-11-22 (owner):**
- **Licence:** none required. The add-on is for the DEPT organisation. The earlier extension was the benchmark and first
  example; this is a new, hardened implementation, so no third-party copyright notice is carried in the new code.
- **Environments:** the owner runs the local Author and Publish instances. The add-on must be production-grade and work
  end to end locally with `mvn` (build, test, install to the local instance).
- **Cloud Manager content validation** is checked as far as is possible locally (package build and install); a real
  pipeline run is the owner's.

**Still open:**
- Artifact hosting for project builds (section 7). Not a runtime question: visitors reach the micro-site through
  CDN, Dispatcher and Publish, while this is how a project's *build* obtains the add-on. Default taken: a static Maven
  repository in the distribution repository; whether Cloud Manager and AMS builds may fetch from it is to be confirmed.
- Which add-on owns component-level analysis (context.md D14): moot while Content Analysis is parked.
- Classic 6.5.x and a real Cloud Service environment: not yet run.
