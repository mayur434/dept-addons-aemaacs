# Component Inventory: end-to-end validation on AEM 6.5 LTS

Identical in both repositories. This is the record of running the finished add-on (not the Phase 0 probe) on a 6.5 LTS Author and
Publish, with the checks that were run, what they found and what is still not proven. The earlier runtime proof is
[PHASE0-AEMLTS.md](PHASE0-AEMLTS.md). Open points are in [BACKLOG.md](BACKLOG.md); the
current state of both add-ons is on the *What has been checked* pages under [website/docs](../website/docs/validation.md)
and [website/docs/component-audit](../website/docs/component-audit/validation.md).

## What was run

| | |
| --- | --- |
| Date | 2026-11-28 |
| Platform | AEM 6.5 LTS quickstart `cq-quickstart-6.6.0.jar`, run modes `author` and `publish`, `nosamplecontent`, Java 21, one Author (4506) and one Publish (4507) on one machine |
| Build | the AEM 6.5 repository (`flavour aemams`), compiled against `uber-jar:6.5.0:apis`, 267 unit tests green; the package installed on Author and on Publish |
| Core Components | 2.33.0, the plain `.zip` of `core.wcm.components.all` (the one for 6.5, not `-cloud`), **installed by hand**: the container package did not install its sub-packages through the package manager, so `config`, `content` and `extensions.amp.content` were installed one by one. A fresh 6.5 has none of them, and the library page needs them (see [BUILD-AND-INSTALL.md](BUILD-AND-INSTALL.md)) |
| Test project | `ltsdemo`: six components that inherit from Core Components (accordion v1, button v2, page v3, teaser v2, title v2) with dialogs of several field types, a design dialog, an edit configuration and in-place editing; two pages that use them; a README and three pictures in the Assets |
| Replication | the classic agent `publish` on Author, enabled and pointed at the local Publish **with a real user** (the shipped placeholder user makes activation silently do nothing) |
| Browser | headless Chrome at desktop (1400), tablet (768) and phone (390) widths, signed out on Publish |

## What was checked, all passing at the end

| Area | Checked |
| --- | --- |
| Install | Bundle active; Author-only parts active on Author and "no config" on Publish; template and proxied client libraries present on both; the console API and page closed to visitors on Publish |
| Tools menu | The card is in Tools > DEPT Addons, its icon draws, and it opens the console |
| Console API | 18 validations: no project, a folder or project that does not exist, a bad page name, a bad schedule, a schedule more often than hourly, a title that is too long, a folder outside `/content`, a broken or empty request, anonymous access, a stale save (409). Each is refused with a plain-English reason and saves nothing |
| Console UI | Six tabs with the crisp names; saved values filled in; the project picker lists the project and leaves system folders out; a bad value shows the unsaved marker and a problem and switches Save off, putting it back clears them; the Save bar at the bottom, hidden on the Manual tab; the Manual rendered on the server from README.md; no accessibility violations (axe-core); no page errors |
| Refresh | Scan of a 6.5 project: version, tags, dialog fields with data types, limits, choices and validators, the inheritance chain to Core Components, edit configuration; three refreshes in a row; the Refresh now click followed to its end |
| Settings that change the library | Where used (published pages only, all pages, counts only), the helper switch, hiding by name, by group and by super type, and the detail sections (only the viewed component carries the heavy data) |
| Library page | Listing, search, authored top and footer, stats band, the page ends on the footer, kept out of search engines, the black hero painted; the component page with all three sections, option cards, the chain, the overview; the README with its table in a scroll box; the gallery with desktop and mobile pictures; the card picture; the second brand; `?sections=`; no sideways scroll and no failed requests at any width |
| Schedule | Preview of the next runs, a daily schedule accepted and removed, one too frequent refused |
| Update template | The template reported out of date; after the update the structure, policies and page are current, the project's page policy kept, a copy saved; a second update works on a published template; in the console the message, the dialog (focus, Escape, Cancel) and the result |
| Publishing | Switch on: page and library on Publish for a signed-out visitor, at desktop and phone width; README and pictures hidden until their files are published, then shown; usage counted for pages that really are published (1 page, then 2, then 0) and the same counts on Publish; unpublish takes the library off Publish, and publishing again brings it back; Update template with publishing on also repairs the template and the page on Publish |
| Permissions | A person with no add-on rights is refused everywhere; a member of the administrators group can use the console, update the template and refresh; with publishing on, Refresh now and Update template are refused for someone without the right to publish |

