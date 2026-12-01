---
slug: /component-library
title: Component Library
sidebar_label: Overview
---

# Component Library

One web page that shows every AEM component of your projects, so business users, designers, authors and developers can see
what exists and how to use it. An administrator sets it up in a console. No code is needed.

![The library page: a card for each component, with search, categories and usage](/img/library/page.png)

## What you get

| Part | What it does | Where |
| --- | --- | --- |
| Setup console | Choose projects, what to show, and when to refresh | **Tools > DEPT Addons > Component Library Setup** (Author only) |
| Library page | Search, categories, sorting and favourites | `/content/dept-addons/component-library` |
| A page per component | Overview, authoring options, template settings, technical details, README and pictures | Opens from a card |
| Refresh | Rebuilds the library, by hand or on a schedule, with optional publishing | In the console |

## Who it helps

| You are | You find |
| --- | --- |
| Business user or designer | What a component is for, example pictures, and the pages that use it |
| Author | Every dialog option with its default, limits, choices and tooltip |
| Developer | Resource type, inheritance chain, where each part is defined, and code to copy |

## How it works

```mermaid
flowchart LR
  A["Setup console<br/>Author"] -->|settings| B["Refresh job<br/>Author"]
  C["/apps components"] --> B
  D["Pages that use them<br/>search index"] --> B
  B --> E["Library files<br/>in Assets"]
  E --> F["Library page<br/>Author"]
  E -.->|publishing on| G["Library page<br/>Publish"]
```

1. You pick one or more projects in the console.
2. A refresh on Author reads the components in `/apps/<project>/components` and counts the pages that use them.
3. The result is saved as JSON files in Assets.
4. The library page shows those files. If publishing is on, they are also sent to Publish.

Publish does no scanning, running jobs or queries. It only renders the page.

## Next steps

| Step | Page |
| --- | --- |
| 1. Install the package | [Install](install.md) |
| 2. Build your first library | [Quick start](quick-start.md) |
| 3. Add README files and pictures | [Document components](document-components.md) |
| 4. Make the page yours and publish it | [Library page](library-page.md), [Refresh and publish](refresh-and-publish.md) |

:::info[Platforms and status]

Checked on a local AEM as a Cloud Service SDK and on AEM 6.5 LTS. See [What has been checked](validation.md) before you
promise anything to a project, and [AEMaaCS and AEMams](platforms.md) for the technical differences. The version is
`0.1.0-SNAPSHOT`: it has not been released yet.

:::

In the code the add-on is called **Component Inventory**. It is part of **DEPT Addons**, together with
[Component Audit](component-audit/overview.md).
