# Component Audit: user manual

*This is the default manual shipped with DEPT Addons. Your team can change it: upload a new version of this file in
Assets at `/content/dam/dept-addons/component-audit/manual/README.md`. Later deployments do not overwrite your version.*

## What the Component Audit does

It looks at how your website's components, templates and Experience Fragments are used, and gives you two reports:

| Report | For | What you get |
| --- | --- | --- |
| **Business Summary** | Account managers, project managers, business owners | One table of metrics with a status (green, amber, red), the trend since the last audit, what it means and what to do |
| **Technical Audit** | Developers, architects | Every component, page, template and fragment, row by row, with the evidence behind each metric |

The audit only reads your content; it never changes anything. It runs in the background on the authoring server. You
get an Inbox notification (and, if your team set it up, an email) when it is ready.

## Where to find it

**Tools > DEPT Addons > Component Audit.** You need to be in the *Component Audit* group your administrator set up.

## This preview version

The console, scheduling, the run limit, notifications and the Reports list work. A run **analyses the components** of the
chosen projects, for the questions *Component usage*, *Code health* and *Complete content usage*, and shows the totals in
**Reports**. It does **not read content yet** (no usage, templates or Experience Fragments), and there are no reports to
download. The sections below about reports, reuse of results, email and benchmarks describe what comes next.

### The totals on a run

| Words | Meaning |
| --- | --- |
| **custom** | Built from nothing that ships with AEM |
| **unchanged proxies** | Points to an AEM or Core Component and adds nothing |
| **changed proxies** | Based on an AEM or Core Component, with its own dialog, script, style or settings |
| **overlays** | Replaces an AEM component under its own name |
| **exact duplicate pairs** | Two components whose files are all the same (titles, groups and project names do not count) |
| **near duplicate pairs** | Two components with at least half of their files the same |
| **component names used by more than one project** | The same folder name in several of the chosen projects |

Duplicates are looked for by *Code health* and *Complete content usage* only. To compare projects, choose them in one run.

## Run an audit

1. Open **Tools > DEPT Addons > Component Audit**, tab **New audit**.
2. Choose **What do you want to know?** The line under it says what that question reads.
3. Tick **1 to 4 projects**. Each project's site folder is filled in; a hint names any project without one.
4. Check the **site folders** (and Experience Fragment folders, if shown). One run reads at most 50,000 pages.
5. Choose **when it should run** (see "Run now or schedule once").
6. The line next to the button says whether you can start, or why not. Click **Run audit now** or **Schedule audit**.
7. The **Reports** tab shows the run and its steps. You also get an Inbox notification.

## Run now or schedule once

| Choice | When it starts | Use it for |
| --- | --- | --- |
| **Run now (urgent)** | At once, even in busy hours | A question that cannot wait |
| **Schedule once** | At the date and time you choose, like publishing a page later | Everything else: it keeps the audit's load away from the hours when authors are busy or large image batches are processed |

On **Production**, a scheduled audit can start only between **00:00 and 09:00 IST**. On Stage and Development it can start at
any time, so the feature can be tested. One audit can be scheduled at a time, up to 30 days ahead. Both choices count towards
the run limit.

## Stop, cancel and delete

In **Reports**: **Stop** ends a running audit at its next step; **Cancel schedule** removes a scheduled one; **Delete**
removes a finished audit and its Inbox notifications (it asks you to confirm, and removes them in the background).

## Audits are paused

If **two audits in a row fail**, all audits are paused, including urgent ones. Audit administrators get an Inbox item from
the workflow "Component Audit paused", with the errors. The console shows them too.

1. Read the errors and fix the cause (send the run numbers to your support team if unsure).
2. In **Tools > DEPT Addons > Component Audit**, press **Resume audits**.
3. Complete the Inbox item.

An audit that was refused (for example, the run limit was reached) or that someone stopped does not count as a failure.

## Ask a focused question

You do not have to analyse everything every time. Pick a **focus**: the audit then reads only what that question needs,
which is quicker and lighter for the server.

| I want to know... | Choose focus | Useful filters |
| --- | --- | --- |
| How many components are used on **live** pages and on pages that are **not live** | **Component usage** | A site or section; specific components or component groups |
| How many templates are **live**, how many pages were created from each, and which templates are **drafts** | **Template usage** | A site or section; specific templates |
| Where each Experience Fragment is used, and which are unused | **Experience Fragments** | A site or section |
| Which components are **duplicated**, or not ready for AEM as a Cloud Service | **Code health** | Components or component groups |
| **Everything**: the complete content usage picture | **Complete content usage** | None needed |

Every focus produces both reports: the Business Summary shows the numbers, and the Technical Audit shows the details
behind them.

### What "live" means

A page is **live** when its last publication on the authoring server was *Publish*. A page that was published and then
changed is still live, and the Technical Audit marks it as *changed since publishing*. A page never published, or
unpublished, is **not live**.

### Template status

Templates are **enabled** (authors can create pages from them), **draft** (being prepared) or **disabled** (no new
pages). The Template usage focus counts pages per template and splits them into live and not live.

## Choose up to 4 projects

Each audit covers **1 to 4 projects**. This keeps the authoring server safe: auditing every project at once would be
too heavy, so the console does not allow it.

Selecting several projects also shows **cross-project use**: for example, which of *Brand A*'s components are used on
*Brand B*'s pages. The Business Summary shows this as a table of "owner project" against "project using it". Only the
projects you select are searched, so to compare A and B, select both.

