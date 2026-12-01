---
title: Tech stack
---

# Tech stack

What Component Audit is built with. For how the parts work together, see [Architecture](architecture.md). For what differs
between the platforms, see [AEMaaCS and AEMams](../platforms.md).

## At a glance

```mermaid
flowchart LR
  subgraph UI["Browser"]
    C["Console<br/>Granite UI (Coral 3) and JavaScript"]
  end
  subgraph AEM["AEM Author"]
    S["Sling servlet<br/>console API"]
    Q["Ordered Sling Job queue<br/>one job for each stage"]
    N["Inbox, workflow and mail"]
  end
  subgraph R["Repository"]
    I["Oak indexes"]
    V["Run records, result files<br/>and workbook in /var"]
  end
  C --> S --> Q
  Q --> I
  Q --> V
  Q --> N
  S --> V
```

## Language and build

| Item | Version |
| --- | --- |
| Java bytecode | 8, because AEM 6.5 may run on Java 8 |
| JDK to build | 11 or newer. CI uses 17. Cloud Manager is set to 21. |
| Maven | 3.8 or newer |
| OSGi bundle | `bnd-maven-plugin` 6.4.0 |
| Content packages | `filevault-package-maven-plugin` 1.3.6 |
| Cloud Manager checks | `aemanalyser-maven-plugin` 1.6.6 (AEMaaCS build) |

## Server side

| Concern | What is used |
| --- | --- |
| Services | OSGi Declarative Services. Every audit component needs a configuration, which exists on Author only. |
| Console API | A Sling servlet bound to a resource type |
| Background work | Sling Jobs on an ordered, single, lowest-priority queue |
| Schedules | Sling scheduled jobs: once, daily clean-up and repeating audits |
| One run at a time | A gate node changed in one save, so two Author instances cannot both start |
| Reading content | JCR-SQL2 queries that each name an index and never walk the tree |
| Search index | Oak Lucene index `dept.componentAudit-custom-1`, with facets, used only when a query asks for it |
| AEM APIs | WCM pages and templates, Live Relationship Manager |
| Storage | Run records, compressed JSON files and the workbook under `/var/dept-addons/audit` |
| Notifications | Granite Task Manager (Inbox), AEM workflow, Day CQ Mail Service |
| Access | A service user, three groups and access rules, created by repository initialisation |

## Libraries

| Library | Version | Used for | How it ships |
| --- | --- | --- | --- |
| Apache POI | The instance's (3.17 on AEM 6.5.0, 5.x on newer releases) | The Excel workbook, written row by row | Not shipped |
| Gson | Provided by AEM | The run's JSON files and the console API | Not shipped |
| Apache Commons Email | Provided by AEM | The summary email | Not shipped |

The audit adds no runtime library to AEM.

## Browser side

| Concern | What is used |
| --- | --- |
| Console | Granite UI page with Coral 3 widgets and AEM's own path fields and dialogs |
| Script | Plain JavaScript client library. No framework and no build step. |
| Checks | The server validates while you type, and again when you start or save |

## Safety by design

| Guard | How |
| --- | --- |
| Nothing on Publish | Components need an Author configuration. A build test enforces it. |
| Off after installation | One switch, off until an environment turns it on |
| Gentle on the server | A reading speed limit, pauses for a busy server, size limits and a run limit |
| No publishing | A build test fails if the code can replicate content or add a request filter |
| Spreadsheet safety | Cell text is protected so content cannot become a formula |

## Quality

| Tool | Version | Checks |
| --- | --- | --- |
| JUnit | 5.10.5 | Unit tests and build guards |
| Mockito | 5.14.2 | Test doubles |
| wcm.io AEM Mocks | 5.5.4 | AEM and Sling behaviour in tests |
| Sling Mock Oak | 4.0.0 | A real repository in tests, for the run gate |
| ArchUnit | 1.3.0 | An add-on never depends on another add-on |
| GitHub Actions | | Build, test, parity and documentation |
