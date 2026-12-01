---
slug: /component-audit
title: Component Audit
sidebar_label: Overview
---

# Component Audit

Component Audit shows how the components, templates and Experience Fragments of your AEM projects are used. It runs in
the background on Author and writes one Excel report for each run. It only reads your code and content. It never changes
them.

It is part of **DEPT Addons**.

## What you get

| Part | Where |
| --- | --- |
| Console | **Tools > DEPT Addons > Component Audit** (Author only) |
| Excel report | One workbook for each run, downloaded from the console |
| Results on screen | Health scores, what needs attention, key numbers and sites |
| Notification | One AEM Inbox item to the person who started the run |
| Email (optional) | A summary in the message, without any attachment |

The add-on is **off after installation**. Each environment is switched on separately.
See [Install and switch on](install.md).

## What a run covers

Every run makes **one full report**. There is no choice of questions and there are no filters.

| Subject | Examples of what you learn |
| --- | --- |
| Components | Type, dialog, quality score, cloud readiness |
| Usage | Where each component is used, which are unused, which content points to missing components |
| Templates | Status, pages for each template, unused and static templates |
| Experience Fragments | Where each is included and which are unused |
| Duplicates | Identical and similar components, and the copy to keep |

You choose 1 to 4 projects, check their folders, and run now or schedule once.

## How it works

1. An audit administrator starts or schedules a run.
2. Author reads the selected projects in small background steps, at a limited speed.
3. It stores the result and writes the Excel workbook.
4. The starter gets an Inbox notification.

Nothing of the audit works on Publish.

## Who can do what

| Group | Can |
| --- | --- |
| `dept-addons-audit-admins` | Run, schedule, stop and delete audits, change settings, read results, download reports |
| `dept-addons-audit-tech` (developers) | Read results and download reports |
| `dept-addons-audit-business` (business readers) | Read results on screen |

See [Permissions](administration.md#groups-and-permissions).

## Platforms

| Platform | State |
| --- | --- |
| AEM as a Cloud Service | Checked on local instances. Not yet on a client's Cloud Service environment. |
| AEM 6.5 LTS | Supported. Checked on local instances. |
| AEM 6.5 (non-LTS) | **Never run there.** |

See [What has been checked](validation.md) before you promise anything to a project.
