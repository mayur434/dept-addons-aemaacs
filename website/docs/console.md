---
title: Setup console
---

# Setup console

**Tools > DEPT Addons > Component Library Setup**, on Author. It has six tabs. The server checks every value while you
type, and again on **Save**.

People without the right to change the settings can look at them. See [Permissions](administration.md#permissions).

## Page

![The Page tab](/img/library/console-page.png)

| Field | Rules | Default |
| --- | --- | --- |
| Page title (first time only) | Required, up to 120 characters | Component Library |
| Short description (first time only) | Optional, up to 1000 characters | empty |
| Folder for the page | An existing folder under `/content` | `/content/dept-addons` |
| Page name in the address | Small letters, numbers and dashes, up to 64 characters | `component-library` |

After the page exists, change its title and text in the page editor.

The tab also shows whether the page template is up to date. See
[Update the template](library-page.md#update-the-page-template-after-an-upgrade).

## Projects

Add one entry per project, up to 200.

![The Projects tab](/img/library/console-projects.png)

| Field | Meaning |
| --- | --- |
| Project | A folder under `/apps` that contains components. System folders are left out. |
| Pages folder (`/content`) | Where the console looks for pages that use each component |
| Assets folder (`/content/dam`) | Where component pictures and README files are kept, in a folder called `catalog` |
| Templates folder (`/conf`) | The project's templates and policies |

Picking a project fills in `/content/<project>`, `/content/dam/<project>` and `/conf/<project>` when they exist, and
offers similar folders when they do not. Each kind needs at least one folder (at most 20), and every folder must exist and
be readable by you. Components are always read from `/apps/<project>/components`.

## Components

![The Components tab](/img/library/console-components.png)

| Field | Effect |
| --- | --- |
| Hide helper components | On by default. Hides components such as container, layout grid, parsys and page. |
| Also hide these components | A folder name (`section`) hides every component with that name. A path (`content/spacer`) hides one. |
| Also hide components built on | Hides components whose super type contains the text, for example `base/layoutblock` |
| Also hide these groups | Hides every component in a group |

Components in the `.hidden` group are never shown, even when pages use them. Components with no group appear under
**Others**.

## Detail page

![The Detail page tab](/img/library/console-detail-page.png)

| Field | Choices | Default |
| --- | --- | --- |
| Sections | **Business** (what it is for, where it is used), **Authors** (dialog options), **Tech** (technical name, inheritance, code samples). At least one. | all three |
| Pages shown under "Where used" | Published pages only; all pages on Author; only the number | Published pages only |
| Most pages to list per component | 1 to 5000. The count is always exact. | 500 |

A section you leave unticked is left out of the library page together with its data.

## Refresh & publish

![The Refresh & publish tab](/img/library/console-refresh-publish.png)

| Field | Rules | Default |
| --- | --- | --- |
| Refresh the library by itself | On or off | off |
| When to refresh | A cron expression, at most once an hour. `0 0 2 * * ?` means every night at 2:00, server time. | |
| Stop a refresh after (minutes) | 1 to 240. A stopped refresh keeps the old library. | 60 |
| Publish the library to the Publish servers | On or off | off |

The tab also has **Refresh now**, **Refresh when available**, **Stop** and the last runs.

## Manual

A short manual for the people who use the console.

Changes to the Components and Detail page tabs appear after the next refresh.
