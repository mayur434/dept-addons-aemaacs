# Changelog

All notable changes to this repository's product. Format: [Keep a Changelog](https://keepachangelog.com). This file is
per repository and is published next to every release.

## [Unreleased]

### Changed
- Component Audit: every run makes one full report (components, usage, templates, Experience Fragments, duplicates). The
  console no longer offers a question, filters or earlier results; its tabs are Run audit, Reports and Settings.
- Component Audit report: one Excel workbook (Overview, Metrics, Sites, Components, Component usage, Pages, Templates,
  Experience Fragments, Duplicates, Issues) replaces the Technical Audit and the Business Summary files. Audit administrators
  and developers download it; business readers see the results on screen.
- Component Audit settings are only the reports and days kept and the email. One Inbox notification per run, to the person
  who started it. The email holds the summary and no attachment.
- Documentation: the site now covers both add-ons, with a section for each. The Component Library overview moved to
  `/component-library`; every other page keeps its address.

### Removed
- Component Audit: the Benchmarks and Help tabs and the user manual (its content is in the documentation site).

### Added
- Component Audit reads content: how components and templates are used, pages (live or not), Experience Fragments and
  references to things that do not exist. It reads at a limited speed and pauses while the server is busy.
- Component Audit reports: a Technical Audit for developers and a Business Summary for account and project managers, as Excel
  files (a ZIP of CSV files where Excel cannot be made). The Business Summary has a status per metric, health scores, a quality
  score per component, a table per site and the trend since an earlier comparable audit, and can also be read in the console.
- Component Audit console tabs for administrators: New audit, Reports, Delivery (which reports, who is told, how long runs are
  kept, email) and Benchmarks, plus Help. Technical and business readers get Reports and Help, and each group downloads only
  its own report (administrators both).
- Component Audit reuse: when a recent audit (up to 7 days by default) already answers a question exactly, its results can be
  used instead. Nothing is read again and it does not count towards the run limit.
- Component Audit email of the Business Summary to people without an AEM login. Off until it is switched on for the
  environment with the allowed email domains, the AEM mail service is configured and the workflow "DEPT Addons - Component
  Audit email" is synced once.
- Component Audit user manual on the Help tab; a team can replace it with its own file in Assets. Nothing of it reaches Publish.

### Changed
- Component Audit is for AEM as a Cloud Service and AEM 6.5 LTS. On 6.5 it is switched on with the environment variable or the
  OSGi configuration, and its service user gets ordinary access rules.

### Fixed
- Component Audit, found in the first live runs: it no longer logs a warning for every page when asking for the page language
  (the language is empty when neither the page nor its path names one); it no longer pauses a healthy server, because it now
  watches long-lived memory instead of the whole memory; a "Complete content usage" audit includes Experience Fragments unless
  they are unticked.

### Added
- Component Audit analyses components (Component usage, Code health, Complete content usage): kind, dialogs, duplicates and
  names shared by projects; totals are shown on the run. Content is not read yet.

### Added
- Component Audit: run now (urgent) or schedule once; scheduled starts limited per environment (Production 00:00 to 09:00
  IST); delete a finished run through the clean-up job; pause after two failed runs in a row, announced by the workflow
  "DEPT Addons - Component Audit paused" (Sync it once per environment) and resumed in the console.

### Changed
- Component Audit run limit on Stage, Dev, RDE and the local SDK: 10 runs in 24 hours (Production unchanged). A run refused
  before it starts is now "Not started" instead of "Failed".

### Added
- Component Audit console (Tools > DEPT Addons > Component Audit, audit administrators only): choose the question, up to four
  projects and folders, with live checks; run, stop and the list of runs.
- Oak index `dept.componentAudit-custom-1` (used only by queries that name its tag); the audit's queries; before a run
  starts, checks that the indexes answer and that the folders hold at most 50,000 pages.

### Changed
- The look shared by both consoles moved to the client library `dept-addons.common.console`; the Component Library Setup
  console looks the same.

### Added
- Component Audit run framework (no analysis yet, switched off by default): run records, one Sling job per stage on its own
  ordered queue, start / stop / status endpoint, Inbox notifications, daily clean-up, service user and groups (repoinit).
  Test-only library added: `sling-mock-oak`, for the two-servers-at-once test of the run gate.