## Found and fixed here

1. **A second refresh failed with "This session has been closed".** In the default mode the usage count asks the platform's replication
   status provider. On 6.5 LTS it caches statuses that keep reading from the session of the run that asked first, which is closed by the
   next run. When the answer cannot be read, the pages are now asked one by one. The note about it is logged once.
2. **The library page on Publish had no library and no styling.** Visitors cannot read `/conf` on 6.5 Publish, so the page could not
   read the template structure or the policies (log: "template has no structure support"). The Publish configuration now lets everyone
   read `/conf/dept-addons/settings` and nothing else. The Cloud Service Publish did not need it.
3. **Update template with publishing on was allowed for someone who may not publish the page.** The administrators group has every
   right on `/conf/dept-addons`, but the step after the update publishes the page under `/content` as the service user. The update
   now needs both rights, like Refresh now.
4. **A folder check said "does not exist" to a person who simply could not read it.** The message now says "does not exist, or you may
   not read it", and the servlet's comment, which claimed the checks run as the service user, is corrected.
5. **Refresh now could look as if nothing happened.** For about a second after a run is queued the status shows nothing active and the
   previous run on top, and the console stopped looking at that moment. It now keeps looking until the new run appears.

## Refresh now limit, checked on 6.5 and on the Cloud Service SDK (2026-11-28)

Refresh now is accepted once every 3 hours (`manualRefreshMinutes`, from `DEPT_LIBRARY_MANUAL_REFRESH_MINUTES`). Checked live on both
platforms, all passing: the first press accepted and a second refused with 429, `Retry-After` of about 3 hours and a message that says
what the library already holds and when changes made now will appear (the next automatic refresh first when it comes earlier, and
"the automatic refresh is off" when the schedule is off); eight presses at the same moment accepted exactly one and refused the other
seven as "too soon", also on an idle server; the window remembered after the add-on's bundle was stopped and started; the window
opening again after the interval; unusable settings (text, negative, an unfilled placeholder, empty) meaning 180 minutes; `0`
meaning no limit; the update of the template and the settings still working while Refresh now is locked; and, in the console, the
disabled button with the explanation and the countdown, a reload keeping it locked, a stale tab refused by the server, the button
opening by itself with the announcement, and no accessibility violations. Not run live: the automatic refresh itself (it is a
scheduled job that never passes through the servlet, so it cannot be refused by this rule, and it does not reset the window).

Found while checking: with "Published pages only", the platform's replication status service on 6.5 LTS lags by up to about a minute
(a page published 4 seconds earlier was not yet counted, 65 seconds later it was). The count then catches up by itself. The Manual
tells people to wait a minute after publishing. Reading every page's status one by one would remove the lag and cost more reads, so it
was not done.

## Refresh when available (the waiting refresh), checked on both platforms (2026-11-29)

While Refresh now is locked, a person can ask for a refresh to start as soon as the window opens. One request waits at a time. A
one-off scheduled job on the topic `dept/addons/componentinventory/deferred` fires 5 seconds after the window opens. It is dropped
when any refresh started after the request was made; otherwise it starts a refresh (trigger `deferred`), which counts as the
window's manual refresh. The request can be cancelled, and a manual refresh clears it. The record is kept in
`/conf/dept-addons/component-inventory/state`; the service user's write access is on the parent folder, limited to `/state*`, so
deleting and recreating the record does not break a waiting refresh.

