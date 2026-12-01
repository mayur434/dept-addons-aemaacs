---
title: Install
---

# Install

One package holds both add-ons, Component Library and Component Audit. Install it once, on Author and on Publish.

## Before you start

| You need | Detail |
| --- | --- |
| Java | JDK 11 or newer to build. The shipped code is Java 8. |
| Maven | 3.8 or newer |
| Internet | For the build. Do not use `mvn -o`: it breaks the Cloud Service analyser. |
| An AEM instance | AEM as a Cloud Service SDK, or AEM 6.5 / 6.5 LTS |
| Core Components | Included in Cloud Service. **On AEM 6.5, install them first** (see below). |

## Step 1. Get your repository

| Your AEM | Clone this repository |
| --- | --- |
| **AEM as a Cloud Service** (AEMaaCS) | `git clone https://github.com/mayur434/dept-addons-aemaacs.git` |
| **AEM 6.5 or 6.5 LTS** (AEMams) | `git clone https://github.com/mayur434/dept-addons-aemams.git` |

That is the only repository you need. Stay on the `main` branch, unless your project has its own branch.

## Step 2. Prepare AEM 6.5 only

The library page extends the Core Components page and uses their container, title, text and image. On a bare instance:

1. Download the plain `core.wcm.components.all` package, not the `-cloud` one. Version 2.33.0 is the only one checked, on
   6.5 LTS.
2. Install it in Package Manager.
3. Install its sub-packages too: `core.wcm.components.config`, `core.wcm.components.content` and
   `core.wcm.components.extensions.amp.content`.

Skip this step on Cloud Service.

## Step 3. Build

In the root of the repository:

```bash
mvn clean verify
```

The package to install is `all/target/dept-addons.all-<flavour>-<version>.zip`, for example
`dept-addons.all-aemaacs-0.1.0-SNAPSHOT.zip`.

## Step 4. Install

Pick one way.

### Maven, on a local instance

```bash
mvn clean install -PautoInstallSinglePackage            # Author, port 4502
mvn clean install -PautoInstallSinglePackagePublish     # Publish, port 4503
mvn clean install -PautoInstallSinglePackage -Daem.port=4602 -Dvault.password=...
```

The defaults for host, port and user are in the root `pom.xml`.

### Package Manager

1. Open `/crx/packmgr` on Author.
2. **Upload Package**, choose the zip, then **Install**. Install only this `dept-addons.all`
   package: it installs the others itself.
3. Repeat on Publish.

### As part of a project

Embed `dept-addons.all` in the project's own `all` package, or build this repository as a module of the project's
multi-module repository, and deploy through your pipeline. This has not yet been run through a client pipeline.

## Step 5. Check the install

| Check | Expected |
| --- | --- |
| `/system/console/bundles` | `dept-addons.core` is **Active** |
| **Tools > DEPT Addons** | The tiles below are there |
| AEM 6.5: `/oak:index/dept.componentUsage-custom-1` | `reindex` is `false` before the first library refresh |
| AEM 6.5: `/oak:index/dept.componentAudit-custom-1` | Built before the first audit |

![The two add-on tiles under Tools > DEPT Addons](/img/tools.png)

If the bundle is not Active, the web console shows which package is missing: your service pack or SDK is probably older
than the supported baseline (AEM 6.5.0 APIs, Cloud Service SDK API 2025.5).

## Step 6. Continue with your add-on

| Add-on | Next |
| --- | --- |
| Component Library | [Quick start](quick-start.md) |
| Component Audit | [Switch it on](component-audit/install.md). It is off after installation. |