### Changed
- Package layout: code both add-ons use moved to `com.dept.addons.core.common` (component, platform, repository, run, util,
  validation); the Sling Models moved to `com.dept.addons.core.inventory.models` (the library component refers to the new name).
  Add-ons may use `common` only, checked at build time. No OSGi configuration PID changed.

### Fixed
- The Component Inventory job queue listed `dept/addons/*`, which would also have taken every other add-on's jobs. It now lists
  only `dept/addons/componentinventory/*`.

### Added
- Component Audit, safety core only (nothing can start a run yet): the request rules (1 to 4 projects, folder and filter
  limits), the stages each focus needs, the on/off switch (`DEPT_ADDONS_AUDIT_ENABLED`, off by default), the run limit per
  environment (Production 1 in 72 hours, Stage and Dev 5 in 24) with one lock-and-count gate, and tests that guard them.
  The parked `contentanalysis` request model is replaced.

### Fixed
- Log noise, found by reading the logs of both platforms after a full validation:
  - Every write of a library file (library.json and the usage files) started the platform's asset processing, which cannot make a
    thumbnail of a JSON file and logged about nine warnings per write (more where a "workflow completed" mail is set up). The write
    now carries the marker that the platform's own asset launchers leave out, so no processing starts.
  - Update template saved its backup as cq:Page nodes. On 6.5 each one fired page events: an ERROR with a stack trace from Adobe
    Campaign's handler and a page-lock warning. A backed-up page is now plain nodes (`nt:unstructured`, with `backedUpPage=true`).
  - The waiting refresh no longer depends on an access rule stored on the record itself: deleting that node took the rule with it and
    the refresh then failed, with a stack trace, when it came due. The rule is now on the parent folder, limited to the record by a
    glob restriction, so it survives the node being deleted and made again. If access is ever missing, the log has one line that
    says what to check.
- On AEM 6.5 every view of the library page logged `ERROR Failed to locate script structureddata.html` (Core Components 2.x includes that optional script
  from the page head). The page component now provides an empty one; the library has no schema.org markup to add.
- The library page was not centred on AEM 6.5 (cards and sections ran to the left edge while AEMaaCS was centred). The 6.5 clientlib
  minifier removes the spaces around `+` in `calc(var(--dept-lib-max-width) + 80px)`, which made the rule invalid. The content column now
  uses `max-width: var(--dept-lib-max-width)` with the padding outside it (same 1280px column), and has no `calc()` with `+` or `-`.

### Removed
- Status and Owner (owner request: they were not used). A component's `catalogOwner` and `catalogStatus` are no longer read, stored
  in the library file (schema 1.2) or sent to the page, and the library page has no Status and Owner filters (so no filter row and no
  Reset), no Owner and Status rows in the overview, no `data-owner` and `data-status` on the cards, no owner in the search text and no
  Deprecated banner (it was driven only by the status). The quality score no longer counts them: dialog 35, README 30, thumbnail 20,
  version 15 (still 100 in all, still stored, not shown). A library file written by an earlier version still reads; the two fields
  are ignored. The properties may stay on components and do no harm.

### Fixed
- On the AEM 6.5 LTS Publish the library page showed only its top and footer, without styling, and not the library itself. Visitors cannot
  read `/conf` there, so the page could not read the template structure or the policies ("template has no structure support" in the log).
  The Publish configuration now lets everyone read `/conf/dept-addons/settings` (the template and its policies) and nothing else: the
  add-on's settings and the saved template copies stay private on Author. The Cloud Service Publish reads the template itself and did
  not need this; the rule is harmless there. Found by publishing end to end on a 6.5 LTS Publish.
- Update template with publishing on was allowed for a person who may not publish the library page (found by trying it as a user in the
  administrators group on AEM 6.5 LTS). That group has every right on `/conf/dept-addons`, so the template check passed, but the step
  that follows publishes the page under `/content` as the service user. Like Refresh now, the update now needs the right to publish
  both the template and the page, and says so.
- A person in the add-on's administrators group, who cannot read a project's folders, was told "/apps/<project>/components does not
  exist" when saving settings for it (found on AEM 6.5 LTS with a user who is only in that group). The check has always counted only what
  the person can read, but the message sent them looking for a missing folder. It now says "does not exist, or you may not read it",
  and the servlet's comment, which said these checks run as the service user, is corrected. Who may read what is unchanged: give the
  people who set up projects read access to those folders.
