# DEPT Addons

## Documentation

**<https://mayur434.github.io/dept-addons-aemaacs/>**

Install, set up, run and develop both add-ons:
[Component Library](https://mayur434.github.io/dept-addons-aemaacs/component-library/) and
[Component Audit](https://mayur434.github.io/dept-addons-aemaacs/component-audit/). The pages are in
[website/](website/README.md); a push to `main` publishes them.

> **Status:** both add-ons below are built, not yet released. What has been verified is on each add-on's *What has been
> checked* page of the documentation; what is open is in [docs/BACKLOG.md](docs/BACKLOG.md).

A family of add-ons that run inside AEM, written in the skills an AEM team already has (Java, HTL, OSGi, Sling), and that
project teams extend with their own customisations. This is the base setup that organisations and projects build on.

| Add-on | Status | What it is |
| --- | --- | --- |
| 1. **Component Inventory** | **Active** | A component library micro-site, set up from an Author console: choose which `/apps`, `/conf` and `/content` paths feed the library, then generate a JSON snapshot that the micro-site serves from Publish, so Publish carries no load. The micro-site is ordinary AEM source that a team can read, change and contribute to. |
| 2. **Component Audit** | Built; off until switched on per environment; client checks open | A background audit on Author of components, templates, Experience Fragments and duplicates for up to four projects. Each run makes one Excel report, with a summary on screen. For AEM as a Cloud Service and AEM 6.5 LTS. Replaces the parked "Content Analysis". |

## Three repositories

| Repository | Visibility | Purpose |
| --- | --- | --- |
| `dept-addons-aemaacs` (flavour `aemaacs`) | private | Source for AEM as a Cloud Service. Compiled against `com.adobe.aem:aem-sdk-api`. |
| `dept-addons-aemams` (flavour `aemams`) | private | Source for AEM 6.5 and 6.5 LTS. Compiled against `com.adobe.aem:uber-jar:6.5.0:apis`. |
| Distribution (name to be decided) | public | Receives the built bundle and content package plus the change log from the two private repositories, so teams can take them directly. |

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
- Component Audit: [scope, technical workflow and what is built](docs/COMPONENT-AUDIT-SCOPE.md) (section 19 is the
  current product). How to use it is in the [documentation](website/docs/component-audit/overview.md).
- [docs/BACKLOG.md](docs/BACKLOG.md): open points of both add-ons.
- [docs/BUILD-AND-INSTALL.md](docs/BUILD-AND-INSTALL.md): modules, build, install, prerequisites.
- [docs/context.md](docs/context.md): how the retired VS Code extension implemented every feature (rules, report
  layout, generated runtime, history). The reference for what to build here.
- Runtime proof: [AEM as a Cloud Service](docs/PHASE0-AEMAACS.md) and [AEM 6.5 LTS](docs/PHASE0-AEMLTS.md); the finished add-on end to end on [AEM 6.5 LTS](docs/VALIDATION-AEMLTS.md).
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

Organisation `dept`, Maven groupId and Java package `com.dept.addons`; one package per add-on under
`com.dept.addons.core` (`inventory`, `audit`; `common` is shared). The licence is still open (see
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) section 9); until it is decided nothing here may be made public.
