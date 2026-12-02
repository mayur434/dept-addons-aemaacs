---
title: Troubleshooting
---

# Troubleshooting

Find the message you see. A run's reason is shown in the list (**Unfinished runs**), on the run and in the Inbox
notification. Business readers see a shorter text when the reason could contain a path: **An audit administrator or your
technical team can see why.**

## Opening the console

| Message or problem | Cause | Action |
| --- | --- | --- |
| No **Component Audit** tile | You are in none of the three groups | Ask to be added |
| **You do not have access to Component Audit** / "You do not have permission to use Component Audit." | The same | The same |
| "Only audit administrators can do this." | A reader called an administrator action | Ask an audit administrator |
| **Component Audit is switched off** / "Component Audit is not available on this environment." | The switch is off here | [Switch it on](install.md#2-switch-it-on) |
| The switch is set but the console still says off | The value is not `true`, or on Cloud Service the environment has not finished updating | Check the value |
| **Component Audit cannot be shown** / "The server cannot be reached. Check your connection, then try again." | Network or server problem | Reload |
| "The server did not answer as expected. Your session may have ended: reload the page." | Usually a lost session | Reload and sign in |
| "Something went wrong on the server; nothing was changed. Reference: ..." | Unexpected error | Search `error.log` for the reference |
| "Unknown request" | The request is not one the console makes | Reload the console |
| **The projects could not be read** | The request failed | Reload; check the log |
| **No project can be listed** | You cannot read any project's code | Get read access to `/apps/<project>` |

## Repeating audits

| You see | What to do |
| --- | --- |
| **Will not start** under Settings > This environment | The text gives the reason. Correct the [configuration](scheduling.md#repeating-audits). |
| The audit is not in the list | The configuration is not in a run-mode folder that applies to this Author |
| A run is **Not started** | The reason is on the run: paused, another run active, limit reached, outside the allowed hours, or a folder or index not usable |

## Folders and projects

| Message | Action |
| --- | --- |
| "Choose at least one project." / "Choose at most 4 projects for one run." | Tick 1 to 4 projects |
| "'(name)' is not a project that can be audited." | Choose a project from the list |
| "/apps/(project) has no components, does not exist, or you may not read it." | Check the code is deployed and your read access |
| "The selected projects hold more than 2000 components, which is more than one run may read. Choose fewer projects." | Choose fewer projects |
| "(folder) is not inside a chosen folder." / "(folder) is a chosen folder itself. Remove that folder from Site folders instead." / "(folder) is already inside (folder)." / "(folder) is in both lists." / "(folder) is inside an Experience Fragment folder. Only site folders can be read as a sample." | A folder to leave out, or of generated pages, must lie inside a chosen folder and not inside another one of the two lists. Fix the row. |
| "Choose at least one site folder." / "Complete or remove the empty site folder." (or fragment folder) / "Choose a folder, or remove this row." | Fill in or remove the row |
| "Choose a folder." / "The path must start with /." / "The path must not end with /." / "The path has an empty part (//)." / "The path must not have . or .. parts." / "The path is too long (more than 512 characters)." | Correct the path, or pick it with the picker |
| "'(part)' has a character that is not allowed. Use letters, numbers and - _ . only." | The same |
| "The path must be inside /content." / "The path is too wide. Choose a folder inside /content." | Choose a folder below `/content` |
| "Assets (DAM) cannot be audited. Choose a folder that holds pages." / "This is an assets folder. Choose it in the Assets field instead." | Choose a page folder |
| "This folder belongs to DEPT Addons itself and cannot be used for a project." | Choose another folder |
| "This is an Experience Fragment folder. Choose it in the Experience Fragments field." | Move it to the fragment list |
| "The folder must be inside /content/experience-fragments." | Choose a fragment folder, or move the row to the site list |
| "(path) does not exist, or you may not read it." | Take a suggestion, or get read access |
| "(path) is already inside (other path)." | Remove one of the two |
| "Choose at most 20 folders for one run." | Choose parent folders or fewer folders |
| "No site folder was found for (project). Add one if it lives elsewhere." / "No folder /content/(project)." | Add the right folder |

## Starting and scheduling

| Message | Cause | Action |
| --- | --- | --- |
| "Choose the date to start." / "Choose the time to start." | Empty field | Fill it in |
| "Choose a time at least 2 minutes from now." / "Choose a time within the next 30 days." | Out of range | Change the time |
| "On this environment a scheduled audit can start only between ..." | Outside the [allowed hours](scheduling.md#allowed-hours) | Use an allowed time, or **Now** |
| **No free slot in the next 30 days.** | The run limit and hours leave no room | Wait, or ask about the limit |
| "The audit's storage is not ready. Ask an administrator to check the server log." | Folders under `/var/dept-addons/audit` are missing or not writable | Check repository initialisation in the log |
| "Audits are paused after repeated failures. Resume them to start a run." | [Pause](limits.md#pause-after-failures) | Fix the cause, resume |
| "An audit is already queued or running." | One run at a time | Wait, or schedule |
| "A run for the same projects and folders is already queued or running. Its report will appear in Reports." | The same run exists | Wait for it |
| "The limit of (limit) is reached." / "The limit of (limit) is already used up at that time." | [Run limit](limits.md#run-limit) | Use the next allowed time, or open an earlier report |
| "An audit is already scheduled for (time). Cancel it first." | One waiting run | Cancel it in **Reports** |
| "Earlier results cannot be reused: every run reads the content again. ..." | A request asked to reuse results | Start a normal run |
| "The audit could not be queued. Reference: ..." | The job queue did not accept the run | Check Sling jobs and the log |
| **The choices could not be checked** | The check failed | **Try again** |
| "The server cannot be reached. The audit may not have started: look at Reports before you try again." | Connection lost during the start | Look at **Reports** first |

## Runs that did not finish

### Not started

All begin with "Not started:".

| Reason | Action |
| --- | --- |
| "it was due on (time) but could only start later, outside the allowed hours (...). Schedule it again." | Schedule again. Check why the server was late. |
| "audits are paused after repeated failures. An audit administrator must resume them." | Resume |
| "another audit is running." | Start again later |
| "the limit of (limit) is reached. The next run is allowed from (time)." | Wait |
| "the audit could not be started. Try again." | Try again; check the log |
| A project or folder message from the table above | The service user cannot find it. Check that it still exists. |
| "A search index the audit needs is not ready (...). Right after an installation it may still be building; try again later." | Wait for the index. If it stays, check the index in the log or index console. |
| "The selected folders hold more than 50,000 pages, which is more than one run may read. ..." | Choose smaller folders or fewer projects |
| "The repository cannot be searched on this instance." | Check the instance and the log |

### Failed

| Message | Cause and action |
| --- | --- |
| "Stopped: too large for one run, choose fewer projects or smaller folders." | Memory stayed high, or more than 500,000 page and component pairs. There are no filters in the console: choose fewer projects or smaller folders. |
| "Stopped: too large for one run (the selection holds more than 1,000,000 search results, about 1,840,000 in all), choose fewer projects or smaller folders. The largest: /content/a/b (1,200,000), ... Under Folders, open "Large site?" ..." | The message names the folders that hold most results. Under Folders, open **Large site?** and leave out the folders you do not need, or list a folder of generated pages to be read as a sample. See [Large sites](console.md#large-sites-leave-out-folders-or-read-generated-pages-as-a-sample). Otherwise choose smaller folders or fewer projects. |
| "Stopped: the selected folders hold more than 50,000 pages, which is more than one run may read. ..." | The same |
| "Stopped: the run took longer than 120 minutes." (or "..., waiting for the busy server.") | Run at a quieter time or choose less. An administrator can raise the longest run. |
| "Stopped: The run reached its time limit." / "Stopped: The run reached its limit of (number) nodes." | The selection is too large: choose fewer projects or smaller folders |
| "Stopped: this run no longer held its place." | Another run took over after a long standstill. Start again. |
| "The run did not finish: the server stopped reporting on it." | The clean-up closed a run that stopped reporting. Check restarts and the log. |
| "The next step could not be queued." / "The cancelled audit could not be closed in the background." | Check Sling jobs and the log |
| "The record of this run is damaged." | Delete the run and start again |
| "Something went wrong on the server; nothing was changed. Reference: ..." | Search `error.log` for the reference |

### Stopped

| Message | Meaning |
| --- | --- |
| "Stopped by (user)." / "Cancelled by (user)." | An administrator stopped or cancelled it |
| "Stopped by the server." / "Cancelled by the server." | The job was stopped on the server |
| "Stopped: Component Audit was switched off." | The switch was off |

## Reports

| Message or problem | Action |
| --- | --- |
| **The reports could not be read** / **The results could not be read** | **Try again**; check the log |
| **The list may be out of date** | The refresh failed. Press **Refresh**. |
| **This report is no longer kept** / "There is no such run." | It was removed by retention or deleted |
| "This run is already finished." / **Nothing to do any more** | It ended while you decided |
| "Stop or cancel this run before deleting it." | Do that first |
| "Audits are not paused." | Someone resumed already |
| **That did not work** | Read the message under it |
| **No summary is stored for this run** | Download the report file |
| No **Download Excel** button | Your group may not download, or the run did not finish |
| The download is a ZIP | The server could not create Excel files. The log says why. |
| "The Inbox is not available on this instance." / "The Inbox notification could not be created." / "... could not be sent." | Check the AEM Inbox services. The clean-up tries again for two days. |
| A component looks unused but is not | Add the fragment folders and all folders that use it. Only selected folders are searched. Recent changes may not be indexed yet. |

## Settings

| Message | Action |
| --- | --- |
| **The settings could not be read** / **The settings could not be checked** / **Not saved** | **Try again**; read the message; check your access and the log |
| "Keep between 1 and 20 runs." / "Keep reports between 7 and 365 days." | Enter a number in range |
| "No settings were sent." | Reload the console |
| "Enter at most 20 email addresses." / "Enter at least one email address, or switch email off." | Change the list |
| "'(address)' is not an email address." / "'(address)' is entered twice." | Correct it |
| "Email to '(domain)' is not allowed on this environment." | Use an allowed domain, or add it to `email.allowedDomains` |
| "No email domain is allowed on this environment, so nothing can be emailed. ..." | Configure the allowed domains, or switch email off |
| "Email is not set up on this environment, so it cannot be switched on. ..." | Fix the first problem listed below |
| **Changed by someone else** / "Someone else saved these settings after you opened them. ..." | **Load latest** or **Save mine over them** |

## Email

Setup problems, shown in **Settings**:

| Message | Action |
| --- | --- |
| "Component Audit is switched off on this environment." | Switch it on |
| "Email is switched off for this environment (OSGi setting email.enabled)." | Set `email.enabled` |
| "No email domain is allowed on this environment (OSGi setting email.allowedDomains)." | List the domains |
| "AEM's mail service is not configured (Day CQ Mail Service)." | Configure it |
| "The email workflow is not synced: ..." | Sync **DEPT Addons - Component Audit email** |
| "The audit's service user cannot log in. Ask an administrator to check the server log." | Check repository initialisation and the service user mapping |

Outcome of a run's email, shown under **Technical details**:

| Message | Action |
| --- | --- |
| "Emailed to (n) addresses." (may add how many were left out) | None |
| "Not emailed: (a setup problem)" | Fix the setup. The next run is emailed. |
| "Not emailed: the run did not finish successfully." / "... the summary of this run is missing." | Start a new run |
| "Not emailed: email was not allowed in the settings of this run." | Switch email on before the next run |
| "Not emailed: no address of this run is in an allowed email domain." | Check recipients and allowed domains |
| "Not emailed: the message could not be prepared. See the server log." / "Not emailed: the email workflow could not be started." | Check the log and the workflow model |
| "Not emailed: the email workflow never ran." | Check the workflow engine |
| "Email not delivered: the mail server could not be reached or did not accept the message." | Check the mail service and the network |
| "It is not known whether the email was sent: sending did not finish." | Ask a recipient |
| "The summary was not emailed." | The short text for business readers |

## Notes in a report

The Overview sheet lists limits of a run under **What the figures cover**. These are not failures. Examples: only the
selected folders were searched; Experience Fragments were not read; component nodes are stored below content that is not
a page; templates were not found; templates are used by fragment variations only; more than 10,000 resource types are
used under a folder.