- Console, Refresh now: for about a second after a run is queued, the status can show nothing active and the previous run on top
  (measured on AEM 6.5 LTS). The console used to stop looking at that moment, so a refresh could look as if nothing had happened until
  the page was reloaded. It now keeps looking, for up to 30 seconds, until the new run appears, and then until it ends. The same
  applies to the run that starts after switching publishing on and after updating the template. The note about an unreadable
  replication status is now logged once, not once per component.
- A second refresh failed on AEM 6.5 LTS with "This session has been closed" (found by running the product end to end on a 6.5 LTS
  Author). In the default "Published pages only" mode the usage count asks the platform's replication status provider, which on 6.5
  LTS caches what it returns; a cached status still reads from the session of the run that asked first, and that session is closed.
  When the provider's answer cannot be read, the pages are now asked one by one, which gives the same answer.
- The library showed no styles and no listing on Publish (found by running the publish step against a local Publish). Publish does not
  serve `/apps` to visitors, so the site client libraries (`dept-addons.site`, `dept-addons.site.brand-client`) must be proxied
  (`allowProxy`); without it Publish left them out of the page. Checked signed out at desktop and phone widths: all components list, the
  component pages open, and the README and pictures show once their files are published. The page links now go through `/etc.clientlibs`.
- The library page now ends on the black footer. In Author preview and in the editor, the empty "add a component" drop zone of the frozen
  root container sat after the footer and showed as a light strip (about 90px) under it. It is hidden in every mode; the top and footer
  areas keep their own drop zones inside them.
- README and pictures on phones, found by checking a real README and real pictures at desktop, tablet and phone widths: a wide README table
  no longer stretches the page (the phone zoomed out and cards ran off the edge); it now scrolls inside its own box, keeps whole words, and
  is keyboard-focusable. The gallery's phone height rule was being overridden (a tall grey box with a tiny picture); it now applies. Gallery
  dots are a 24px tap target (were 8px) and the arrows are 44px on small screens. README padding is smaller on phones.

### Added
- Refresh when available (owner request): while Refresh now is locked, a person can ask for one refresh to start by itself when it
  opens, so they do not have to come back. It is the one manual refresh the 3-hour limit allows, started for them, so it adds no load.
  It is dropped when a refresh of any kind starts after it was asked for (the automatic refresh, for instance), because that refresh
  already has their changes; it can be cancelled; only one waits at a time; and a manual refresh by hand clears it. The refusal and the
  console say that a refresh is waiting and what happened to the last one (it ran, it was not needed, it was cancelled, or it could not
  start). The request is kept in the add-on's own record and in a one-off scheduled Sling job, so it survives a restart. The service user
  was given write access to that one record.
- Refresh now is limited to once every 3 hours, to protect the performance of the instance (owner request). The rule is enforced by the
  server, not only by the button: a second press inside the window is refused with a 429 and a `Retry-After`. It explains instead of
  just refusing: the library was refreshed recently and already has every change made before then, Refresh now is available again at
  a given time, and the next automatic refresh is at another, so a person knows when a change made now will appear. The console shows
  this before the button is pressed, disables the button with a countdown, and opens it again by itself. The interval is an OSGi
  setting per environment (`DEPT_LIBRARY_MANUAL_REFRESH_MINUTES`, default 180; an unusable value means 180, so the guard cannot be
  switched off by a typo; 0 means no limit, for local development only). The time of the last accepted manual refresh is kept in the
  add-on's settings area, so it survives a restart. The automatic refresh is not limited and does not count; neither do switching
  publishing or updating the template.
- Update template (owner request): existing installs keep the template they were installed with, because a package install never
  replaces an existing one. The Page tab of the console now says whether the page template is the latest and, when it is not, offers
  **Update template** (after a confirmation). It replaces the structure of the page (top, library, footer), the content of a new page,
  the policy mappings and the policies of the top, the footer and the title, text and image. It keeps what a project chose (its page
  policy with its client libraries, the page policy the template uses, whether the template is switched on, policies it added), and
  saves a copy of the old template first (newest five are kept under `/conf/dept-addons/component-inventory/template-backups`). The
  library page then gets the new top and footer areas, and, when publishing is on, the template, its policies and the page are sent to
  Publish (the page goes with any change not yet published). The shipped files are the content package's own definition files, copied
  into the bundle at build time; the template carries a `templateVersion` to compare. The refresh job's service user may now replicate
  `/conf/dept-addons`.
