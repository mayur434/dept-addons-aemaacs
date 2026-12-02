---
title: Administration
---

# Administration

## Give someone access

1. Open **Tools > Security > Groups** on Author.
2. Edit one of `dept-addons-audit-admins`, `dept-addons-audit-tech` or `dept-addons-audit-business` and add the person or
   their group.
3. For an audit administrator, also give **read** access to `/apps/<project>` and to the site and fragment folders. The
   audit groups do not include it.
4. Ask them to open **Tools > DEPT Addons > Component Audit** and check that they see the tabs of their role.

## Groups and permissions

The package creates three groups under `/home/groups/dept-addons` on Author.

| Group | May | May not |
| --- | --- | --- |
| `dept-addons-audit-admins` | Open the console, run, schedule, stop, delete and resume audits, read and save settings, read results, download reports. Gets the pause alert. | Read project code or content only because of this group |
| `dept-addons-audit-tech` | Open the console, read the list of runs and results with folders, download reports | Run or change anything |
| `dept-addons-audit-business` | Open the console, read the list of runs and results on screen | Download reports, see folders, run or change anything |

- Full AEM administrators hold every role.
- Audit administrators need read access to `/apps/<project>` and to the site and fragment folders. The console checks the
  choices with their own rights.
- **A report covers everything the audit read.** Anyone who may download it sees paths and names, also of content they
  cannot open themselves. Choose group members with that in mind.
- People outside the three groups, ordinary authors included, do not see the tile and cannot read the results.

The background work runs as the service user `dept-addons-audit-service`.

| It may | Paths |
| --- | --- |
| Read | `/apps`, `/libs`, `/conf`, `/content`, `/var/workflow/models` |
| Read and write | `/var/dept-addons/audit`, `/var/taskmanagement`, `/var/workflow/instances` |

On AEM 6.5 it is also denied `/content/dam`. The audit reads no assets on either platform. The write access to
`/var/workflow/instances` is needed to start the workflows. Include it in your security review.

## Switch

