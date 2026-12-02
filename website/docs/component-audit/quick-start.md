---
title: Quick start
---

# Quick start

Your first audit, from the Tools menu to the Excel report.

## Before you start

- The audit is [switched on](install.md).
- You are in `dept-addons-audit-admins`.
- You can read the code and content of the projects you want to audit.

## Step 1. Open the console

On Author, open **Tools > DEPT Addons > Component Audit**.

![Tools > DEPT Addons](/img/tools.png)

## Step 2. Choose the projects

On the **Run audit** tab, tick 1 to 4 projects. The counter at the top right shows how many you have chosen.

## Step 3. Check the folders

The site folder and the Experience Fragment folder of each project are filled in when they exist.

| You see | Do this |
| --- | --- |
| A green **Found** under a folder | Nothing, it is usable |
| A red message | Fix the folder. Click a **Did you mean** suggestion to apply it. |
| A folder is missing | **Add folder** and pick it |

If a run stops as too large, open **Large site?** under Folders. Leave out folders you do not need, or give a folder of
generated pages: see [Large sites](console.md#large-sites-leave-out-folders-or-read-generated-pages-as-a-sample).

Keep the Experience Fragment folders in the run. Without them, a component or a template that is used only inside fragments
can look unused.

## Step 4. Choose when

Keep **Now**, or choose **Schedule once** with a date and time.

## Step 5. Start

Read the box at the bottom. It says what will happen, or lists what to fix. Press **Run audit**.

![Two projects chosen, folders checked and the run ready to start](/img/audit/run.png)

## Step 6. Follow the run

The **Reports** tab shows the run and its progress. You can leave the page: you get an AEM Inbox notification when it is
finished.

![The Reports tab with the latest report](/img/audit/reports.png)

## Step 7. Read the results

1. Press **View results**.
2. Look at **Health** first: one score overall, and one for each area.
3. Work down **Needs attention**. **Act** comes before **Watch**, and each line says what to do and how big it is.
4. Press **Download Excel** for the detail behind every number.

![The results of one run](/img/audit/results.png)

## What next

| To | Read |
| --- | --- |
| Understand every sheet | [The Excel report](excel-report.md) |
| Run it at night | [Scheduling](scheduling.md) |
| Know the limits | [Limits](limits.md) |

On production only one run is allowed in three days.
