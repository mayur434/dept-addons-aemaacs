---
title: Quick start
---

# Quick start

From an installed package to a library page in six steps.

## Before you start

- The package is [installed](install.md).
- You can change the settings: you are an administrator or a member of `dept-addons-administrators`.
- You can read the project's code, pages, assets and `/conf` folder. See [Permissions](administration.md#permissions).

## Step 1. Open the console

On Author, open **Tools > DEPT Addons > Component Library Setup**.

![Tools > DEPT Addons](/img/tools.png)

## Step 2. Check the page

On the **Page** tab, keep the defaults unless you need another place for the page. The title and description are used only
when the page is first created.

![The Page tab: title, description, folder and page name](/img/library/console-page.png)

## Step 3. Add your project

1. Open the **Projects** tab.
2. Click **Add** and pick a project.
3. Its pages, assets and templates folders fill in. A green tick shows each folder that exists.
4. Fix anything marked red. Every folder must already exist.

![The Projects tab with a project and its folders](/img/library/console-projects.png)

## Step 4. Choose what to show

1. **Components** tab: keep helper components hidden. Hide others by name, path, base component or group.

![The Components tab](/img/library/console-components.png)

2. **Detail page** tab: choose which sections a component page shows, and which pages count as "Where used".

![The Detail page tab](/img/library/console-detail-page.png)

## Step 5. Save and refresh

1. Open **Refresh & publish**.
2. Set a schedule if you want one.
3. Press **Save**.
4. Press **Refresh now** and wait until the run shows **Done**.

![The Refresh & publish tab](/img/library/console-refresh-publish.png)

**Save** is off while a problem is listed at the top of the console. Click a problem to jump to its field. Ctrl+S (Cmd+S on
a Mac) saves.

:::warning[Publishing]

Leave **Publish the library to the Publish servers** off until you know who should see the library. Anyone who can open that
website can read it.

:::

## Step 6. Open your library

Press **Open the library** at the bottom of the console, or open `/content/dept-addons/component-library`. Click a card to
see the page of one component.

![The page of one component](/img/library/component.png)

## What next

| To | Read |
| --- | --- |
| Add your own text and pictures | [Document components](document-components.md) |
| Change the title, footer or brand | [Library page](library-page.md) |
| Keep it up to date and publish it | [Refresh and publish](refresh-and-publish.md) |
