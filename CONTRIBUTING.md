# Contributing

This is the org-wide way of working. It is the same in both private repositories (AEM as a Cloud Service and AEM 6.5).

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
| `common.platform` | Run modes, bundle manifest checks | |
| `common.repository` | Finding project and component folders | |
| `common.run` | Time, node and stop limits of background runs | |
| `common.util` | Small helpers without a domain (JSON, resource type spelling) | |
| `common.validation` | Rules for paths and project names, `ValidationIssue` | |
| `inventory` | Component Inventory (add-on 1); its Sling Models in `inventory.models`, the only exported package | `common` |
| `audit` | Component Audit (add-on 2) | `common` |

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

## Keeping the two repositories equal

The AEMaaCS repository and the AEM 6.5 repository ship the same functionality. Their `main` branches differ only in the
name, the flavour and the `aem.api.*` properties of the root `pom.xml`; `CHANGELOG.md` is per repository.

1. Make the shared change in the **AEMaaCS** repository, on `main`.
2. In the **AEM 6.5** repository, bring it over (the remote is added once):
   ```bash
   git remote add aemaacs <url of the AEMaaCS repository>
   git switch main && git fetch aemaacs && git merge aemaacs/main
   ```
   The platform lines of `pom.xml` are the only lines that differ, so the merge stays clean.
3. Prove it: `tools/verify.sh --parity ../<other repository>`.

Code that compiles on one platform only (for example `Task.getUUId()`, which 6.5 does not have) breaks the other build.
That is intended: fix it in the shared code, not by letting the repositories diverge. The compatibility rules are in
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) section 4.

## Before you push

```bash
tools/verify.sh            # build and test; CI runs the same
tools/verify.sh --matrix   # also compile against the other API versions (CI runs it for pull requests into main)
```

## Releasing

1. Set the release `<version>` in the root `pom.xml` and add the entry to [CHANGELOG.md](CHANGELOG.md).
2. In GitHub: **Actions > Release > Run workflow**, choosing the branch (`main` or the project branch).
3. The workflow builds, tests and copies the bundle, the content package, `SHA256SUMS`, `RELEASE.json` and the change log
   into the distribution repository under `<flavour>/<project>/<version>/`. Publishing a version again replaces it.

One-time setup per private repository: the repository variable `PUBLIC_REPO` (`owner/name` of the distribution
repository) and the secret `PUBLIC_REPO_TOKEN` (a fine-grained token with *Contents: read and write* on that repository
only). For the parity job in CI also set the variable `SIBLING_REPO` and the secret `SIBLING_REPO_TOKEN` (read access to
the other private repository).
