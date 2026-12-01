# Contributing

This is the org-wide way of working. It applies to each repository on its own: AEM as a Cloud Service and AEM 6.5. You
only need the repository for your platform.

## Branches

| Branch | Meaning |
| --- | --- |
| `main` | The shared base product. Nothing project-specific. |
| `<project>` | One project's customisation. **The branch is named exactly like the project**: lower-case letters, digits, `.`, `_` and `-`, no `/`, for example `acme-retail`. Created from `main`. Use the same name in both repositories when the project runs on both platforms. |
| `feature/<topic>`, `fix/<topic>` | Working branches. Anything with a `/` is a working branch and is never published. |

A project branch is where a team adds its own consoles, checks, sheets, styling or configuration. Teams embed and extend
the base through the extension points in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) section 5.6, and fork only as a last
resort.

- **Take base updates into a project:** `git switch <project> && git merge main`. Do not rebase shared branches.
- **Contribute to the base:** open a pull request from a `feature/*` branch created from `main`, never from a project
  branch, so project specifics do not leak into the base.

## Where code goes

All Java lives in the `core` bundle under `com.dept.addons.core`. `ArchitectureTest` fails the build when a rule is broken.

| Package | Holds | May use |
| --- | --- | --- |
| `common.component` | Reading components and their dialogs | other `common` packages |
| `common.platform` | Run modes, which AEM the instance is, configuration placeholders it did not fill in; the bundle manifest checks (tests) | |
| `common.repository` | Finding project and component folders | |
| `common.run` | Time, node and stop limits of background runs | |
| `common.settings` | Storing console settings under `/conf`, with a version so two people cannot overwrite each other | |
| `common.util` | Small helpers without a domain (JSON, resource type spelling) | |
| `common.validation` | Rules for paths and project names, `ValidationIssue` | |
| `inventory` | Component Inventory (add-on 1); its Sling Models in `inventory.models`, the only exported package | `common` |
| `audit` | Component Audit (add-on 2) | `common` |

Component Audit's packages, all under `audit`:

| Package | Holds |
| --- | --- |
| `audit` | Request rules and limits, the on/off switch, run cap, gate and pause, schedule rules, the list of stages |
| `audit.web` | The console's API: access per group, validation, folder suggestions, runs, settings |
| `audit.job` | The Sling jobs for the stages and the daily clean-up, and which class does each stage |
| `audit.run` | Run records and files, moving between stages, clean-up rules, storage used |
| `audit.query` | Every repository query, each answered by a named index (build test) |
| `audit.component` | The components stage: classification, dialogs, duplicates |
| `audit.content` | The usage, templates and fragments stages: reading, speed limit and back-off, checkpoints |
| `audit.analyse` | The analyse stage, and the data a run keeps (for reuse, which the console does not offer) |
| `audit.reuse` | Which kept runs answer a question, and the derive stage. Unused ([docs/BACKLOG.md](docs/BACKLOG.md), A6) |
| `audit.result` | What a run found, as stored |
| `audit.summary` | Measures of the report summary, scores, site table |
| `audit.report` | The report stage: the Excel workbook and the CSV fallback |
| `audit.settings` | Console settings: retention and email |
| `audit.mail` | The email workflow, its process step and the email setup check |
| `audit.notify` | Inbox notifications and the workflow that reports a pause |

- An add-on never imports another add-on. When a second add-on needs a class, move it to `common` (with its test), without
  anything feature-specific in it.
- A class used by one add-on stays in that add-on, even if it looks reusable.
- Job topics are `dept/addons/<add-on>/...`, and each add-on's queue configuration lists only its own topics
  (`componentinventory`, `audit`). Service users, `/var` and `/conf` folders and client library categories carry the add-on's
  name too.
- Moving a class that is an OSGi component changes its configuration PID; rename its configuration files in the same change.
- Console styles both add-ons use are in the client library `dept-addons.common.console`; each console's own library
  depends on it and never on another add-on's library.
- Java 8, no new runtime dependency that AEM does not provide, SDK or library APIs before own code.

## Two platforms, two repositories

Work in the repository for your platform. The two are independent: a change made in one does not reach the other by itself.

Where a platform needs different configuration, both versions live in the shared sources and the flavour picks one at build
time. Today that is Component Audit's repoinit (`...~dept-addons-audit-author-aemaacs` and `-aemams` in `ui.config`): change
both together. `AuditBuildGuardsTest` checks that the service user gets the same access in both and that the rest is equal.

A change both platforms need is copied over by whoever looks after both. This is optional:

1. In the other repository, fetch the one that has the change and pick the commit:
   ```bash
   git fetch <address of the repository that has the change> main
   git cherry-pick <commit>
   ```
2. Build and test there: `tools/verify.sh`. Code that compiles on one platform only (for example `Task.getUUId()`, which
   6.5 does not have) fails here. The compatibility rules are in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) section 4.
3. To see whether the two have drifted apart: `tools/verify.sh --parity ../<other repository>`.

## Before you push

```bash
tools/verify.sh            # build, test and check the packaged audit repoinit; CI runs the same
tools/verify.sh --matrix   # also compile against the other API versions (CI runs it for pull requests into main)
```

## Documentation

The user and developer documentation of both add-ons is the site in [website/](website/README.md). Change an add-on's pages
in the same pull request as its behaviour, and keep published page addresses. The site is public: no client, project or
person's name, local path or test data, only invented examples. Open points belong in [docs/BACKLOG.md](docs/BACKLOG.md).

## Releasing

1. Set the release `<version>` in the root `pom.xml` and add the entry to [CHANGELOG.md](CHANGELOG.md).
2. In GitHub: **Actions > Release > Run workflow**, choosing the branch (`main` or the project branch).
3. The workflow builds, tests and copies the bundle, the content package, `SHA256SUMS`, `RELEASE.json` and the change log
   into the distribution repository under `<flavour>/<project>/<version>/`. Publishing a version again replaces it.

One-time setup per repository: the repository variable `PUBLIC_REPO` (`owner/name` of the distribution
repository) and the secret `PUBLIC_REPO_TOKEN` (a fine-grained token with *Contents: read and write* on that repository
only). The CI parity job is optional and off unless the variable `SIBLING_REPO` and the secret `SIBLING_REPO_TOKEN` (read
access to the other repository) are set.
