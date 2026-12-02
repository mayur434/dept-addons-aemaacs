---
title: Limits
---

# Limits

The limits protect the Author server.

## Run limit

Each environment allows a number of runs in a moving time window.

| Author | Runs allowed |
| --- | --- |
| Production: run mode `prod` | 1 in 3 days |
| Every other Author | 10 in 24 hours |

Cloud Service sets `prod` itself. **On AEM 6.5, set the run mode `prod` on every production Author**, or it gets the
non-production limit. See [AEMaaCS and AEMams](../platforms.md#environments).

- A run counts when it starts reading. A run that then fails or is stopped still counts.
- A refused run does not count. A scheduled run that is cancelled before it starts does not count.
- **One audit runs at a time** on an environment.
- An administrator changes the limit in the OSGi configuration, through a deployment. The console cannot change it.

## Size of one run

| Limit | Value | When it is passed |
| --- | --- | --- |
| Projects | 4 | The console does not allow more |
| Components in the selected projects | 2,000 | The run cannot start |
| Folders | 20 | The run cannot start |
| Pages in the selected folders | 50,000 | The run cannot start, or stops |
| Search results | 1,000,000 | The run stops as too large. [Leave out folders, or read generated pages as a sample](console.md#large-sites-leave-out-folders-or-read-generated-pages-as-a-sample). |
| Pairs of page and component type | 500,000 (can be lowered) | The run stops as too large |
| Resource types under one folder | 10,000 | The report carries a warning |

A pair is one component type on one page. 500,000 pairs cover, for example, 20,000 pages with 25 different components
each.

Stored reports are limited by [retention](administration.md#retention). The console shows the storage used. Above 200 MB it
is marked as over the limit, and the log warns.

## Time and speed

| Limit | Default |
| --- | --- |
| Longest run | 120 minutes. A longer run fails. |
| Reading speed | 500 reads per second (index results, pages and template nodes together) |
| Busy server: load | The run pauses while the load per processor is above 90% |
| Busy server: memory | The run pauses while long-lived memory use is above 85% of the Java heap |
| Length of one pause | 5 seconds, then it looks again |
| Memory patience | If pauses do not free memory within 300 seconds, the run fails as too large |

A large site takes longer because of the speed limit and pauses. The technical details of a finished run show the
pauses. All values are [OSGi settings](administration.md#osgi-configuration).

The effect of a run on Author response times has not been load tested.

## Pause after failures

If **two runs in a row fail**, all audits pause. No run can start, now or scheduled.

- A failure is a run that started and could not finish. A refused or stopped run is not a failure.
- A successful run starts the count again.
- Audit administrators get an [alert](email-and-notifications.md#pause-alert).

To continue:

1. Read the errors in the console or in the alert, and fix the cause.
2. Press **Resume audits**.
3. Complete the Inbox item.
