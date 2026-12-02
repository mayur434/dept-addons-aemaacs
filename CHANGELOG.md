# Changelog

All notable changes to this repository's product. Format: [Keep a Changelog](https://keepachangelog.com). This file is
per repository and is published next to every release.

Nothing has been released yet. The section below describes what the first release holds. The steps that led there are in
the Git history.

## [Unreleased]

### Added: Component Library

- A setup console on Author (**Tools > DEPT Addons > Component Library Setup**) with the tabs Page, Projects, Components,
  Detail page, Refresh & publish and Manual. Settings are checked while they are typed.
- A refresh that reads the components in `/apps/<project>/components` of the chosen projects and counts the pages that use
  them. It runs by hand (once every 3 hours, with **Refresh when available** while locked) or on a schedule, and can
  publish the result.
- A library page with search, categories, sorting and favourites, and a page for each component with its overview,
  authoring options, template settings, technical details, README and pictures.
- Two looks for the library page (DEPT and Client), an editable top and footer, and **Update template** for existing
  installs.

### Added: Component Audit

- A console on Author (**Tools > DEPT Addons > Component Audit**) with the tabs Run audit, Reports and Settings, for audit
  administrators, developers and business readers, with a link to the documentation.
- One full audit per run of 1 to 4 projects: components, where they are used, templates, pages, Experience Fragments,
  duplicates and references to things that do not exist. It only reads code and content.
- One Excel workbook per run (Overview, Metrics, Sites, Components, Component usage, Pages, Templates, Experience
  Fragments, Duplicates, Issues) and the results on screen, with health scores.
- Run now or schedule once. Outside production, repeating audits set up in configuration. One Inbox notification per run, to
  the person who started it, or to whom a repeating audit names. An optional email with a summary and no attachment.
- Run limit: 1 run in 3 days on production (run mode `prod`), 10 runs in 24 hours on every other Author.
- Protection for the server: the audit is off after installation, runs in background jobs at a limited speed, pauses while
  the server is busy, limits the size and number of runs, and pauses all audits after two failed runs in a row.
- Under Folders, optional lists of folders to leave out and of folders of generated pages, of which the first 5 pages are
  read. For a site too large for one run. Also in repeating audits (`leaveOutFolders`, `sampleFolders`).
- The search results one run may read can be set per environment (`maxSearchResults`, 100,000 to 2,000,000; default
  1,000,000). A run that is too large says how large it is and which folders hold most.
- A run of the same folders as an earlier run reads only the pages that changed and takes the rest from the earlier run
  (`fullReadEveryDays`, default 7; 0 reads everything every time). The index's numbers check that nothing changed
  unseen, and the result is the one a full read gives. The results say how many pages were read again.
- Health scores follow how far a measure is beyond its limit (red 0 to 49, amber 50 to 79, green 100), so one red measure no
  longer sets its area to 0. The workbook shows the points of each measure. Duplicates lead with the components that have a
  copy; the pairs are shown beside them.
- Settings shows whether this Author runs as production (run mode `prod`).
- Its own search index, `dept.componentAudit-custom-1`.

### Fixed

- The release script finds the content package: its file name now carries the platform, like the bundle's.
- The publishing warning in the Component Library Setup console keeps its box over several lines.
- The repository can be cloned and built on Windows.
- The package installs on an instance that has no Tools menu folders under `/apps` yet, or has them as `nt:folder`.

### Platforms

- AEM as a Cloud Service and AEM 6.5 LTS, checked on local instances. Classic AEM 6.5 builds and has never been run.

### Not yet checked

- A Cloud Service environment and a Cloud Manager pipeline.
- The effect of an audit run on Author response times.
- Email through a real mail server.
