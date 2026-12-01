---
title: Contributing
---

# Contributing

The full rules are in `CONTRIBUTING.md` in each repository. They apply to both add-ons.

## Two repositories, one product

The AEM as a Cloud Service and AEM 6.5 repositories ship the same functionality. Their `main` branches may differ only in
the platform lines of the root `pom.xml` (`CHANGELOG.md` is kept per repository).

1. Make a shared change in the **Cloud Service** repository.
2. Fetch and merge it into the **AEM 6.5** repository.
3. Prove it:

```bash
tools/verify.sh --parity ../<other repository>
```

## Branches

| Branch | Meaning |
| --- | --- |
| `main` | The shared product |
| `<project>` (no `/`) | One project's customisation, named like the project |
| `feature/<topic>`, `fix/<topic>` | Working branches |

## Before you push

```bash
tools/verify.sh            # build and test
tools/verify.sh --matrix   # also compile against other API versions
```

## Rules worth knowing

- Java 8. Use platform and library APIs before writing your own code. Add no runtime dependency AEM does not provide.
- The browser script has no test in the Maven build. Check it again when it or the page data changes.
- In client library CSS, do not use `calc()` with `+` or `-`: the AEM 6.5 minifier removes the spaces and the rule stops
  working.
- Check user interface changes in a real browser on both platforms.
- When the library's page template changes in a way existing installs need, raise `templateVersion`.
- Component Audit's repository initialisation exists once for each platform. Change both. A build test compares them.
- Every audit query names the index that answers it. A build test checks this.
- This documentation is in `website/`. Keep it identical in both repositories. When an add-on changes, change its pages.
