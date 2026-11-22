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
3. **Publish runs no add-on logic:** no job consumer, no servlet, no scan, no service user. An anonymous visitor loads the
   page and the browser reads the static JSON. The site-level access control (basic auth on the micro-site domain) belongs
   to the project's infrastructure and is **parked**: not built, not blocked.
4. The job runs on Author only, so cluster behaviour is the Author cluster's scheduling (**To verify** with two Author nodes).

Rules: a failed or empty run never replaces the last good snapshot; one failing project does not stop the others; the
library page's own components are excluded from "where used"; nothing in the Publish JSON reveals unpublished paths, user
ids, `/apps` paths or cron expressions.

## 5. Default content and upgrades

The template, its policy and the page ship as mutable content (`/conf`, `/content/dept-addons`) in merge mode, so a project's
edits survive a redeploy. Upgrading template structure is an explicit action ("Update template"), never silent. The page
component is self-contained (no Core Components version dependency). **To verify:** policy-level clientlib assignment, and the
Cloud Manager content validation of these paths in a real pipeline (only possible in a Cloud Manager environment).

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
| Publish | enable / disable (disable also removes the Publish copy), queue check, per-agent status, hash-named data files plus a small manifest for cache safety | | closed-user-group mode |
| Micro-site | search, category filters, detail, deep links, "where used", generated-at banner, empty / error / stale states, accessible, responsive, light and dark, noindex, no external CDN, no inline script | translated UI text, duplicates view | |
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
- Which add-on owns component-level analysis (context.md D14), since Content Analysis is parked.
- Classic 6.5.x and a real Cloud Service environment: not yet run.