Checked live on the SDK and on 6.5 LTS (the scenario script `defer.py`, all passed, and the console script `defer-ui.js`): a request
is refused while the window is open; asking, asking twice and cancelling; the refresh starting by itself; a cancelled request never
firing; a manual press clearing the request; an automatic refresh that started first dropping it; and the settings restored
afterwards. Permissions of the waiting refresh were checked on 6.5 (`defer-perm.py`).

Not tested: a full instance restart while a refresh is waiting (only a restart of the add-on's bundle was), and a scheduled run that
overlaps the waiting refresh.

## The server log, checked on both platforms (2026-11-29)

The error log of the Cloud Service SDK Author and of the 6.5 LTS Author and Publish was read after a full run, and every WARN and
ERROR that this add-on causes was fixed or explained. What it looks like now, measured on both:

| Action | Log lines (WARN and ERROR) |
|---|---|
| A refresh, library files written (twice in a row) | none from the add-on, on both |
| 30 views of the library page | 6.5 Author: 0. 6.5 Publish: 0 once the scripts are compiled. SDK Author: 1 per view (see below) |
| The waiting refresh starts by itself, with the record deleted before | none |
| Update template (a rare action by an administrator) | a few warnings from Adobe's own code (see below) |

Fixed in the add-on: the asset processing that every write of a library file started (several warnings per write, now none: the write
carries the marker the platform's own launchers leave out); the ERROR with a stack trace from Adobe Campaign's page handler on 6.5 for
every page of an Update template backup (a backed-up page is now plain nodes); the ERROR on every library page view on 6.5 (the empty
`structureddata.html` the Core Components page expects); and the access rule of the waiting refresh, which was lost when the record
was deleted (it is now on the parent, limited to the record, and a failure is one line that says what to check).

What is left, and is not caused by this add-on:

- **SDK Author, 1 WARN per page view** (`LaunchesAdapterFactory: Failed adapting resource to Launch`). It is logged for every Core
  Components page there, including Adobe's own examples and the Pidilite site. Author only. Silencing it would mean lowering Adobe's
  logger for the whole instance, which an add-on should not do.
- **6.5, a few `SlingHTLMasterCompiler` warnings once, when a script is first compiled** (`Unknown option 'decorationTagName'` in the
  Core Components 2.33 scripts). Not per view.
- **Update template: the `PageImpl` lock-status warning and, on 6.5, `ModelManagerImpl` warnings.** The platform logs the same when an
  administrator publishes the policies page by hand. A handful of lines per update.
- Not the add-on's: an index of another project on the SDK used here (`/oak:index/knowlegecenter`) logs an ERROR on every index cycle.
- **Not proven:** the asset-processing marker was checked on the SDK and on 6.5. On a real Cloud Service environment asset processing is
  done by Asset Compute and was not available to test; the marker does no harm there, and if it is ignored the library files are
  processed as before.

## Seen and not changed

- **Who can set projects up.** The checks count only what the person can read. The administrators group can read none of the project
  folders, and nobody with only an author's rights can read `/conf/<project>`, so they cannot save a project. Give the people who set
  projects up read access to `/apps/<project>`, `/content/<project>`, the project's assets and its `/conf` folder. That is a permission
  decision, so nothing was granted.
- **A person who cannot see the console at all** gets the platform's 404 on a read and its 500 (`Can't create child on a synthetic
  root`) on a POST. The request never reaches the add-on and nothing is done.
- **"Counts only"** counts published pages and lists none, the same as on the Cloud Service SDK.
- **The schedule message** for an expression that is not a cron comes from the cron library ("Illegal characters for this position")
  and is more technical than the other messages.
- **`Activate` on a page does not prove it reached Publish** (see PHASE0-AEMLTS.md): the replication status says the request was made.

## Not proven

- **Classic AEM 6.5.x** (an older Felix SCR, Sling API and POI than LTS), a real AMS environment, a Dispatcher or CDN in front of
  Publish, and a restart of the instance during a refresh.
- The checks were run from scripts kept outside the repository (headless Chrome and HTTP calls). A repeatable version belongs in the
  build before the next release.
