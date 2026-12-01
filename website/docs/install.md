---
title: Install
---

# Install

One package holds both add-ons, Component Library and Component Audit.

## Choose the repository

| Your AEM | Repository | Branch |
| --- | --- | --- |
| AEM as a Cloud Service | `dept-addons-aemaacs` | `main` |
| AEM 6.5, 6.5 LTS, AMS | `dept-addons-aemams` | `main` |

Check `<flavour>` in the root `pom.xml` if you are unsure which one you have: `aemaacs` or `aemams`.

## You need

- JDK 11 or newer (the shipped code is Java 8)
- Maven 3.8 or newer
- An internet connection for the build (`mvn -o` breaks the Cloud Service analyser)
- On AEM 6.5: **Core Components already installed**

AEM as a Cloud Service includes the Core Components. On AEM 6.5 the library page needs them: it extends the Core
Components page and uses their container, title, text and image. Version 2.33.0 is the only one checked, on 6.5 LTS. On a
bare instance, take the plain `core.wcm.components.all` package (not the `-cloud` one) and install it **and** its
sub-packages `core.wcm.components.config`, `core.wcm.components.content` and
`core.wcm.components.extensions.amp.content`.

## Build

```bash
mvn clean verify
```

The package to install is `all/target/dept-addons.all-0.1.0-SNAPSHOT.zip`.

## Install on a local instance

Either upload the package in Package Manager, or let Maven do it:

```bash
mvn clean install -PautoInstallSinglePackage            # Author, port 4502
mvn clean install -PautoInstallSinglePackagePublish     # Publish, port 4503
mvn clean install -PautoInstallSinglePackage -Daem.port=4602 -Dvault.password=...
```

Defaults for host, port and user are in the root `pom.xml`. Install on Author and on Publish.

## Add it to a project

Embed `dept-addons.all` in the project's own `all` package, or build this repository as a module of the project's
multi-module repository.

## Check the install

1. In `/system/console/bundles`, `dept-addons.core` is **Active**. If it is not, the console shows which package is
   missing: your service pack or SDK is probably older than the supported baseline (AEM 6.5.0 APIs, Cloud Service SDK
   2025.4 APIs).
2. **Tools > DEPT Addons > Component Library Setup** opens.
3. On AEM 6.5, wait until the index `/oak:index/dept.componentUsage-custom-1` is built (`reindex` is `false`) before the
   first refresh.

4. **Tools > DEPT Addons > Component Audit** opens for members of its groups. The audit is off until you switch it on.

Next: [Library quick start](quick-start.md), or [switch on Component Audit](component-audit/install.md).
