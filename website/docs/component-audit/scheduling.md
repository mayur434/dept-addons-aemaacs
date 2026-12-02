---
title: Scheduling
---

# Scheduling

In the console, a run starts in one of two ways. Outside production, configuration can also start audits
[by itself](#repeating-audits).

| Choice | When it starts | Use it for |
| --- | --- | --- |
| **Now** | At once, also in busy hours | A question that cannot wait |
| **Schedule once** | At the date and time you choose | Everything else. It keeps the load away from working hours and heavy processing. |

```mermaid
flowchart TD
  N["Now"] --> C{"Checks pass?<br/>switch, pause, one at a time,<br/>limit, folders"}
  O["Schedule once"] -->|at its time, within the allowed hours| C
  R["Repeating audit<br/>not on production"] -->|timetable, within the allowed hours| C
  C -->|yes| Run["Run starts"]
  C -->|no| NS["Not started, with the reason"]
```

## Schedule a run once

1. On the **Run audit** tab, choose the projects and folders.
2. Choose **Schedule once**. The next free slot is filled in.
3. Change the date and time if you like.
4. Press **Schedule audit**. The run waits under **Reports > In progress**.

![Scheduling a run once](/img/audit/schedule.png)

## Rules

| Rule | Value |
| --- | --- |
| Earliest | 2 minutes from now |
| Latest | 30 days ahead |
| Waiting runs | One scheduled audit at a time |
| Allowed hours | Depend on the run mode, see below |
| Run limit | The run counts at the time it starts. There must be room for it then. |
| Busy | You can schedule while another audit is running |

## Allowed hours

| Author | A scheduled or repeating audit may start |
| --- | --- |
| Production: run mode `prod` | From 00:00 until before 09:00 |
| Every other Author | At any time |

The hours are in the time zone **Asia/Kolkata (IST)** by default. To change the zone, name it in the OSGi configuration
`com.dept.addons.core.audit.AuditScheduleRules`, for example `Europe/London`. On AEM as a Cloud Service you can instead set
the Cloud Manager variable `DEPT_ADDONS_AUDIT_TIMEZONE`. An unusable zone becomes Asia/Kolkata.
Unusable hours become 00:00 to 09:00.

**Now** is not bound by these hours.

## Next free slot

The console offers the first quarter of an hour that is inside the allowed hours and within the run limit. If there is
none in the next 30 days, it says so.

## Cancel

In **Reports**, press **Cancel** on the scheduled run. To change the time, cancel it and schedule again.

## When the time comes

The run makes the same checks as a run started now. It can end as:

| Result | Reason |
| --- | --- |
| Not started | It could only start later, outside the allowed hours (for example after a long restart) |
| Not started | Audits are paused, another audit is running, the limit is reached, or a folder or index is no longer usable |
| Stopped | The audit was switched off |

The person who scheduled it gets the Inbox notification.

## Repeating audits

An audit that starts by itself on a timetable, for example every Monday night. It is for non-production only.

A developer sets it up in configuration. The console lists the repeating audits under
**Settings > This environment**, with the next start, but cannot change them. None is set up after installation.

### Set one up

Add one OSGi factory configuration for each repeating audit to your project's package, named
`com.dept.addons.core.audit.job.RepeatingAudit~<name>.cfg.json`, in the run-mode folder where it should run, for example
`config.author.stage`:

```json
{
  "name": "weekly",
  "cron": "0 0 2 ? * MON",
  "projects": ["my-project"],
  "contentRoots": ["/content/my-project"],
  "experienceFragmentRoots": ["/content/experience-fragments/my-project"],
  "notifyTo": "dept-addons-audit-admins"
}
```

| Property | Needed | Meaning |
| --- | --- | --- |
| `name` | Yes | Shown in the console. Up to 40 letters, numbers, hyphens or underscores. Each audit needs its own. |
| `cron` | Yes | The timetable, a cron expression that starts with seconds. It uses the server's time zone (UTC on Cloud Service). |
| `projects` | Yes | 1 to 4 folder names below `/apps` |
| `contentRoots` | Yes | Site folders, with the same [rules as in the console](console.md#folders) |
| `experienceFragmentRoots` | No | Without one, fragments are not read |
| `leaveOutFolders` | No | Folders inside the site folders that are not read. See [Large sites](console.md#large-sites-leave-out-folders-or-read-generated-pages-as-a-sample). |
| `sampleFolders` | No | Folders of generated pages inside the site folders: their first 5 pages are read |
| `notifyTo` | No | User or group that gets each run's Inbox notification. Default `dept-addons-audit-admins`. |

| Timetable | `cron` |
| --- | --- |
| Every day at 02:00 | `0 0 2 * * ?` |
| Monday to Friday at 02:00 | `0 0 2 ? * MON-FRI` |
| Every Monday at 02:00 | `0 0 2 ? * MON` |
| The first day of each month at 02:00 | `0 0 2 1 * ?` |

### What to expect

- The server never starts one on production (run mode `prod`), whatever the configuration says.
- Each start makes an ordinary run. It passes the same checks as a run started in the console: the audit is switched on and
  not paused, no other run is active, the [run limit](limits.md#run-limit), the folders and the allowed hours. A refused
  run is listed as **Not started** with the reason, and the notification says so.
- One repeating audit starts at most once an hour, however its timetable is written.
- Its runs count towards the run limit and towards **Reports kept**. With the default of 10, a daily audit pushes older
  reports out after ten days.
- Removing the configuration, or switching the audit off, removes the timetable.
- If something is wrong, the console shows **Will not start** with the reason.

![A repeating audit listed under Settings > This environment, with its next start](/img/audit/settings.png)
