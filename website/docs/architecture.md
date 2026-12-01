---
title: Architecture
---

# Architecture

The modules hold both add-ons. This page describes the Component Library. See also
[Component Audit architecture](component-audit/architecture.md).

## Modules

| Module | Holds |
| --- | --- |
| `core` | Java bundle: settings, scan, snapshot, schedule check, console API, page model |
| `ui.apps.structure` | Repository roots the code packages deploy into |
| `ui.apps` | `/apps/dept-addons`: Tools tile, console, client libraries, page component, the Oak index |
| `ui.config` | OSGi configuration, repository initialisation, service user mapping, job queue, logging |
| `ui.content` | `/conf/dept-addons`: editable template and policies, merged on install |
| `all` | The one package a project deploys |

## Java packages

Under `com.dept.addons.core`:

| Package | Holds |
| --- | --- |
| `inventory.console` | Console API and the waiting refresh |
| `inventory.settings` | Settings and their rules |
| `inventory.refresh` | Refresh job, schedule, storing and publishing the result |
| `inventory.scan` | Reading components and page usage |
| `inventory.snapshot` | The library file format |
| `inventory.site`, `inventory.models` | What the library page reads |
| `inventory.template` | Update template |
| `common.*` | Code an add-on may share: components, platform, repository, run limits, utilities, validation |

`ArchitectureTest` fails the build if an add-on imports another add-on.

## Data flow

```text
Console (Author) -> settings -> Refresh job (Author)
   reads /apps/<project>/components and finds pages with one indexed query
   writes usage-<project>.json, then library.json, to Assets
   (publishing on) replicates the files and the page
Library page (Author and Publish)
   Sling Model reads library.json and puts the data into the page
   Browser script draws cards and detail views
```

There is one library. Each run overwrites the files. The usage files are written and published before `library.json`.
The format version is 1.2.

## The index

Finding the pages that use a component is a JCR-SQL2 query on `sling:resourceType` under `/content`, backed by
`dept.componentUsage-custom-1`. There is no fallback that walks the tree. Never edit a deployed index definition: add a new
version and remove the old one in a later release. Cloud Service also deploys custom indexes to Publish.

## Console API

Bound to the resource type `dept-addons/consoles/api`, Author only, at `/apps/dept-addons/consoles/api.<selector>.json`.

| Method | Selector | Does |
| --- | --- | --- |
| GET | `settings` | Saved settings and their problems |
| GET | `status` | Running job, last runs, whether Refresh now is allowed |
| GET | `schedule`, `resolve`, `template`, `manual` | Schedule check, project folders, template state, manual |
| POST | `validate`, `save` | Check or save settings |
| POST | `run`, `stop` | Start or stop a refresh. A second manual refresh too soon is `429` with `Retry-After`. |
| POST | `defer`, `defer-cancel` | Ask for, or cancel, a waiting refresh |
| POST | `update-template` | Update the page template |

Writes need the usual CSRF token and run as the signed-in person.
