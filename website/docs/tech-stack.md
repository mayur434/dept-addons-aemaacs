---
title: Tech stack
---

# Tech stack

What Component Library is built with. For how the parts work together, see [Architecture](architecture.md). For what
differs between the platforms, see [AEMaaCS and AEMams](platforms.md).

## At a glance

```mermaid
flowchart LR
  subgraph UI["Browser"]
    C["Setup console<br/>Granite UI (Coral 3) and JavaScript"]
    P["Library page<br/>JavaScript and CSS client libraries"]
  end
  subgraph AEM["AEM"]
    S["Sling servlets<br/>console API"]
    J["Sling Jobs<br/>refresh and schedule"]
    M["Sling Model and HTL<br/>library component"]
  end
  subgraph R["Repository"]
    A["Components in /apps"]
    D["library.json in Assets"]
    I["Oak index"]
  end
  C --> S --> J
  J --> A
  J --> I
  J --> D
  M --> D
  P --> M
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
| Services | OSGi Declarative Services |
| Console API | Sling servlets bound to a resource type |
| Page | HTL, a Sling Model (`LibraryModel`) and an editable template |
| Page component | Extends Core Components `page/v3`, with proxies for container, title, text and image |
| Background work | Sling Jobs on the ordered queue `dept-addons`, with a scheduled job for the timetable |
| Components | The WCM `ComponentManager` and `Component` APIs |
| Where used | One JCR-SQL2 query backed by the Oak Lucene index `dept.componentUsage-custom-1` |
| Publishing | The `Replicator` and replication status APIs |
| Files | Assets (DAM) API for `library.json`, README files and pictures |
| Caching | A filter on Publish that sets how long the page may be cached |
| Access | A service user and a group, created by repository initialisation |

## Libraries

| Library | Version | Used for | How it ships |
| --- | --- | --- | --- |
| Gson | Provided by AEM | Reading and writing JSON | Not shipped |
| Quartz `CronExpression` | 2.3.2 | Checking and previewing schedules | Only its cron expression classes are unpacked into the bundle |
| CommonMark | 0.21.0 | The console's Manual tab and Markdown | Unpacked into the bundle |
| Apache Commons Codec and IO | Provided by AEM | Hashes and streams | Not shipped |

No other runtime library is added to AEM.

## Browser side

| Concern | What is used |
| --- | --- |
| Console | Granite UI form and Coral 3 widgets, with a small script for live checks |
| Library page | Plain JavaScript and CSS client libraries. No framework and no build step. |
| Brands | CSS tokens (`--dept-lib-*`), switched by a page property |
| Data | Embedded in the page by the Sling Model, so no extra request or Dispatcher rule is needed |

## Quality

| Tool | Version | Checks |
| --- | --- | --- |
| JUnit | 5.10.5 | Unit tests |
| Mockito | 5.14.2 | Test doubles |
| wcm.io AEM Mocks | 5.5.4 | AEM and Sling behaviour in tests |
| Sling Mock Oak | 4.0.0 | A real repository in tests |
| ArchUnit | 1.3.0 | An add-on never depends on another add-on |
| GitHub Actions | | Build, test, parity and documentation |

## Documentation

This site is [Docusaurus](https://docusaurus.io) 3.10.2, kept in `website/` of both repositories.