- Console wording, crisp and consistent (owner request, console only): the tabs are now Page, Projects, Components, Detail page, Refresh &
  publish and Manual (were Library, Projects, Components, Display, Refresh and publish, Manual), and the Manual is rewritten with short
  sections: Quick start, What visitors see, Document a component, Shape the page, Control what shows, Refresh and publish, Fix it. It
  now describes the current component page, shortcuts (Ctrl+S, and the library's `/`, `f`, `?`) and the brand choice. The library site's
  own section names are unchanged.
- Authoring options in detail (owner request): every dialog field is a card with the property name (with a copy button), the data type it
  stores (declared with `./name@TypeHint` or the usual type of that kind of field), the default value, the validation (validators and any
  regex or pattern the dialog sets), limits (minimum, maximum, length, step, folder a picker starts in), placeholder, the tooltip text the
  dialog shows, and the choices of dropdowns and radio or checkbox groups with the default marked. Options are grouped by dialog tab, a
  filter box appears from six options, and the same card is used for the template settings. In-page links jump to the parts of a long page.
- The overview of a component now also shows its description, component group, kind (container or content), what it is built on, the number
  of authoring options and tabs, the number of template settings and whether it can be edited in place.
- Dialog default values are now carried in the library (before they were deliberately left out). They come from the dialog definition, not
  from content, and go through the redactor like every text; the privacy test was changed to say so.

### Removed
- The Quality row of the component page and the Quality filter of the listing. (The score is still computed and stored; nothing shows it.)
- The "Good to know" card (its facts that mattered moved into the overview and the technical facts).
- Component page, more technical depth from the component's own definition (library schema 1.1, additive):
  - Tech: component facts (where the dialog, design dialog, edit behaviour, script and client libraries are defined: here or inherited
    from which component), the full inheritance chain with title, origin (your project, another app, Core Components, AEM platform),
    description and what each level defines, an unresolved super type shown as a warning, editor behaviour (edit config, in-place
    editing, listeners, drop targets), the parts the component is made of (scripts, client libraries, dialogs, nested components) and
    all other component properties (users and edit dates are never read).
  - Authors: dialog fields grouped by tab with type, help text and choices or limits; where an inherited dialog comes from; the design
    dialog options template authors can set.
  - Business: a "Good to know" card (what it is built on, can it hold components, edit in place, template settings, where it can be added).
  - The technical data is carried only for the component being viewed and follows the console's section choice; the listing is unchanged.
- Fixed: the inheritance chain used to show only the super types the library itself contained, so a project component built on a Core
  Component showed one line. It is now read from the AEM Component API through the whole chain. "Dialog inherited" was also always
  false because `Component.getLocalResource` follows the super type; ownership is now read from the component's own node.
- Console: "Unsaved changes" marker and a leave-page warning, Ctrl+S / Cmd+S to save, an "Open the library" link (visitor view, new tab)
  once a refresh has run, a labelled region and announced status for the bar, field problems linked to their field with
  `aria-describedby`, and tabs that say "has a problem" to screen readers. The Save bar is hidden on the Manual tab and now has the
  page's own grey; the error red is darker for AA contrast.
- Library page: skip link, `main` landmark with a label, decorative icons hidden from screen readers, high-contrast (forced colours)
  rules. An automated axe-core run (WCAG 2.2 A and AA) on the listing, a detail page and the console reports no violations.
- A Manual tab in the Setup console: the add-on's `README.md` (capabilities, the five set-up steps, pictures and README in the DAM,
  owner/status/tags, editing the top and footer, `?sections=`, publish, troubleshooting), turned into HTML on the server by CommonMark
  (raw HTML escaped, unsafe links removed) through a new `manual` selector of the console API. CommonMark 0.21.0 (BSD 2-Clause,
  no dependencies) is unpacked into the core bundle at build time, like Quartz.
- The tag above the title of the library page ("Component Library") is back as an authorable Title (smallest heading) in the top area,
  written once by the refresh (a top area from before gets it once; an author can change or remove it).

