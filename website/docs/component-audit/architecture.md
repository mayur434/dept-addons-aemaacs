---
title: Architecture
---

# Architecture

Both add-ons share the modules described in [the library's architecture](../architecture.md#modules). The audit's Java
code is under `com.dept.addons.core.audit` and uses only the `common` packages. A build test fails if an add-on imports
another add-on.

## Java packages

| Package under `audit` | Holds |
| --- | --- |
| (root) | Request rules and limits, switch, run limit, gate, pause, schedule rules, stages |
| `web` | Console API, access, validation, folder suggestions |
| `job` | Sling jobs for the stages, the clean-up and repeating audits |
| `run` | Run records and files, moving between stages, retention |
| `query` | Every repository query, each with a named index |
| `component` | Reading components, classification, duplicates |
| `content` | Reading pages, usage, templates and fragments; speed limit; checkpoints |
| `analyse`, `result` | Drawing conclusions and the stored result |
| `summary` | Measures, ratings, scores, site table |
| `report` | Excel workbook and CSV fallback |
| `settings` | Console settings and their rules |
| `mail`, `notify` | Email workflow step, Inbox notifications, pause alert |

## Data flow

```mermaid
flowchart TD
  S["Console or repeating audit: validate, store the run, queue it"] --> P["<b>prepare</b>: checks, indexes, run lock and limit, copy of the settings"]
  P --> C["<b>components</b>: reads the projects' components in /apps"]
  C --> U["<b>usage</b>: indexed queries, then pages, templates and policies"]
  U --> T["<b>templates</b>: what usage has not already read"]
  T --> F["<b>fragments</b>: Experience Fragments and the places that include them"]
  F --> A["<b>analyse</b>: reads only the stage files, writes the result"]
  A --> R["<b>report</b>: summary and Excel workbook"]
  R --> Z["<b>finalise</b>: success, notification, email"]
```

All content questions are answered from the stage files. The analyse and report steps do not read pages again.

## Jobs

- Each stage is its own Sling job with the topic `dept/addons/audit/<stage>`.
- The queue `dept-addons-audit` is ordered and runs at the lowest priority. The clean-up uses the same queue, so it never
  overlaps a stage.
- Long stages save checkpoints. A repeated job continues where the earlier one stopped.
- A job that fails is tried up to 3 more times. A deployment or restart interrupts a stage, which then runs again.
- A stop request or a switch-off is noticed while a stage works.
- One **gate** node holds the run lock, the counted starts and the pause. They are changed in one save, so two requests
  cannot start two runs.
- A scheduled run is a scheduled Sling job. A repeating audit is a Sling job on a cron schedule that creates an ordinary run;
  that run passes the same checks as any other.

A run that does not succeed keeps no results. A successful run removes its stage files.

## Queries and the index

| Query | Index | Used by |
| --- | --- | --- |
| Pages below a folder | AEM's `cqPageLucene` | Checks and reading pages |
| Resource types below a folder, with counts | `dept.componentAudit-custom-1` | Usage, fragments |
| Nodes of one resource type | `dept.componentAudit-custom-1` | Usage, fragments |
| Pages of one template | `dept.componentAudit-custom-1` | Templates |
| Places that include a fragment | `dept.componentAudit-custom-1` | Fragments |

- Queries are JCR-SQL2 with `OPTION(TRAVERSAL FAIL)`. They never walk the tree instead of using an index.
- Before a run starts, the query plans are checked.
- A result larger than 20,000 rows is read folder by folder, to stay below the platform's read limit for one query.
- The audit's index covers `/content` without `/content/dam`. It is asynchronous, has no full text, and is used only by
  queries that name its tag, so it does not change the plan of any other query.
- Never edit a deployed index definition. Add a new version and remove the old one in a later release.

Templates, policies and components are read directly.

## Storage

Each run has a folder `/var/dept-addons/audit/runs/<run id>` with its record, a frozen copy of the settings, compressed
JSON files and the workbook. Console settings are in `/conf/dept-addons/component-audit/settings`. Saving uses a version,
so two people cannot overwrite each other. See [Repository paths](administration.md#repository-paths).

Reports are downloaded straight from the repository. Access rules decide who can read them.

## Console API

Bound to the resource type `dept-addons/audit/api`, Author only, at
`/apps/dept-addons/consoles/audit-api.<selector>.json`.

| Method | Selector | Who | Does |
| --- | --- | --- | --- |
| GET | `context` | All three groups | Roles and time zone |
| GET | `runs`, `run` | All three groups | List of runs, one run |
| GET | `projects` | Administrators | Projects that can be chosen |
| GET | `settings` | Administrators | Settings and environment facts |
| POST | `validate`, `start` | Administrators | Check or start a run |
| POST | `stop`, `delete`, `resume` | Administrators | Stop or cancel, delete, resume |
| POST | `check`, `save` | Administrators | Check or save settings |

Writes need the usual CSRF token. While the audit is switched off, `GET` answers say so and `POST` answers `503`.
Settings are saved with the signed-in person's rights. Runs are stored and processed by the service user. Folder checks
use the caller's rights, so nobody learns about folders they cannot read.

## Publish

The package is also installed on Publish, so code, the index definition and the workflow models arrive there. The audit's
components need an Author configuration, so none of them starts on Publish. Its groups, service user, folders and access
rules are created on Author only. Verified: nothing of the audit is registered, stored or readable on Publish.

## Folders that are left out or read as a sample

Both lists are part of the stored request, and are checked again when it is read back. A search of a folder that has a
left-out folder inside it is never made as one search: it is split along the way and the left-out folder is skipped, also
when counting the resource types of a folder from the facets. A sampled folder is left out of those searches in the same
way. Its pages are counted once, with the page list of the audit index, and the first 5 by path are kept with the run. Each
of them is then searched on its own, as its own root, like any other folder. A sampled page that has pages below it is
searched only below its own `jcr:content`. Nothing is multiplied, so a count is never larger than what was read. The folders
and the sample are saved with the run's checkpoint, so a repeated stage uses the same ones.

## Speed and memory protection

- Reading is limited to a set number of reads per second.
- Reading pauses while load or long-lived heap memory is high. The analyse and report steps wait for memory too.
- A run fails as too large if pauses do not free memory, and when it holds more than 500,000 pairs of page and component
  type. In a measurement during development, a run at that limit held about 120 MB.
- Component, folder, page, search result and time limits stop a run early. See [Limits](limits.md).
- The workbook is written row by row to a temporary file.
- Cell text is protected so that content cannot become a spreadsheet formula.

## Platforms

The code is the same on both platforms. What differs is on one page: [AEMaaCS and AEMams](../platforms.md).
