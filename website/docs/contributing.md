---
title: Contributing
---

# Contributing

How to set up, change and check both add-ons. The full rules are in `CONTRIBUTING.md` in each repository.

## Set up your machine

1. Install JDK 11 or newer and Maven 3.8 or newer.
2. Clone [the repository for your AEM](platforms.md#your-repository). You do not need the other one.
3. In it, run `tools/verify.sh`. It builds and tests.
4. Start a local AEM Author and install with `mvn clean install -PautoInstallSinglePackage` (port 4502; for another port
   add `-Daem.port=<port>`).

## Make a change

```mermaid
flowchart LR
  A["Change it in<br/>your repository"] --> B["tools/verify.sh --matrix"]
  B --> C["Check it in a browser"]
  C --> D["Update the changelog<br/>and the documentation"]
```

1. Make the change.
2. Run the checks:

```bash
tools/verify.sh            # build and test
tools/verify.sh --matrix   # also compile against other API versions of your platform
```

3. Check user interface changes in a real browser.
4. Update the repository's `CHANGELOG.md` and the pages of this site.

## A change both platforms need

This is optional, for whoever looks after both. Copy the commit into the other repository, then build and test there:

```bash
git fetch <address of the repository that has the change> main
git cherry-pick <commit>
tools/verify.sh
```

`tools/verify.sh --parity <folder of the other repository>` shows whether the two have drifted apart.

## Branches

| Branch | Meaning |
| --- | --- |
| `main` | The shared product |
| `<project>` (no `/`) | One project's customisation, named like the project |
| `feature/<topic>`, `fix/<topic>` | Working branches |

## Rules worth knowing

- Java 8. Use platform and library APIs before writing your own code. Add no runtime dependency AEM does not provide.
- One Java package per add-on under `com.dept.addons.core`. Shared code goes to `common`.
- The browser script has no test in the Maven build. Check it again when it or the page data changes.
- In client library CSS, do not use `calc()` with `+` or `-`: the AEM 6.5 minifier removes the spaces and the rule stops
  working.
- When the library's page template changes in a way existing installs need, raise `templateVersion`.
- Component Audit's repository initialisation exists once for each platform. Change both. A build test compares them.
- Every audit query names the index that answers it. A build test checks this.

## Work on this documentation

```bash
cd website
npm ci
npm start          # local preview that reloads as you type
npm run build      # fails on a broken link
```

One site covers both platforms. It is edited in `dept-addons-aemaacs`, and a push to that repository's `main` publishes
it. The `website/` folder in `dept-addons-aemams` is a copy that is not published.
