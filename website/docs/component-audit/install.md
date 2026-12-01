---
title: Install and switch on
---

# Install and switch on

## 1. Install the package

Component Audit and Component Library are in the same package. Follow [Install](../install.md) on Author and on Publish.
The audit is for AEM as a Cloud Service and AEM 6.5 LTS.

On AEM 6.5, wait until the index `/oak:index/dept.componentAudit-custom-1` is built before the first run. A run that
starts too early says that a search index is not ready.

## 2. Switch it on

The audit is **off** after installation. Switch on each environment separately.

**On AEM 6.5, first set the run mode `prod` on every production Author.** An Author without it counts as non-production:
[10 runs in 24 hours](limits.md#run-limit) and scheduled starts at any time. Cloud Service sets the run mode itself.

### AEM as a Cloud Service

1. In **Cloud Manager**, open your program, then **Environments**, then the environment, then **Configuration**.
2. Add the variable `DEPT_ADDONS_AUDIT_ENABLED` with the value `true` (type **Variable**, service **Author**).
3. Save. Wait until Cloud Manager has finished updating the environment.
4. Open the console again.

On a local SDK, set the variable in the shell that starts AEM.

### AEM 6.5 LTS

Use one of these:

- Set `DEPT_ADDONS_AUDIT_ENABLED=true` for the Java process of the Author, then restart AEM.
- Set `enabled` to `true` in the OSGi configuration `com.dept.addons.core.audit.AuditStatus`. Keep that configuration in
  your own code package, in a more specific run-mode folder, so that a later deployment does not replace it.

If the instance does not read environment variables into OSGi configurations, only the OSGi configuration works. The
console and the log say so.

Only the text `true` switches the audit on. It never runs outside Author.

## 3. Give people access

Add users or groups to `dept-addons-audit-admins`, `dept-addons-audit-tech` or `dept-addons-audit-business`.

Audit administrators also need **read access to the code and content** of the projects they audit: `/apps/<project>` and
the site and fragment folders. The audit groups do not give it.

## 4. Sync the workflow models

Once on each environment, open **Tools > Workflow > Models**. Open each of these models and press **Sync**:

| Model | Without Sync |
| --- | --- |
| **DEPT Addons - Component Audit paused** | A pause is announced with a plain Inbox task instead of the workflow |
| **DEPT Addons - Component Audit email** | No email can be sent. The console shows that email is not set up. |

## 5. Check

- **Tools > DEPT Addons** shows **Component Audit** to members of the three audit groups.
- The console opens with the tabs of your role. If it says **Component Audit is switched off**, repeat step 2.

## Switch it off

Set the value to `false`. A running audit stops at its next step. A scheduled audit whose time comes while the add-on is
off ends as stopped. The console only says that the audit is switched off. Settings and reports are kept.

Next: [Quick start](quick-start.md). Email needs more setup: see [Email and notifications](email-and-notifications.md).