### Changed
- Library page, final look (owner decision after a preview of five directions): the DEPT brand is now black and white. Near-black header,
  numbers band and footer join a light grey page with white cards through soft gradients; no colour accent, neutral grey group chips,
  black filled chips and icon tiles. The footer is full width and dark. The Client brand (cool white, navy, teal) stays as the second
  brand and now sets the same extra tokens (`--dept-lib-hero-badge-text`, `--dept-lib-stats-label`, `--dept-lib-topbar-text`,
  `--dept-lib-footer-*`, `--dept-lib-hero-border`). Group chips no longer take a colour from the group name; they follow the brand.
- Library page restyled again (owner feedback: the black theme was not right): light, premium and decent. The DEPT brand (default) is warm
  white, charcoal and a restrained bronze/gold; a second brand, Client (cool white, navy, teal), is a small client library
  (`dept-addons.site.brand-client`) that only overrides colour values. Authors pick the brand in Page Properties, tab Library brand
  (`brandTheme` on the page), and publish the page; a project can add its own brand the same way. Colours, the title area, the numbers
  band, the sticky bar and the detail header all come from `--dept-lib-*` tokens. axe-core finds no WCAG 2.2 A/AA violations in
  either brand.
- (Superseded by the light brands above.) Library page restyled as a black theme (near-black surfaces, one gold accent, dark category chips and banners, dark form controls),
  all from the `--dept-lib-*` tokens at the top of `site.css`; text drawn on a gold fill uses `--dept-lib-on-primary`. The sticky
  bar shows the title written in the top area (the h1), not the tag.
