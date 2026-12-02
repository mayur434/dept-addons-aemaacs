---
title: The Excel report
---

# The Excel report

Each finished run makes **one workbook**. Audit administrators and developers download it. Business readers see the
results [on screen](console.md#results-on-screen).

![The Overview sheet: the run, the health score and one score for each area](/img/audit/excel-overview.png)

## Read it in five steps

1. **Overview.** Start with the overall health and the areas that are **At risk**.
2. **What needs attention.** Each finding says what to do, the effort, and where to look.
3. **Issues.** Filter by **Finding** to get the exact components, pages or templates to work on.
4. **Components and Component usage.** Before removing a component, filter by it to see every place that holds it.
5. **Metrics.** For each number: how it is counted, its target and why it matters.

![The Components sheet: one row for each component, with its use and quality](/img/audit/excel-components.png)

## File

The name is `Component-Audit-<projects>-<date>.xlsx`. The date is the day the content was read (UTC). A very long list
of projects is shortened to the first name and a count.

If the server cannot create an Excel file, the report is a ZIP of CSV files, one for each table, with a `summary.md`.

## Sheets

| Sheet | One row for | Left out when |
| --- | --- | --- |
| **Overview** | The run, health, what needs attention, headline figures, contents | Never |
| **Metrics** | Each measure | Never |
| **Sites** | Each site (first folder below `/content`) | No content was read |
| **Components** | Each component of the selected projects | Components were not read |
| **Component usage** | Each component and each place that holds it | Usage was not read |
| **Pages** | Each page | Pages were not read |
| **Templates** | Each template | Templates were not read |
| **Experience Fragments** | Each fragment | No fragment folder was part of the run |
| **Duplicates** | Each component in a set or pair of copies | Component files were not compared |
| **Issues** | Each thing a measure counts as a problem, red first | Never |

The Overview lists every sheet that is left out, with the reason. So a missing sheet never means "none".

## Words used in the report

| Word | Meaning |
| --- | --- |
| **Page** | A node of type `cq:Page` in a selected folder |
| **Live** | The last publication action recorded on Author is an activation. Publish is never asked. |
| **Live, changed since publishing** | Published, then modified. It counts as live. |
| **Not live** | Never published, or unpublished |
| **Used** | The component has at least one instance in what was read: pages, templates or fragments |
| **Used through child components** | No instance of its own, but a component built on it is used |
| **Unused** | Neither of the two. Only the selected folders were searched. |
| **Unused template** | No page read and no Experience Fragment variation is made from it |
| **Unused fragment** | No page, template or other fragment includes it |

Content changed in the last minutes may not be counted yet. The audit reads through an index that AEM updates in the
background.

## Component types

| Type | Meaning |
| --- | --- |
| **Custom** | Inherits from no component that ships with AEM or the Core Components |
| **AEM proxy** | Inherits from one and adds nothing of its own |
| **AEM proxy, customised** | Inherits from one and adds a dialog, HTL, a client library, an edit configuration or a design dialog |
| **Overlay of an AEM component** | Defined under `/apps` with the resource type of a component that ships with AEM |

## Health scores

1. A measure with a target is rated **Green**, **Amber** or **Red**. A measure without a target is **For information**.
2. Each rated measure adds points to its area. Green is 100. Amber is 79 at the amber limit and falls to 50 at the red limit.
   Red is 49 at the red limit and falls towards 0 the further the value is beyond it. The distance counts for half at
   5 items, 10 percentage points or 10 score points. So a measure that is barely red scores far more than one that is far
   beyond its limit, and the colour of an area never reads better than the measures in it. The **Metrics** sheet shows the
   points of each measure.
3. The score of an area is the average of its rated measures.
4. The overall score is the average of the area scores. Scores are whole numbers.
5. An area without a rated measure is **Not scored**.

| Score | Health |
| --- | --- |
| 80 to 100 | Good |
| 50 to 79 | Needs attention |
| 0 to 49 | At risk |

An area with only one rated measure scores 0 when that measure is red.

## Quality score of a component

| Part | Points |
| --- | --- |
| A Touch UI authoring dialog, its own or inherited | 40 |
| A component group (a hidden group counts) | 30 |
| A `README.md` in the component folder | 20 |
| A description | 10 |

This is not the score shown by the Component Library. The audit never reads Assets.

## Measures

"Above 0" means red or amber as soon as there is one.

| Area | Measure | How it is counted | Target |
| --- | --- | --- | --- |
| Component health | Components | Components of the selected projects | None |
| | Custom components | Share that inherits from no AEM or Core component | None |
| | Components built on AEM components | Share of proxies, changed or not | None |
| | Changed AEM components | Share that are overlays | None |
| | Average component quality score | Average quality score | Amber below 80, red below 60 |
| | Custom components without a dialog | No Touch UI, inherited or classic dialog | None |
| | Components without a group | Empty group, overlays excepted | None |
| Usage | Unused custom components | Share of custom components that are unused | Amber above 10%, red above 25% |
| | Components on fewer than 3 pages | Unused ones included. Those used only through others are not counted. | None |
| Duplication | Components with an identical copy | Components that have a copy whose compared files are all identical. Each component counts once; the pairs they make are shown beside it. | Amber above 0, red above 6 |
| | Components with a near-identical copy | Components with a copy that has 80% to 99% of its files in common. Each counts once. | None |
| | Component names used in several projects | Only with two or more projects | None |
| Templates | Templates | Editable and static | None |
| | Unused templates | No page and no Experience Fragment variation is made from them | None |
| | Old static templates in use | Static templates that a page or a fragment variation is made from | Red above 0 |
| | Pages without a template | Pages that name no template | None |
| Experience Fragments | Experience Fragments | Fragments in the selected folders | None |
| | Unused Experience Fragments | Share that nothing read includes | Amber above 20%, red above 40% |
| Cloud readiness | Components using JSP | A JSP script and no HTL script | Red above 0 |
| | Classic dialogs | A classic (ExtJS) dialog | Red above 0 |
| | Overlays of AEM components | Overlays | Red above 0 |
| | Components built on deprecated parts | Inherit from a deprecated foundation component | Red above 0 |
| | Components on an older Core Component version | Advisory. Check against your Core Components release. | Amber above 0 |
| Content risk | Content that points to missing components | Resource types in content that nothing defines | Red above 0 |
| | Templates that pages use but are missing | Template paths that do not exist | Red above 0 |
| | Draft or disabled templates with pages | Editable templates in draft or disabled that a page or a fragment variation is made from | Red above 0 |
| Governance | Unused components still offered to authors | Unused, not an overlay, still allowed by a template policy | Amber above 0 |
| | Components inheriting more than 3 levels | More than 3 super types above it | Amber above 0 |

**Change since an earlier report.** When an earlier successful report of the same projects and folders exists, the report
shows the previous value. A rated measure is **Better**, **Worse** or **No change**. Others are **Up**, **Down** or
**No change**.

## Overview

| Block | Content |
| --- | --- |
| This audit | Projects, content read and report created (UTC), pages included, folders, folders left out, folders read as a sample (with how many of their pages were read), run ID |
| Health | Overall score and each area, with the number of red, amber and green measures |
| What needs attention | Red then amber measures, with what to do, effort and a link |
| Headline figures | Sites, components, unused components, pages, live pages, templates, fragments, components with an identical copy, near and similar pairs, missing components, rows on Issues |
| Contents | Each sheet with its number of rows, and what is not included |
| What the figures cover | Limits of this run and warnings. Read this before you act on the numbers. |

The workbook is marked **Confidential**. It holds repository paths.

## Metrics

Columns: **Area**, **Measure**, **Value**, **Based on**, **Rating**, **Target**, **Previous value** and **Change** (when
there is an earlier report), **How it is counted**, **What to do**, **Effort** (S, M or L), **Rows behind it** (a link).

## Sites

Columns: **Site**, **Pages**, **Live pages**, **Components used**, **Custom, of the components used**, **Average quality
of the components used**, **Templates used**, **Old static templates used**, **Pages without a template**, **Missing
components on pages**, **Missing templates used**, **Draft or disabled templates used**, **Experience Fragments**,
**Unused Experience Fragments**. `n/a` means there is nothing to measure.

Each figure counts what that site's own pages and fragments use. Something shared counts for every site that uses it.

A second table, **Use across projects**, shows which site uses whose components, directly or through components built on
them.

## Components

| Column | Content |
| --- | --- |
| Component, Project, Group, Type | Identity and [type](#component-types) |
| Usage | Used, Used through child components, or Unused |
| Pages, Live pages | Pages that hold it |
| Instances | Instances in pages, templates and fragments |
| In templates, In fragments, Allowed by a policy | Where else it appears |
| Dialog | Own, Inherited, Classic only or None |
| Quality (0-100), Missing for full quality | See the quality score |
| Cloud readiness concerns | JSP without HTL, classic dialog, overlay, deprecated base, older Core version |
| Same name elsewhere | The same name in other selected projects, and whether the code is identical |
| Built on (super type), Resource type | Technical names |

## Component usage

One row for each component and each page, template or fragment that holds it. Filter by component to see where it is
used.

Columns: **Component**, **Belongs to** (a project, `AEM or another library`, `AEM (deprecated)` or `Missing: not
defined`), **Used on**, **Title**, **Site**, **Page status**, **Instances on page**, **Path**, **Resource type**.

## Pages

Columns: **Page**, **Site**, **Language**, **Status**, **Template**, **Last modified (UTC)**, **Component instances**,
**Different components**, **Missing components**, **Experience Fragments used**, **Live copy**, **Path**, **Template
path**.

## Templates

Templates come from the configurations of the selected projects and of the content read, from the static templates of the
projects, and from every template a page names that can be found.

Columns: **Template**, **Project**, **Kind** (Editable or Static (old)), **Status** (Enabled, Draft, Disabled, or Not
applicable), **Usage**, **Pages**, **Fragment variations**, **Live pages**, **Pages not live**, **Components in
template**, **Policies**, **Components allowed by name**, **Allowed component groups**, **Experience Fragments in
template**, **Path**.

A note under the table adds up the pages: on listed templates, on missing templates, with no template, and on templates
that are not listed.

## Experience Fragments

Columns: **Experience Fragment**, **Site**, **Usage**, **Pages**, **Live pages**, **Templates**, **Other fragments**,
**Variations**, **Live variations**, **Different components**, **Included by**, **Last modified (UTC)**, **Path**.

## Duplicates

**What is compared.** Components with the same name, and components with an identical rendering script. A script shared
by more than 25 components is ignored. A component and its own versioned child are not compared. Only the selected
projects are compared with each other.

**How.** File by file: `.content.xml`, HTL, JSP, JavaScript, style and JSON files. Titles, descriptions, groups, super
types, icons, dates, users and the project name are ignored.

| Files in common | Match | In a measure |
| --- | --- | --- |
| 100% | Identical | Yes |
| 80 to 99% | Near-identical | Yes |
| 50 to 79% | Similar | No |
| Below 50% | Not listed | No |

Columns: **Set**, **Match**, **Files in common**, **Files compared**, **Component**, **Project**, **Instances**,
**Pages**, **Suggestion** (Keep, Replace with the kept one, Merge into the kept one, Review both), **Files that differ**,
**Resource type**. The copy with the most instances is suggested to keep. A match that rests on very few files says
little.

## Issues

Columns: **Rating**, **Area**, **Issue**, **Item**, **Project or site**, **Pages affected**, **Path or resource type**.

One thing can appear under several issues. Old AEM building blocks used in content are listed for information. Duplicates
have their own sheet.

A sheet with more than 1,000,000 data rows continues on further sheets.
