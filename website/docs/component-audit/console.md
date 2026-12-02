---
title: Console
---

# Console

**Tools > DEPT Addons > Component Audit**, on Author. The **Documentation** link, top right, opens this site.

## Tabs and roles

| Tab or action | Audit administrator | Developer (`-tech`) | Business reader (`-business`) |
| --- | --- | --- | --- |
| **Run audit** tab | Yes | No | No |
| **Reports** tab: lists and results on screen | Yes | Yes | Yes |
| Site and fragment folders of a run | Yes | Yes | No |
| Download the Excel report | Yes | Yes | No |
| Stop, cancel, delete, run again, resume | Yes | No | No |
| **Settings** tab | Yes | No | No |

Full AEM administrators have every role. Someone in none of the groups does not see the Tools tile. If they open the
address anyway, they read **You do not have access to Component Audit**.

When the audit is switched off, the console shows **Component Audit is switched off**. Only audit administrators see the
steps to switch it on.

The server checks the role on every request. Times are shown in the time zone of the environment.

## Run audit

![The Run audit tab: projects, folders, time and the box that says what will happen](/img/audit/run.png)

### Projects

| Item | Rule |
| --- | --- |
| Which projects are listed | Folders under `/apps` that contain components and that you can read. AEM's own folders are left out. |
| How many | 1 to 4. When 4 are ticked, the others cannot be ticked. |
| Shown with each | The number of components |
| Search | Shown when there are more than 8 projects |

### Folders

There are two lists: **Site folders** and **Experience Fragment folders**. Each row has AEM's own path field and picker.
**Add folder** adds a row.

Ticking a project fills in `/content/<project>` and `/content/experience-fragments/<project>` when they exist. Unticking
it removes the rows that were filled in and that you did not change. When a project has no folder of its own name, the
console suggests where it **may live in**.

| Rule | Detail |
| --- | --- |
| Site folders | At least one. Inside `/content`. Not Assets, not an Experience Fragment folder, not `/content/dept-addons`. |
| Experience Fragment folders | Optional. Inside `/content/experience-fragments/`. Without one, fragments are not read. |
| Shape | Starts with `/`, no `/` at the end, up to 512 characters, only letters, numbers and `-` `_` `.` |
| Existence | The folder must exist and you must be able to read it |
| Nesting | A folder must not lie inside another folder of the same list |
| Number | At most 20 folders in both lists together |
| Size | At most 50,000 pages in all folders together |

### Large sites: leave out folders, or read generated pages as a sample

A run stops as too large when the selected folders hold more than 1,000,000 search results. Under **Folders**, the optional
section **Large site?** has two more lists. It is closed until you open it.

![The two lists of the Folders section: folders to leave out and folders of generated pages](/img/audit/folders-leave-out.png)

