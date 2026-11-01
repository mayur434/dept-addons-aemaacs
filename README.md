# DEPT Component Catalog

> **Status: walking skeleton.** The VS Code extension this replaces is a separate project and stays as it is until this
> reaches parity.

A strong base setup that teams extend with their own customisations. Two separate Author consoles:

1. **Component Catalog Setup**: choose which `/apps`, `/conf` and `/content` paths feed the component library, then
   generate a JSON snapshot that the micro-site serves from Publish, so Publish carries no load. The micro-site is
   ordinary AEM source (Java, HTL, clientlibs, OSGi) that a team can read, change and contribute to.
2. **Component Audit**: choose what to analyse (overall, templates, components with pages, components with templates, or
   individual items) and which asset types get unused and duplicate sections; a background Sling job runs on Author only
   against the live repository; the Excel report (or CSV plus a Markdown summary) is stored in the DAM and the requester
   gets an AEM Inbox notification when it is ready.

Design, compatibility facts and the phase plan: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
Runtime proof: [AEM as a Cloud Service](docs/PHASE0-AEMAACS.md) and [AEM 6.5 LTS](docs/PHASE0-AEMLTS.md).

## One repository, one branch per version

There are no folders holding copies of the code. Versions are branches.

| Branch | What it is | Compiled against |
| --- | --- | --- |
| `main` | AEM as a Cloud Service. The source of truth. | `com.adobe.aem:aem-sdk-api` |
| `aemams` | AEM 6.5.x and AEM 6.5 LTS on Adobe Managed Services (and on-premise). `main` plus the platform lines of `pom.xml`, and nothing else. | `com.adobe.aem:uber-jar:6.5.0:apis` |
| `phase0/probe` | Orphan branch (no shared history): the throw-away runtime probe for Cloud Service. Not product code. | `aem-sdk-api` |
| `phase0/probe-aemams` | The same probe built for AEM 6.5 and 6.5 LTS (branch of `phase0/probe`). Not product code. | `uber-jar:6.5.0:apis` |

The two platforms export different API versions (for example `com.day.cq.dam.api` 1.37 on Cloud Service against 1.28
on 6.5.21), so each branch compiles against its own API. They must still behave identically, so:

- Develop shared code on `main`, then `git switch aemams && git merge main`.
- `aemams` may differ from `main` only in `<name>`, `<flavour>` and the `aem.api.*` properties of the root `pom.xml`.
  `tools/check-branch-parity.sh` fails otherwise.
- Code that only compiles on one platform (for example `Task.getUUId()`, which 6.5 does not have) breaks the build of the
  other branch, which is the point.

## Build

Requires JDK 11 or newer and Maven 3.8 or newer. The bytecode is Java 8 on both branches because AEM 6.5 may run on
Java 8.

```bash
tools/verify.sh               # build and test the branch you are on
tools/verify.sh --matrix      # also compile against other API versions of this branch's platform
tools/verify.sh --parity      # also check that main and aemams differ only in pom.xml
```

## Names

Organisation `dept`, Maven groupId and Java package `com.dept.componentcatalog`. Licence and contribution model are still
open.
