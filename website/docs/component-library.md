---
slug: /component-library
title: Component Library
sidebar_label: Overview
---

# Component Library

The Component Library shows a project's AEM components on one web page, so business users, designers, authors and
developers can see what exists and how to use it. An administrator sets it up in a console. No code is needed.

In the code the add-on is called **Component Inventory**. It is part of **DEPT Addons**, together with
[Component Audit](component-audit/overview.md).

## What you get

| Part | Where |
| --- | --- |
| Setup console | **Tools > DEPT Addons > Component Library Setup** (Author only) |
| Library page | `/content/dept-addons/component-library` |
| A page per component | Overview, authoring options, template settings, technical details, README and pictures |
| Refresh | By hand or on a schedule, with optional publishing |

## How it works

1. You pick one or more projects in the console.
2. A refresh on Author reads the components in `/apps/<project>/components` and counts the pages that use them.
3. The result is saved as JSON files in Assets.
4. The library page shows those files. If publishing is on, they are also sent to Publish.

Publish does no scanning, running jobs or queries. It only renders the page.

## Platforms

| Platform | Repository | State |
| --- | --- | --- |
| AEM as a Cloud Service | `dept-addons-aemaacs` | Checked on the local SDK. Not yet on a real Cloud Service environment. |
| AEM 6.5 LTS | `dept-addons-aemams` | Checked on a local Author and Publish. |
| AEM 6.5 (non-LTS) and AMS | `dept-addons-aemams` | Built for it, **never run there**. |

See [What has been checked](validation.md) before you promise anything to a project.

The version is `0.1.0-SNAPSHOT`: it has not been released yet.
