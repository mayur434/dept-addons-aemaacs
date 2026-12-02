---
title: AEMaaCS and AEMams
---

# AEMaaCS and AEMams

Each platform has its own repository. **Take the one for your AEM; you do not need the other.** This documentation covers
both, and this page holds the technical differences. Every other page applies to both, unless it says otherwise.

**AEMaaCS** is AEM as a Cloud Service. **AEMams** stands for AEM 6.5 and 6.5 LTS, on Adobe Managed Services or on premise.

## Your repository

| Your AEM | Clone this repository |
| --- | --- |
| **AEM as a Cloud Service** (AEMaaCS) | `git clone https://github.com/mayur434/dept-addons-aemaacs.git` |
| **AEM 6.5 or 6.5 LTS** (AEMams) | `git clone https://github.com/mayur434/dept-addons-aemams.git` |

## The same on both

Both give you the same add-ons: Java code, consoles, client libraries, content, search index definitions and tests. The
repositories are independent, so a change made in one does not reach the other by itself. See
[Contributing](contributing.md#a-change-both-platforms-need).

## Build

| | AEMaaCS | AEMams |
| --- | --- | --- |
| Compiled against | `aem-sdk-api` 2025.5 | `uber-jar` 6.5.0, the oldest supported |
| Also compiled against by `tools/verify.sh --matrix` | SDK API 2025.8, 2025.12 and 2026.10 | 6.5.12, 6.5.21, 6.5.25, 6.6.0 and 6.6.3 |
| Cloud Manager analyser in the build | Runs | Skipped |
| Bundle file name | `dept-addons.core-aemaacs-<version>.jar` | `dept-addons.core-aemams-<version>.jar` |
| Package file name | `dept-addons.all-aemaacs-<version>.zip` | `dept-addons.all-aemams-<version>.zip` |

## Install and deploy

| | AEMaaCS | AEMams |
| --- | --- | --- |
| How the package arrives | A Cloud Manager pipeline | Package Manager, Maven, or your own pipeline |
| Needed first | Nothing more | Core Components, for the library page |
| Search indexes | Deployed by the pipeline and kept up to date on Author and Publish | Built on the instance after installation. Wait until they are ready. |
| OSGi settings | In code. Cloud Manager variables can fill some of them. | In code, plain values, no environment variables. A change made in the web console can be replaced by the next deployment. |

## Environments

| | AEMaaCS | AEMams |
| --- | --- | --- |
| Run modes | Set by the platform (`prod`, `stage`, `dev`, `rde`; `sdk` locally) | You set them |
| Production | Marked automatically | **Set the run mode `prod` on every production Author** |
| Switch Component Audit on | Cloud Manager variable `DEPT_ADDONS_AUDIT_ENABLED` | The OSGi setting `AuditStatus` `enabled` |
| Time zone of the allowed hours | Cloud Manager variable `DEPT_ADDONS_AUDIT_TIMEZONE` | The OSGi setting `AuditScheduleRules` `timeZone` |
| Time zone of a repeating audit's timetable | UTC | The server's time zone |

An Author without the run mode `prod` is treated as **non-production**: 10 audit runs in 24 hours, scheduled starts at any
time, and repeating audits allowed. On AEMams, add `prod` to the run modes of a production Author (for example
`-Dsling.run.modes=author,prod`) and restart it.

## Component Audit permissions

Each build packages only its platform's repository initialisation,
`RepositoryInitializer~dept-addons-audit-author-<flavour>`.

| | AEMaaCS | AEMams |
| --- | --- | --- |
| Service user lives under | `system/cq:services/dept-addons` | `system/dept-addons` |
| Its access rules | Principal-based, on the service user | Ordinary access rules on the paths |
| `/content/dam` | Not separately denied; the audit reads no assets | Denied |
| Also created | Nothing more | `/var/workflow/models` and `/var/workflow/instances`, so that rules can be set on them |

## Component Audit report

Excel is written with the Apache POI library of the instance. AEM 6.5.0 ships an older version (3.17) than newer releases;
one writer works with both. Where no workbook can be made, the report is a ZIP of CSV files.

## What has been checked

| Platform | State |
| --- | --- |
| AEMaaCS | Local SDK Author and Publish. **Not yet** a Cloud Service environment or a Cloud Manager pipeline. |
| AEM 6.5 LTS | Local Author and Publish |
| AEM 6.5 (not LTS) and Managed Services | Built and tested against their APIs. **Never run there.** |