- The top of the library page is about a third shorter (the page title's default margin was adding space; the numbers are on one line).
- Library page, authorable top and footer (owner feedback): the top of the page is now a Title and a Text that authors edit in the page
  editor, with the generated numbers (components, categories, last refreshed) in a band under it; the footer is an editable area
  too. Both areas are template containers (`hero`, `footer`) with their own policies; the library itself stays fixed, so the page
  structure is frozen. The refresh writes the two areas once, when they are missing (`LibraryPage.seed`), and never again, so changing
  a title or a footer text needs no refresh; the Title follows the page title until an author types another. The console's page
  title and description are used only when the page is first created.
- Removed the quality dashboard strip (Avg quality, Documented, Governed, Authorable) from the library page, and the average quality
  figure from the page data. The per-component quality (the Quality filter and the Quality row of the detail page) is unchanged.
- Removed the hover tooltips and "?" marks from the library page. The Setup console keeps its tooltips.
- Existing installs keep their old template (the content package merges and never overwrites a template or policies): see the
  "Update template" action in the plan.
- Component Library Setup console, second pass (owner feedback): the Save bar moved from the top to the bottom edge of the window
  (sticky, full width, with the status next to it and a tooltip that says why Save is off); every label, hint, tab, button and
  message rewritten in plain English; the (i) hint now sits right after each label and every field, checkbox, tab and button has
  a tooltip; the validation messages (server and browser) use short plain sentences.
- Component Library Setup console redesigned (owner feedback): five short tabs (Library, Projects, Components, Display, Refresh and
  publish) with the Save bar always in view, instead of one long page; tooltips on every field.
- Strict validation in the console: the form is checked against the server while it is edited, each problem is shown on its own field
  and on a list that links to it, the tab that holds a problem is marked, and nothing is saved while there is one. Besides the shape
  of every value, each project's `/apps/<app>/components` must exist and hold components, and every page, asset and configuration
  folder and the library's parent folder must exist (new `RepositoryCheck`, new `validate` endpoint; `save` applies the same checks).
- Choosing a project fills in its page, asset and configuration folders from its name (new `resolve` endpoint), says which of them
  exist, and suggests look-alikes for a missing one; a person's own choice of folders is kept.
- Library page: the stylesheet had a stray fragment outside a comment, so browsers dropped the whole `:root` block and every colour,
  font and size was undefined (serif text, an invisible title). Fixed. One consistent light theme (the unfinished dark mode is
  removed), page margin reset, one column width, a toolbar that no longer sticks (it covered a third of the window), tooltips on the
  controls, filters, metrics, badges and the three detail sections, and readable category labels ("Accidental death benefit").
- Component Library Setup console, found with a browser test on a local Author: the form is now filled from the saved settings (Granite
  only reads a form's `dataPath`, not the page suffix, which the earlier version relied on, so every saved value was missing from the form);
  the content sits in a centred, padded column instead of against the left edge; the projects of a saved form are read correctly (Granite
  names the fields `./projects/<item>/./name`); the Run and Stop buttons use Coral; the run history no longer prints "undefined".
- One library instead of a manifest with hash-named files (owner request): the run writes `library.json` (settings, project state and every
  component with its dialog fields) and one `usage-<project>.json` per project, each overwritten in place, the usage files first and the
  library last. Removed: the manifest, `manifest.previous.json`, the hash-named catalog and detail shards, and the retention of a previous
  generation. The reader keeps the parsed library while the file's modification time and size are unchanged (at most five minutes).
  Publishing sends all usage files and then the library on every run.
- Only the configured component folder is read: the scan walks `/apps/<project>/components` and asks `ComponentManager#getComponent` for each
  `cq:Component` node, so the instance's whole component list is never loaded; the console's project list reads the folders of `/apps`
  the same way.
- A component with no `componentGroup` is shown under "Others" (it was left out). `.hidden` is still always left out.
- SDK gaps closed (found with Adobe's AEMaaCS skills): the replicate permission is asked of `Replicator#checkPermission`, publishing and
  unpublishing use bulk `replicate` calls of at most 100 paths with the status read through `Replicator#getReplicationStatus`, "where
  used" reads page status in one `ReplicationStatusProvider#getBatchReplicationStatus` call per component (page by page where the
  platform has no such service), the JCR `Binary` is disposed after a DAM write, a run says "queued for publishing" (delivery is not
  confirmed), and Mockito is 5.14.2. A bug found by the new tests is fixed: unpublishing sent the manifest twice.
- The library page now extends the Core Components page (`page/v3`) like the AEM project archetype, with container, title, text and image
  proxies in the group "DEPT Addons", the page policy mapped on the policies `jcr:content`, and `/conf/dept-addons` created by RepoInit.
- Use the SDK instead of custom code (owner request, checked against `aem-sdk-api` and the 6.5 `uber-jar`): components come from
  `ComponentManager`/`Component`, pages from `Page`/`PageManager`/`ReplicationStatus`, "where used" is an index-backed JCR-SQL2
  query (new Oak index `dept.componentUsage-custom-1`), snapshot files are read through `Asset`, hashes through commons-codec, run
  history is the Sling job history, project discovery uses `ComponentManager`. Removed: the repository abstraction (`RepoNode`,
  `Repo`, `SlingRepo`), the page walker and usage aggregator, the run store under `/var/dept-addons`, `BuildInfo` and the
  `src/main/resources` folder (the version now comes from OSGi). Tests now run on the wcm.io AEM Mocks. Added
  `.cloudmanager/java-version`.
- The console is now a standard Granite form: a multifield of projects (each picked from the custom apps read from `/apps`) with
  multi-select path pickers for pages, assets and configuration that read this instance's repository; empty means the naming
  convention. The hand-built form and the `.projects.json` endpoint are gone. `.hidden` components are always left out.
- Custom code replaced by libraries: JSON through Gson (was a hand-written writer and parser), cron handling through Quartz's own
  `CronExpression` unpacked into the bundle (was a hand-written evaluator). See `docs/COMPONENT-INVENTORY-PLAN.md` 10d.
- The bundle is compiled against the oldest supported API (Cloud Service 2025.4, AEM 6.5.0) with explicit `Import-Package`
  ranges for platform packages; the console servlet uses plain `sling.servlet.*` properties because
  `@SlingServletResourceTypes` is not in the AEM 6.5 or 6.6 API jars.
- The product is named **DEPT Addons**. Its first add-on is **Component Inventory** (the component library micro-site);
  **Content Analysis** (Pages, Templates, Experience Fragments) is parked. Maven groupId and Java package are now
  `com.dept.addons`; the parked request model moved to `com.dept.addons.core.contentanalysis`.

### Added
- Console section "Components shown": hide helper components (container, layout grid, parsys, page; on by default), hide more by folder
  name, path or super type, and the existing group list moved there.
- Console section "Sections of the component page": Business, Authors and Tech can each be switched off for the whole library (the data of a
  switched-off section is left out of the page), and visitors can narrow the view with `?sections=business`, `?sections=authors,tech`
  (applied in the browser, so every variant is the same cacheable page; the request is kept in links).
- The component library page (micro-site): the `library` component and `LibraryModel` embed the snapshot as JSON in the page, and the
  `dept-addons.site` client library (the extension's script and styles ported with neutral tokens and a dark-mode block) draws the
  listing and detail views from it: fuzzy search, filter pills, favourites, sort, quality metrics, stale banner, carousel and
  lightbox, deprecation banner, relationships, inheritance chain, HTL and Content XML snippets, "where used" modal and keyboard
  shortcuts. README text and images are read from the DAM folder of each component; Author shows a "Not published" badge. Publish
  sends `Cache-Control: max-age` (default 25 hours, `DEPT_LIBRARY_MAX_AGE_SECONDS`). The library is fixed in the page template.
  Duplicate detection and Sling Model detection are not part of it. See `docs/COMPONENT-INVENTORY-PLAN.md` 10f.
- The refresh job (`RefreshJob`, Author only, queue `dept-addons`, stoppable): scans the selected projects, walks the pages once
  for "where used", writes the snapshot to `/content/dam/dept-addons/component-library` (data files first, manifest last, the
  previous generation kept), creates the library page once, and publishes or unpublishes through the replication API. A stopped,
  timed-out or failed run keeps the previous snapshot. Run records (last 20) are kept under `/var/dept-addons`.
- Console: Run now, Stop, live status and the last runs with per-project results; saving reschedules the refresh (Sling scheduled
  job) and starts publishing or unpublishing when that switch changes; the caller needs the replicate privilege to change it.
- AEM project structure restored from the verified Phase 0 probe and renamed: `ui.apps.structure`, `ui.apps`, `ui.config`,
  `ui.content` (new) and `all`; `docs/BUILD-AND-INSTALL.md`. `mvn clean verify` builds everything, validates the packages and
  runs Cloud Manager's analyser (Cloud Service repository only).
- Tools > DEPT Addons > Component Library Setup: the console page, its client library and the API servlet (settings, project
  discovery, schedule preview, save with optimistic locking and the caller's own permissions); settings are stored under
  `/conf/dept-addons/component-inventory/settings`. Author only.
- Page component and editable template skeleton for the library page, with a page policy for the project's own client libraries.
- RepoInit and configuration: service user `dept-addons-inventory-service`, group `dept-addons-administrators`, job queue
  `dept-addons`, library root `/content/dept-addons` (all tiers, with `cq:conf`).
- Component scanner ported from the extension's live-repository code (discovery, structural and hidden filters, dialog and
  inherited dialog, governance fields, quality score, DAM README and thumbnail lookup by path).
- Component Inventory, pure logic with tests (no AEM needed): `inventory.cron` (a Quartz cron evaluator that gives the
  Setup console its "next three runs" and enforces a one-hour minimum interval; checked against Quartz itself on 25,000
  generated expressions in UTC and 12,000 in three daylight-saving zones), `inventory.settings` (settings model, path
  allow-list, validator) and `inventory.snapshot` (canonical JSON, redaction of internal paths, and the builder that
  writes the manifest, hash-named catalog, detail shards and per-project usage files).
- `inventory.scan`: the throttled, cancellable, time-boxed page walker; `RunBudget` (stop, time and node limits, pauses
  between batches); the "where used" aggregator with a page cap; overlapping roots walked once. Runs on a small
  repository abstraction, so it is tested without AEM.
- Build skeleton: parent and `core` modules, Java 8 bytecode, compiled against the oldest supported API of the platform.
- `RunModes`: the Author-only guard shared by every add-on.
- `ManifestCompatibilityTest`: fails the build if the bundle would need a DS runtime above 1.3, Java above 8 or a
  `jakarta` package, which an AEM 6.5 runtime cannot satisfy.
- `AuditRequest` and `AnalysisType` (parked with Content Analysis): the validated description of an analysis run.
- Runtime proof on AEM as a Cloud Service (SDK) and on AEM 6.5 LTS: see `docs/PHASE0-AEMAACS.md` and
  `docs/PHASE0-AEMLTS.md`.
- Tooling: `tools/verify.sh`, `tools/check-parity.sh`, `tools/publish-artifacts.sh`; CI and release workflows.