| List | What the audit does | Use it for |
| --- | --- | --- |
| **Folders to leave out** | Does not read the folder at all: no pages, no components, no templates, no fragment references | Archives, old campaigns, copies, test content |
| **Folders of generated pages** | Reads the first 5 pages of the folder (the folder's own page, if it is one, counts as the first) and counts the rest | A folder of thousands of pages that code makes from the same components, such as a store locator |

What the report says about them:

- **Left out.** The Overview sheet lists the folders. A component, a template or an Experience Fragment that is used only
  there shows as **unused**. The warnings say so.
- **Generated pages.** The 5 pages are read like any other page, so a component that the generated pages use shows as
  used. Its numbers (pages, instances) count only those 5 pages and are **lower than the real ones**: they are not
  multiplied. The Overview sheet lists the folder as "(5 of 3,000 pages read)", and a warning says how many were not read.

| Rule | Detail |
| --- | --- |
| Where | Inside a folder you chose. Not the chosen folder itself: remove that folder instead. Generated pages: site folders only. |
| Nesting | No folder lies inside another one in the two lists, and none is in both |
| Number | At most 20 folders in both lists together |

Rows get the same message as other folders: **Folder found**, or what is wrong, for example **/content/x is not inside a
chosen folder.**

What the console says under a folder:

| Message | Meaning | Blocks the run |
| --- | --- | --- |
| **Found:** (title), or **Folder found** | The folder is usable | No |
| **This folder is in the list twice; it is read once.** | Warning | No |
| **No pages were found in this folder.** (or **No Experience Fragments**) | Warning | No |
| **Pages here use the components of ..., not of a selected project.** | Warning: check the choice | No |
| An error such as "does not exist, or you may not read it" | Fix it. See [Troubleshooting](troubleshooting.md#folders-and-projects). | Yes |

For a wrong folder, up to three **Did you mean** suggestions appear. Each shows a reason:

| Reason | When |
| --- | --- |
| **Did you mean** | The path with extra slashes, spaces or `.html` removed |
| **Similar name** | An existing folder with a name close to what you typed |
| **The folder above** | Nothing similar exists below the last existing folder |
| **Pages instead of assets** | You typed an Assets folder |
| **The site folder** | You typed a fragment folder in the site list |
| **Add as an Experience Fragment folder** | The same case. One click moves it to the other list. |
| **The fragment folder** | You typed a site folder in the fragment list |
| **Its pages use** (project) | For a project without a folder of its own name |

Suggestions are only existing folders.

### When

| Choice | Detail |
| --- | --- |
| **Now** | Starts at once, also in busy hours. The card shows how many runs are left. |
| **Schedule once** | A date up to 30 days ahead and a time at least 2 minutes from now. See [Scheduling](scheduling.md). |

When you choose **Schedule once**, the next free slot is filled in. **Use this time** applies it again.

![Scheduling a run once](/img/audit/schedule.png)

### The bottom line and the button

| It says | Meaning |
| --- | --- |
| **Choose a project to start** | Nothing is chosen yet |
| **Checking your choices** | The server is checking |
| **N things to fix** | A list. Click an item to go to its field. |
| **Cannot start yet** or **Cannot be scheduled** | Paused, busy, run limit, already scheduled, or the same run is waiting. A button offers the way out: **Resume audits**, **View reports** or **Schedule for** (time). |
| **Ready: full report** | The projects, folders and time. The button works now. |

If a finished report of the same projects and folders exists, a link **Open the report from** (date) is shown. A new run
always reads the content again.

If you choose **Now** while another audit is scheduled, the console warns that this may use the run it needs.

## Reports

![The Reports tab](/img/audit/reports.png)

| Section | Holds |
| --- | --- |
| **In progress** | Queued, running and scheduled runs, with a progress bar |
| **Latest report** | The newest finished run: who, when, how long, pages, components, unused components, templates, Experience Fragments |
| **Earlier reports** | Older finished runs |
| **Unfinished runs** | Failed, stopped and not started runs, with the reason. Closed until you open it. |

The tab updates by itself while something is under way. **Refresh** reads the list again.

### States

| State | Meaning |
| --- | --- |
| **Scheduled** | Waits for its time |
| **Queued** | Waits to start |
| **Running** | Steps: Checks, Components, Where used, Templates, Experience Fragments, Analysis, Report, Finishing |
| **Stopping** | A stop was asked for. It takes effect at the next step. |
| **Finished** | The report is ready |
| **Failed** | It started and could not finish. No report is kept. Counts towards a [pause](limits.md#pause-after-failures). |
| **Stopped** | Someone stopped or cancelled it, or the audit was switched off. No report is kept. |
| **Not started** | It was refused before reading content |
| **Deleting** | It is being removed in the background |

### Actions

| Action | On | Effect |
| --- | --- | --- |
| **View results** or **Details** | Any run | Opens the run |
| **Download Excel** | Finished runs | The workbook (or **Download ZIP**, see [The Excel report](excel-report.md#file)) |
| **Stop** | Running or queued | Asks you to confirm. It cannot be continued. |
| **Cancel** | Scheduled | Asks you to confirm. The run will not happen. |
| **Run again** | Finished or unfinished | Fills the Run audit tab with the same projects and folders |
| **Delete** | Finished or unfinished | Asks you to confirm. Removes the results, the report file and the Inbox notification. Cannot be undone. |

While audits are paused, audit administrators see the errors and a **Resume audits** button above the tabs.

### Results on screen

![Results on screen](/img/audit/results.png)

| Part | Content |
| --- | --- |
| **Health** | Overall score and one score for each area, 0 to 100 |
| **Needs attention** | Each red (**Act**) and amber (**Watch**) measure, its value, what to do and the effort |
| **Key numbers** | Pages, live pages, components, unused ones, templates, fragments, duplicate pairs, missing components |
| **Sites** | One column for each site |
| **Technical details** | This run (including Inbox notification, email outcome and run ID), steps, all measures with the change since the last comparable run, most used components, use across projects, amount read, all counts, notes |

Measures are explained in [The Excel report](excel-report.md#measures). Business readers get the same results. For them,
messages that could contain a repository path are replaced by a short sentence.

## Settings

Audit administrators only. Nothing is saved until you press **Save settings**. The server checks while you type. A run
takes a copy of the settings when it starts, so a change never affects a run under way.

![The Settings tab: retention, email and this environment, with a repeating audit](/img/audit/settings.png)

### Keeping reports

| Field | Range | Default | Error message |
| --- | --- | --- | --- |
| **Reports kept** | 1 to 20 | 10 | Keep between 1 and 20 runs. |
| **Kept for at most** (days) | 7 to 365 | 90 | Keep reports between 7 and 365 days. |

See [Retention](administration.md#retention).

### Email summary

| Field | Rules | Default |
| --- | --- | --- |
| **Email a summary when a run finishes** | Can be switched on only when email is set up. If it is not, the tab lists what is missing. | Off |
| **Recipients** | Up to 20 addresses in the allowed domains, each once. At least one while email is on. | None |

Type an address and press Enter, comma or semicolon, or press **Add**. You can paste a list. Allowed domains are offered
as buttons that complete the address. Each address with a problem is marked: an error blocks saving, a warning means it
can only be kept while email is off.

### This environment

Read only: **Run limit**, **Runs left now**, **Scheduled runs start**, **Storage used** and
[**Repeating audits**](scheduling.md#repeating-audits) with the next start of each. Storage is measured by the daily
clean-up. A run made by a repeating audit shows **repeating audit** and its name instead of a person.

### Saving

| Status | Meaning |
| --- | --- |
| **These are the defaults.** | Nothing has been saved yet |
| **Last saved by** (user) | The saved settings are shown |
| **Unsaved changes** | **Save settings** or **Discard**. The browser warns before you leave the page. |
| **N things to fix before saving** | See the messages under the fields |
| **Saved. New runs use these settings.** | Done |

If someone else saved after you opened the tab, you choose **Load latest** or **Save mine over them**.
