# Component Audit: user manual

*This is the manual that comes with DEPT Addons. Your team can replace it with its own: upload a file named `README.md`
in Assets, in the folder `/content/dam/dept-addons/component-audit/manual`. Later deployments do not touch it.*

## What the Component Audit does

It looks at how your website's components, templates and Experience Fragments are used, and gives you two reports:

| Report | For | What you get |
| --- | --- | --- |
| **Business Summary** | Account managers, project managers, business owners | One table of metrics with a status (green, amber, red), the trend since the last audit, what it means and what to do |
| **Technical Audit** | Developers, architects | Every component, page, template and fragment, row by row, with the evidence behind each metric |

The audit only reads your content; it never changes anything. It runs in the background on the authoring server. You
get an Inbox notification (and, if your team set it up, an email) when it is ready.

## Where to find it

**Tools > DEPT Addons > Component Audit** on the authoring server (you need your normal AEM author access to see the
tile). What you see depends on your group:

| Group | Tabs | Report downloads |
| --- | --- | --- |
| `dept-addons-audit-admins` | New audit, Reports, Delivery, Benchmarks, Help; runs, stops and deletes audits | Both reports |
| `dept-addons-audit-tech` | Reports, Help | Technical Audit |
| `dept-addons-audit-business` | Reports, Help | Business Summary |

## Run an audit

1. Open the tab **New audit**.
2. Choose **What do you want to know?** The line under it says what that question reads.
3. Tick **1 to 4 projects**. Each project's site folder is filled in; a hint names any project without one.
4. Check the **site folders** (and Experience Fragment folders, if shown), and set filters if you want a narrower
   question. One run reads at most 50,000 pages. *Complete content usage* includes Experience
   Fragments unless you untick them.
5. If a recent audit already answers the question, the console offers **Use results from (date)**.
6. Choose **when it should run** (see "Run now or schedule once").
7. The line next to the button says whether you can start, or why not. Start the audit.
8. The **Reports** tab shows the run and its steps. You also get an Inbox notification.

A run reads at a limited speed and pauses while the server is busy, so a large site takes longer. If memory stays high,
the run ends as too large: choose fewer projects or narrow the filters.

## Run now or schedule once

| Choice | When it starts | Use it for |
| --- | --- | --- |
| **Run now (urgent)** | At once, even in busy hours | A question that cannot wait |
| **Schedule once** | At the date and time you choose, like publishing a page later | Everything else: it keeps the audit's load away from the hours when authors are busy or large image batches are processed |

On **Production**, a scheduled audit can start only between **00:00 and 09:00 IST**. On Stage and Development it can start at
any time, so the feature can be tested. One audit can be scheduled at a time, up to 30 days ahead. Both choices count towards
the run limit. The Production hours also apply to an environment without a `stage`, `dev`, `rde` or `sdk` run mode. An
administrator can set another time zone (`DEPT_ADDONS_AUDIT_TIMEZONE`, or the OSGi configuration `AuditScheduleRules`).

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
*Brand B*'s pages. Only the projects and folders you select are searched, so to compare A and B, select both. Duplicate
components are likewise compared among the selected projects only: include a shared component library if you want to see
copies of it.

If the console says a selection is too large (too many components or pages for one audit), select fewer projects or use
the filters below.

## Filters

