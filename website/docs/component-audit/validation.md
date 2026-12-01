---
title: What has been checked
---

# What has been checked

Last run: **30 November and 1 December 2026**, on local instances only.

## Tests

The Cloud Service build passes with **826 unit tests**. The count covers the whole build.

## Correctness of the counts

| Check | Result |
| --- | --- |
| Invented test project, AEM as a Cloud Service and 6.5 LTS | Counts equal those of the retired reference tool |
| A real content set of 1,360 pages and 314 components | The workbook agreed row by row with the stored result and with the reference tool |

These differences from the reference tool are expected:

- Only `cq:Page` nodes are counted as pages.
- A component's own edit configuration counts as a change, so such a proxy is customised.
- A template used only by Experience Fragment variations is not unused.

A run of the size of the real content set took about **70 seconds** on a local instance. This says nothing about another
server.

## Behaviour

| Check | Where |
| --- | --- |
| Browser checks as administrator | Both platforms |
| Browser checks as developer, as business reader, and switched off | AEM 6.5 LTS |
| Stop a run, switch off during a run, restart the bundle during a run | Local instances |
| Schedule and cancel | Local instances |
| Run limit | Local instances |
| 10 runs in 24 hours on an Author without the run mode `prod` | Cloud SDK and 6.5 LTS Authors |
| Repeating audit: starts by its timetable, one notification, a second start within the hour skipped, removal, wrong settings | 6.5 LTS Author |
| Pause and resume | Local instances |
| Retention | Local instances |
| Email delivery and email failure | Local test mail server |
| Access for each group, for an ordinary author and for a visitor | Local instances |
| Nothing registered, stored or readable on Publish | Local Publish instances |

## Not proven

- A load test of the server: the effect of a run on Author response times is not measured
- A client's Cloud Service environment
- A repeating audit on an AEM as a Cloud Service instance
- That production refuses repeating audits and keeps its limit, on a running production Author (covered by unit tests only)
- A real mail server
- Classic AEM 6.5 (not LTS)
- Saving the Component Library settings after the shared storage code moved
- Removing the add-ons

Open points are tracked in the repository backlog, `docs/BACKLOG.md`. The live checks are not part of the Maven build.
