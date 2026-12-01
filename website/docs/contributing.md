---
title: Contributing
---

# Contributing

How to set up, change and check both add-ons. The full rules are in `CONTRIBUTING.md` in each repository.

## Set up your machine

1. Install JDK 11 or newer and Maven 3.8 or newer.
2. Clone both repositories side by side, in two folders named `dept-addons-aemaacs` and `dept-addons-aemams`. Check
   `<flavour>` in each root `pom.xml`, because the [GitHub names are swapped](platforms.md#which-repository).
3. In each, run `tools/verify.sh`. It builds and tests.
4. Start a local AEM Author on port 4502 and install with `mvn clean install -PautoInstallSinglePackage`.

## Make a change

```mermaid
flowchart LR
  A["Change it in the<br/>AEMaaCS repository"] --> B["tools/verify.sh --matrix"]
  B --> C["Check it in a browser"]
  C --> D["Merge into the<br/>AEMams repository"]
  D --> E["tools/verify.sh --parity"]
```

1. Make a shared change in the **AEMaaCS** repository.
2. Run the checks:

```bash
tools/verify.sh            # build and test
tools/verify.sh --matrix   # also compile against other API versions
```

3. Check user interface changes in a real browser on both platforms.
4. In the **AEMams** repository, fetch and merge it:

```bash
git fetch ../dept-addons-aemaacs main
git merge --no-ff FETCH_HEAD
tools/verify.sh --parity ../dept-addons-aemaacs
```

5. Update the pages of this site and the repository's `CHANGELOG.md`.

## Two repositories, one product

The `main` branches may differ only in the platform lines of the root `pom.xml` (`CHANGELOG.md` is kept per repository).
`tools/verify.sh --parity` proves it.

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

Keep `website/` identical in both repositories. A push to `main` publishes the site from the repository that has the
variable `DOCS_PUBLISH` set.
