# DEPT Component Catalog

> **Status: walking skeleton.** The build, the compatibility guards and the runtime proof exist; the consoles and the
> micro-site do not yet.

A strong base setup that project teams extend with their own customisations. It runs inside AEM and is written in the
skills an AEM team already has (Java, HTL, OSGi, Sling). Two separate Author consoles:

1. **Component Catalog Setup**: choose which `/apps`, `/conf` and `/content` paths feed the component library, then
   generate a JSON snapshot that the micro-site serves from Publish, so Publish carries no load. The micro-site is
   ordinary AEM source that a team can read, change and contribute to.
2. **Component Audit**: choose what to analyse (overall, templates, components with pages, components with templates, or
   individual items) and which asset types get unused and duplicate sections; a background Sling job runs on Author only
   against the live repository; the Excel report (or CSV plus a Markdown summary) is stored in the DAM and the requester
   gets an AEM Inbox notification when it is ready.

## Three repositories

| Repository | Visibility | Purpose |
| --- | --- | --- |
| AEM as a Cloud Service (flavour `aemaacs`) | private | Source. Compiled against `com.adobe.aem:aem-sdk-api`. |
| AEM 6.5 and 6.5 LTS (flavour `aemams`) | private | Source. Compiled against `com.adobe.aem:uber-jar:6.5.0:apis`. |
| Distribution | public | Receives the built bundle and content package plus the change log from the two private repositories, so teams can take them directly. |

The two private repositories ship the same functionality. They must still be separate, because the platforms export
different API versions (for example `com.day.cq.dam.api` 1.37 on Cloud Service against 1.28 on 6.5.21). The `pom.xml`
of one differs from the other only in the name, the flavour and the `aem.api.*` properties, and
`tools/check-parity.sh` fails on any other difference. The repository you are in says which one it is in
`<flavour>` of the root `pom.xml`.

**Branches.** `main` is the shared base. **A project that customises the product works on a branch named after the
project** (an org-wide standard; rules in [CONTRIBUTING.md](CONTRIBUTING.md)). Building a branch and running the
*Release* workflow publishes it to the distribution repository under `<flavour>/<project>/<version>/`.

## Documents

- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): decisions, compatibility facts, runtime design, phases, open decisions.
- [docs/context.md](docs/context.md): how the retired VS Code extension implemented every feature (rules, report
  layout, generated runtime, history). The reference for what to build here.
- Runtime proof: [AEM as a Cloud Service](docs/PHASE0-AEMAACS.md) and [AEM 6.5 LTS](docs/PHASE0-AEMLTS.md).
- [docs/PUBLIC-CONTEXT.md](docs/PUBLIC-CONTEXT.md): the text published next to every release.
- [CHANGELOG.md](CHANGELOG.md).

## Build

Requires JDK 11 or newer and Maven 3.8 or newer. The bytecode is Java 8 because AEM 6.5 may run on Java 8.

```bash
tools/verify.sh                          # build and test
tools/verify.sh --matrix                 # also compile against other API versions of this platform
tools/verify.sh --parity ../<other-repo> # also check parity with the other private repository
```

## Names

Organisation `dept`, Maven groupId and Java package `com.dept.componentcatalog`. The licence is still open (see
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) section 9); until it is decided nothing here may be made public.