See [Install and switch on](install.md#2-switch-it-on).

## OSGi configuration

All files are in `/apps/dept-addons/osgiconfig/config.author*`. They apply on Author only. To change a value, keep your
own configuration in your project's package, in a more specific run-mode folder.

PIDs below start with `com.dept.addons.core.audit`.

### Per run mode

`config.author.prod` holds production back. Every other Author gets the default; `config.author.stage`, `.dev`, `.rde` and
`.sdk` hold the same values, ready to be changed for one environment.

| PID and property | Production (`prod`) | Every other Author | Allowed |
| --- | --- | --- | --- |
| `AuditRunCap` `maxRuns` | 1 | 10 | 1 to 24 |
| `AuditRunCap` `windowHours` | 72 | 24 | 1 to 720 |
| `AuditScheduleRules` `fromHour` | 0 | 0 | 0 to 23 |
| `AuditScheduleRules` `untilHour` | 9 | 24 | 1 to 24, after `fromHour` |
| `AuditScheduleRules` `timeZone` | `Asia/Kolkata` | same | A time zone id |

An unusable run limit becomes 1 run in 72 hours.

**Only on AEM as a Cloud Service**, the shipped `timeZone` is `$[env:DEPT_ADDONS_AUDIT_TIMEZONE;default=Asia/Kolkata]` and
the shipped `enabled` is `$[env:DEPT_ADDONS_AUDIT_ENABLED;default=false]`, so that a Cloud Manager variable can fill them.
On AEM 6.5 and 6.5 LTS the shipped values are plain, as in the table.

### The same everywhere

| PID | Property | Default | Meaning and range |
| --- | --- | --- | --- |
| `AuditStatus` | `enabled` | `false` | Only `true` switches the audit on |
| `AuditRuntime` | `maxRunMinutes` | 120 | Longest run, 10 to 720 |
| | `maxReadsPerSecond` | 500 | Reading speed, 10 to 5000 |
| | `maxLoadPercent` | 90 | Pause above this load per processor, 20 to 1000 |
| | `maxHeapPercent` | 85 | Pause above this memory use, 50 to 95 |
| | `pauseSeconds` | 5 | Length of one pause, 1 to 60 |
| | `heapPatienceSeconds` | 300 | Fail if memory stays high this long, 30 to 1800 |
| | `fullReadEveryDays` | 7 | A run reads only what changed since the last run of the same folders, until the last full read is this many days old. 0 to 30; 0 means every run reads everything. See [Limits](limits.md#reading-only-what-changed). |
| | `maxSearchResults` | 1000000 | The most search results one run reads, 100000 to 2000000. Not in the shipped files: set it for an environment that needs more. See [Limits](limits.md#size-of-one-run). |
| | `maxPageComponentPairs` | not set (500000) | Lower it on an Author with little memory. 0 means 500000. |
| `job.AuditHousekeepingJob` | `cron` | `0 30 3 * * ?` | Daily clean-up, server time |
| | `keepRuns` | 10 | Used until console settings are saved, 1 to 20 |
| | `keepDays` | 90 | Used until console settings are saved, 7 to 365 |
| | `storageWarningMb` | 200 | Storage warning, 1 to 100000 |
| `mail.EmailSetup` | `email.enabled` | `false` | Allows email on this environment |
| | `email.allowedDomains` | empty | Domains that may receive email |
| `job.AuditStageJob` | none | | Present so that the job runs on Author only |
| `job.RepeatingAuditJob` | none | | Present so that the job runs on Author only |
| `job.RepeatingAudit~<name>` | see [Repeating audits](scheduling.md#repeating-audits) | none shipped | One factory configuration for each repeating audit. Not on production. |
| `web.AuditApiServlet` | none | | Present so that the console API exists on Author only |
| `mail.EmailBusinessSummaryProcess` | none | | Present so that the email step exists on Author only |

### Platform configuration

| Configuration | Content |
| --- | --- |
| `org.apache.sling.event.jobs.QueueConfiguration~dept-addons-audit` | Queue `dept-addons-audit`: topics `dept/addons/audit/*`, ordered, lowest priority, 3 retries 60 seconds apart, finished jobs not kept |
| `org.apache.sling.serviceusermapping.impl.ServiceUserMapperImpl.amended~dept-addons-audit` | Maps `dept-addons.core:audit` to the service user |
| `org.apache.sling.jcr.repoinit.RepositoryInitializer~dept-addons-audit-author-aemaacs` or `-aemams` | Groups, service user, folders and access. Each build packages only its platform's file. |
| `com.adobe.granite.workflow.purge.Scheduler~dept-addons-audit` | Purges completed instances of the two audit workflows after 30 days |

Log messages of `com.dept.addons` at `INFO` and above go to `error.log`.

## Repository paths

| Path | Holds |
| --- | --- |
| `/var/dept-addons/audit/runs/<run id>` | One run: record, frozen settings, result, summary, report file |
| `/var/dept-addons/audit/incidents` | Error details of pauses |
| `/var/dept-addons/audit/gate` | The run lock, the run limit count and the pause. Do not edit it. |
| `/var/dept-addons/audit/storage` | Last storage measurement |
| `/var/dept-addons/audit/access`, `access-technical`, `access-business`, `control` | Marker nodes that carry the role permissions |
| `/conf/dept-addons/component-audit/settings` | Console settings |
| `/conf/global/settings/workflow/models/dept-addons-audit-failure`, `dept-addons-audit-email` | Workflow models as designed |
| `/var/workflow/models/dept-addons-audit-failure`, `dept-addons-audit-email` | Runtime models, made by **Sync** |
| `/apps/dept-addons/consoles/component-audit`, `audit-api` | Console and its API |
| `/apps/cq/core/content/nav/tools/dept-addons` | Tools tiles of both add-ons |
| `/oak:index/dept.componentAudit-custom-1` | The audit's search index |

## Retention

- The newest **Reports kept** finished runs stay (default 10). Unfinished runs (failed, stopped, not started) are counted
  apart, with the same number.
- A finished run older than **Kept for at most** (default 90 days) is removed, also when there are few.
- While a run is queued or running, successful runs that share a project with it are kept until it ends.
- Pause details are removed after the same number of days.
- The clean-up runs daily, after each run and after **Delete**. It removes at most 100 records at a time. The daily
  schedule exists only while the audit is switched on.
- Download reports that you want to keep longer.

## Workflow models

Sync both models once per environment. See [Install and switch on](install.md#4-sync-the-workflow-models). The package
installs them in merge mode, so a deployment does not replace a model that you changed. After a change, Sync again.

## Jobs and load

Each step of a run is one Sling job on its own ordered queue, so only one step runs at a time. See
[Limits](limits.md).

## Upgrade

- Install the new package as usual. Settings, reports, group members and the switch stay.
- A step that is cut short by a deployment or restart is started again.
- An existing workflow model is not replaced.
- Never edit a deployed index definition.

## Removal

Switch the audit off first. Then remove the package from your project (on AEM 6.5, uninstall it in Package Manager). Both
add-ons are in the same package, so this removes both.

Repository initialisation never deletes anything. Check and delete by hand what you no longer want:

- the three groups and the service user
- `/var/dept-addons`, `/conf/dept-addons/component-audit`
- the workflow models under `/conf/global` and `/var/workflow/models`
- the index `/oak:index/dept.componentAudit-custom-1`
- open Inbox items

Removal has not been tested.