If the console says a selection is too large (too many components or pages for one audit), select fewer projects or use
the filters below.

## Filters

| Filter | What it does |
| --- | --- |
| **Site or section** | Only pages under the folders you pick are counted |
| **Components** | Only the components you pick (or a whole group, or only custom ones) are counted |
| **Templates** | Only pages made from the templates you pick are counted |
| **Page status** | Show all pages, only live pages, or only pages that are not live |

Leave a filter empty to include everything in the project.

## Results already available? You may not need to run anything

Before starting, the console checks whether a recent audit (up to 7 days old) already answers your question (for example, a *Complete
content usage* audit from yesterday also answers *Component usage*).

- **Use results from (date)**: your reports are made from the existing audit in moments. The reports say which date the
  content was read on.
- **Run a new analysis**: reads the current content. Choose this when you need today's numbers.

If someone is already running the same question, the console shows you that run instead of starting another one.

## How often an audit can run

To protect the authoring server, each environment allows a limited number of new analyses:

| Environment | New analyses allowed |
| --- | --- |
| Production | 1 every 3 days |
| Stage | 10 per day |
| Development | 10 per day |

The console shows how many runs are left and when the next one is allowed. **Using existing results does not count
towards this limit**, so you can drill down as often as you like.

## Your reports

The **Reports** tab lists the last 10 audits (none older than 90 days). For each one you can see who ran it, when, what
it covered, its Business Summary, and download both reports. Older audits are removed automatically.

## For administrators: switch it on

Component Audit is **off** after it is installed. Each environment (Development, Stage, Production) is switched on
separately:

1. In **Cloud Manager**, open your program, then **Environments**, then the environment, then **Configuration**.
2. Add the variable **`DEPT_ADDONS_AUDIT_ENABLED`** with the value **`true`** (type *Variable*, service *Author*).
3. Save, and wait until Cloud Manager has finished updating the environment.
4. Open **Tools > DEPT Addons > Component Audit** again.

To switch it off, set the variable to `false` (or remove it). Switching off stops a running audit within moments, pauses
scheduled audits and hides the console; your settings and reports are kept. While it is off, the console says
"Component Audit is not available on this environment" and shows these steps.

## For administrators: set it up in Author

You need to be in the **dept-addons-audit-admins** group, and you need read access to the code and content of the projects
you audit (for example through your developer or author groups). Without it the audit says the project or folder
"does not exist, or you may not read it".

1. Go to **Tools** (hammer icon) > **DEPT Addons** > **Component Audit**.
2. **Scope** tab
   - **Projects**: pick 1 to 4 projects. Their content and template folders are filled in for you.
   - **Site content folders**: change only if a site lives somewhere else. Each folder must exist.
   - **Include Experience Fragments**: tick to report fragments too.
3. **Delivery** tab
   - Tick which reports a run produces (Technical Audit, Business Summary).
   - Pick the AEM groups that get the Inbox notification for each report.
   - **Keep reports**: how many runs to keep and for how long (default: 10 runs, 90 days).
   - **Allow email notification**: tick and add up to 20 addresses for people without an AEM login. Only addresses in
     the domains your administrators allowed are accepted. If email is not set up on this environment, the console says
     so and the option stays off.
4. **Benchmarks** tab: when each metric turns amber or red. Leave the defaults unless your business agreed other targets.
   **Reset to defaults** undoes your changes.
5. **Once per environment:** open **Tools > Workflow > Models**, select **DEPT Addons - Component Audit paused**, open it and
   press **Sync**. Without this the audit still tells you about a pause, with a plain Inbox task instead of the workflow.
6. Click **Save** at the bottom. Every field is checked as you type; Save stays disabled until everything is valid, and
   the message under a field tells you what to fix.
7. **Run** tab: choose a focus and filters, then **Run** (or **Use results from (date)** when available).
8. **Reports** tab: follow progress, read the Business Summary and download both reports.

Each field has a short explanation under it and a tooltip with an example. Settings are saved for the whole environment,
and changes are recorded with your user name and the time.

## If something does not work

| You see | What it means | What to do |
| --- | --- | --- |
| **Run** is greyed out | A message next to it says why: a field needs fixing, the run limit is reached, audits are paused, or an audit is already running | Follow the message |
| "Audits are paused after repeated failures" | Two audits in a row failed | See "Audits are paused" |
| "On this environment a scheduled audit can start only between ..." | The time is in the busy hours | Choose a time in the allowed hours, or use Run now |
| "Not started: the limit is reached" | The environment's run limit is used up | Use existing results, or wait until the time shown |
| "Email is not set up on this environment" | Your administrators have not enabled email here | Use the Inbox notification and the Reports tab |
| "Component Audit is not available on this environment" | It is switched off here | Ask an administrator (see "For administrators: switch it on") |
| "This address is not allowed" | The email domain is not on the allowed list | Use an address in an allowed domain, or ask an administrator to add the domain |
| "A search index the audit needs is not ready" | The environment was just installed or updated and AEM is still building the index | Try again later |
| "The selected folders hold more than 50,000 pages" | The selection is too large for one run | Choose smaller folders or fewer projects |
| "Something went wrong on the server; nothing was changed. Reference: ..." | An unexpected problem | Send the reference to your AEM support team |