| Filter | What it does |
| --- | --- |
| **Site or section** | Only pages under the folders you pick are read and counted |
| **Components** | By group, by type (custom, proxy, AEM's own) or one by one |
| **Templates** | Only pages made from the templates you pick |
| **Page status** | The page lists show all pages, only live pages, or only pages that are not live |

Leave a filter empty to include everything in the project. Reading less has limits you should know:

- Content changed in the last few minutes may not be counted yet: the audit reads through a search index that AEM
  updates in the background.
- A **Component usage** run does not read Experience Fragments, so a component used only inside a fragment can show as
  unused.
- Templates used only by Experience Fragment variations show without pages.
- The page status filter limits the page lists, page counts, the site table, the most-used list and "components on
  fewer than 3 pages" to the chosen pages. Whether a component counts as used or unused still covers every page read.
- With a component filter, only pages that hold those components (or ones built on them) are read.

## Results already available? You may not need to run anything

Before starting, the console checks whether a recent audit (up to 7 days old, unless your administrator set another period) already answers your question exactly as
a new one would.

- **Use results from (date)**: your reports are made from that audit's data in moments, without reading content again.
  The reports say which date the content was read on.
- **Run a new analysis**: reads the current content. Choose this when you need today's numbers.

Results are offered only when the answer would be the same: for content questions the projects must match, folders may
be equal or narrower, and some shared configurations (for example under `/conf/global`) limit narrowing. If the same
question is already queued or running, nothing new starts.

## How often an audit can run

To protect the authoring server, each environment allows a limited number of new analyses:

| Environment | New analyses allowed |
| --- | --- |
| Production, and any environment without a `stage`, `dev`, `rde` or `sdk` run mode | 1 every 3 days |
| Stage | 10 per day |
| Development | 10 per day |

The console shows how many runs are left and when the next one is allowed. **Using existing results does not count
towards this limit.**

## Your reports

The **Reports** tab lists the kept audits. None is older than 90 days by default, and up to 10 of each kind are
kept: new analyses, reports made from earlier results, and runs that did not finish. Open one to see who ran it,
when, its steps, what it covered, what it read, the email outcome, and the Business Summary on screen. Download the
report files your group may have. Reports are Excel files; on a server that cannot create them you get a ZIP of CSV
files instead. A run that fails, is stopped or is refused keeps no reports.

- **Status** is shown in words as well as colour.
- **Trend** appears when an earlier successful audit of the same projects, folders and filters exists.
- **Health score:** each measure with a benchmark counts 100 (green), 50 (amber) or 0 (red); an area is the average of
  its measures, and the overall score the average of the areas.
- **Quality score** of a component: authoring dialog 40, component group 30, README 20, description 10.

## For administrators: switch it on

Component Audit is **off** after it is installed. Each environment is switched on separately.

**AEM as a Cloud Service**

1. In **Cloud Manager**, open your program, then **Environments**, then the environment, then **Configuration**.
2. Add the variable **`DEPT_ADDONS_AUDIT_ENABLED`** with the value **`true`** (type *Variable*, service *Author*).
3. Save, wait until Cloud Manager has finished updating the environment, and open the console again.

**AEM 6.5 and Adobe Managed Services**

- Set `DEPT_ADDONS_AUDIT_ENABLED=true` for the Author's Java process and restart it, or
- set **enabled** to `true` in the OSGi configuration `com.dept.addons.core.audit.AuditStatus`. Keep that configuration
  in your own code package, in a more specific run-mode folder, so a later deployment does not replace it.

To switch it off, set the value to `false`. A running audit stops at its next step, a scheduled audit whose time comes while it is off ends as stopped, and the
console shows only that the audit is not available, with these steps. Your settings and reports are kept.

## For administrators: set it up in Author

You need to be in the **dept-addons-audit-admins** group, and you need read access to the code and content of the projects
you audit (for example through your developer or author groups). Without it the audit says the project or folder
"does not exist, or you may not read it".

1. **Once per environment:** open **Tools > Workflow > Models**, and for each of **DEPT Addons - Component Audit paused**
   and **DEPT Addons - Component Audit email**, open it and press **Sync**. Without the first you get a plain Inbox task
   about a pause instead of the workflow; without the second no email is sent.
2. Tab **Delivery**: which reports a run produces; the AEM groups notified in the Inbox (choosing another group does not
   give it access to the console or the reports); how many runs to keep and for how long; and, optionally, email.
3. Tab **Benchmarks**: when each measure turns amber or red. **Reset to defaults** undoes your changes.
4. Press **Save**. Fields are checked as you type, and the message under a field tells you what to fix.

Until settings are saved for the first time, the server's configured retention values apply.

### Email

Email carries only the Business Summary, to people without an AEM login. It needs all of these:

1. AEM's **Day CQ Mail Service** configured with your mail server (on Cloud Service also advanced networking).
2. In the OSGi configuration `com.dept.addons.core.audit.mail.EmailSetup` for the environment: `email.enabled=true` and
   `email.allowedDomains` with the domains that may receive mail. With no domains, nothing is sent.
3. The email workflow model synced (step 1 above).
4. In the console: **Delivery**, allow email and enter up to 20 addresses in the allowed domains. Recipients see each
   other.

If something is missing, the console says what and keeps the option off. A failed email never fails an audit; the person
who started it gets an Inbox notice.

## If something does not work

| You see | What it means | What to do |
| --- | --- | --- |
| **Run** is greyed out | A message next to it says why: a field needs fixing, the run limit is reached, audits are paused, or an audit is already running | Follow the message |
| "Audits are paused after repeated failures" | Two audits in a row failed | See "Audits are paused" |
| "On this environment a scheduled audit can start only between ..." | The time is in the busy hours | Choose a time in the allowed hours, or use Run now |
| "Not started: the limit is reached" | The environment's run limit is used up | Use existing results, or wait until the time shown |
| "Email is not set up on this environment" | Your administrators have not enabled email here | Use the Inbox notification and the Reports tab |
| "Component Audit is not available on this environment" | It is switched off here | Ask an administrator (see "For administrators: switch it on") |
| "Email to '...' is not allowed on this environment" | The email domain is not on the allowed list | Use an address in an allowed domain, or ask an administrator to add the domain |
| "A search index the audit needs is not ready" | The environment was just installed or updated and AEM is still building the index | Try again later |
| "The selected folders hold more than 50,000 pages" | The selection is too large for one run | Choose smaller folders or fewer projects |
| "Something went wrong on the server; nothing was changed. Reference: ..." | An unexpected problem | Send the reference to your AEM support team |
| "Stopped: too large for one run" | The server did not have enough memory to finish | Choose fewer projects or narrow the filters |
