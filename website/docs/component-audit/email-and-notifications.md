---
title: Email and notifications
---

# Email and notifications

## Inbox notification

Each run sends **exactly one** AEM Inbox notification, to the person who started or scheduled it. Nobody else gets it.
For a [repeating audit](scheduling.md#repeating-audits), it goes to the user or group that its configuration names.

| Title | When |
| --- | --- |
| Component Audit finished: (projects) | The report is ready |
| Component Audit failed: (projects) | The run could not finish |
| Component Audit stopped: (projects) | Stopped, cancelled, or switched off |
| Component Audit not started: (projects) | The run was refused |

The text gives the reason when there is one, and says to open **Tools > DEPT Addons > Component Audit > Reports**. If a
notification cannot be sent, the daily clean-up tries again for two days. The run shows the problem under **Technical
details**. Deleting a run removes its notification.

## Pause alert

When audits [pause](limits.md#pause-after-failures), the audit administrators get **one separate alert** with the failed
runs and their errors.

- If the model **DEPT Addons - Component Audit paused** is synced, its workflow puts an item in the Inbox of
  `dept-addons-audit-admins`.
- If not, a plain Inbox task with the same details goes to that group.

## Email

Email sends a summary to people who may not have an AEM login. It is off until it is set up.

### Set it up

All of these are needed on the environment:

1. The audit is switched on.
2. The OSGi configuration `com.dept.addons.core.audit.mail.EmailSetup` has `email.enabled` = `true`.
3. The same configuration lists `email.allowedDomains`, for example `example.com`. List each subdomain separately.
4. AEM's **Day CQ Mail Service** is configured with your mail server. On AEM as a Cloud Service this also needs advanced
   networking.
5. The model **DEPT Addons - Component Audit email** is synced once.

Then, in the console, open **Settings**, switch on **Email a summary when a run finishes**, add up to 20 recipients and
save. If something is missing, the tab says what.

Example configuration:

```json
{
  "email.enabled": true,
  "email.allowedDomains": ["example.com"]
}
```

### What is sent

- Subject: `Component Audit summary: <projects>`
- The date the content was read
- Overall health and health by area
- Up to 10 items that need attention, marked **Act now** or **Check**, with the action. More are only counted.
- Pages read, live pages, components, templates and Experience Fragments
- Where to find the report in AEM

There is **no attachment**. The recipients see each other.

### When and how

- Only a successful run is emailed.
- The run uses the settings it copied when it started.
- Everything is checked again before sending. Addresses in a domain that is no longer allowed are left out.
- An email is sent once. A failure is not retried.
- A failed email does not fail the run and sends no extra Inbox notification. The run shows the outcome under
  **Technical details**, in the **Email** line. See [Troubleshooting](troubleshooting.md#email).

Addresses are masked in the log.
