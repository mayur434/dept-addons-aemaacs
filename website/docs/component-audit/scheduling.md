---
title: Scheduling
---

# Scheduling

A run starts in one of two ways.

| Choice | When it starts | Use it for |
| --- | --- | --- |
| **Now** | At once, also in busy hours | A question that cannot wait |
| **Schedule once** | At the date and time you choose | Everything else. It keeps the load away from working hours and heavy processing. |

There are no repeating schedules.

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

| Author run mode | A scheduled audit may start |
| --- | --- |
| `prod`, or none of `stage`, `dev`, `rde`, `sdk` | From 00:00 until before 09:00 |
| `stage`, `dev`, `rde`, `sdk` | At any time |

The hours are in the time zone **Asia/Kolkata (IST)** by default. To change the zone, set the environment variable
`DEPT_ADDONS_AUDIT_TIMEZONE` (on Cloud Service, a Cloud Manager variable) to a zone such as `Europe/London`. You can also
name it in the OSGi configuration `com.dept.addons.core.audit.AuditScheduleRules`. An unusable zone becomes Asia/Kolkata.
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
