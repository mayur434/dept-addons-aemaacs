# Build and install

Identical in both repositories (AEM as a Cloud Service and AEM 6.5 / 6.5 LTS).

## Modules

| Module | Packaging | What it holds |
| --- | --- | --- |
| `core` | OSGi bundle | Java: settings, scan, snapshot, schedule evaluation, the console API servlet |
| `ui.apps.structure` | content package (structure only) | Declares the repository roots the code packages deploy into |
| `ui.apps` | content package (code, immutable) | `/apps/dept-addons`: the Tools tile, the setup console, its API node, client libraries, the page component |
| `ui.config` | content package (code, immutable) | OSGi configuration (`config.author` for Author-only parts), RepoInit, service user mapping, job queue, logging |
| `ui.content` | content package (mutable) | `/conf/dept-addons`: the editable template and its page policy, in merge mode |
| `all` | container package | Embeds all of the above; the one package a project's pipeline deploys |

A project embeds `dept-addons.all` in its own `all` package (or builds this repository as a module of its multi-module repo).

## Build

```
mvn clean verify
```

Runs the unit tests, validates the content packages (FileVault, HTL) and, on the Cloud Service repository only, Cloud
Manager's own analyser (`aemanalyser-maven-plugin`). `tools/verify.sh --matrix` also compiles against other API versions.

## Install on a local Author and Publish

```
mvn clean install -PautoInstallSinglePackage                    # Author, http://localhost:4502
mvn clean install -PautoInstallSinglePackagePublish             # Publish, http://localhost:4503
mvn clean install -PautoInstallSinglePackage -Daem.port=4602 -Dvault.password=...
```

Defaults are in the root `pom.xml` (`aem.host`, `aem.port`, `aem.publish.host`, `aem.publish.port`, `vault.user`,
`vault.password`). After installing on Author, open **Tools > DEPT Addons > Component Library Setup**.

## Minimum platform versions

The bundle is compiled against the oldest supported API of each platform (Cloud Service SDK release 2025.4; AEM 6.5.0) so its
`Import-Package` lower bounds stay low. `slf4j`, `gson`, `javax.servlet` and `javax.jcr` are written out explicitly in
`core/pom.xml` because bnd derived unreliable ranges for them from the AEM API jars. An SDK or service pack older than the
baseline may fail to resolve the bundle: the Felix console (`/system/console/bundles`) shows the missing package.

## Prerequisites

The library page extends the Core Components page and uses their container, title, text and image. AEM as a Cloud Service has them.
On AEM 6.5 the Core Components must already be installed (a project with a website embeds them in its own `all` package). On a bare
6.5 LTS (checked with 2.33.0) take the plain `core.wcm.components.all` zip, not the `-cloud` one, and install it **and** its sub-packages
`core.wcm.components.config`, `core.wcm.components.content` and `core.wcm.components.extensions.amp.content`: installing the container
alone leaves the components out. Without them the page cannot find its parent component and the library does not render.

On a 6.5 Publish the add-on's configuration lets visitors read `/conf/dept-addons/settings` (the library template and its policies);
without that read access the page renders without the library. To publish from a local Author, enable the replication agent `publish`
and give it a real user: the shipped placeholder user makes activation fail silently.

## Tests

Unit tests use the wcm.io AEM Mocks and Mockito, the stack of the AEM project archetype. Test classes compile at Java 11 (the mocks are
Java 11 class files); the shipped code stays at Java 8. Cloud Manager builds with the Java version in `.cloudmanager/java-version`.

The browser script (`ui.apps/.../clientlibs/site/js/site.js`) has no test in the Maven build. It was checked with `node --check` and a
jsdom run against the data block that `LibraryBootstrap` produces; repeat that when the script or the data block changes.

## Known build hazard

If an IDE with automatic Java builds is open on this folder, it can rewrite `core/target/classes` while Maven runs and make
bnd fail with `NoSuchFileException ... .class`. Re-run, or close the IDE's auto-build. Not reproduced in repeated plain runs.
