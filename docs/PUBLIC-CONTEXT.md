# DEPT Addons: release context

This folder is a build of DEPT Addons for AEM. It is published by the build pipeline and is meant to be taken directly by
project teams.

Documentation: <https://mayur434.github.io/dept-addons-aemaacs/>

## What it is

Add-ons that run inside AEM and that a project team can extend with its own customisations. Both come in one package.

| Add-on | What it does | Where |
| --- | --- | --- |
| **Component Library** (called Component Inventory in the code) | Shows a project's components on one web page, with how to use each one. A refresh on Author builds it; it can be published. | **Tools > DEPT Addons > Component Library Setup** |
| **Component Audit** | Reports how components, templates and Experience Fragments are used: one Excel workbook per run. It only reads code and content. | **Tools > DEPT Addons > Component Audit** |

Both are set up and run on Author. Publish only renders the library page: no scanning, jobs or audit logic runs there.
The package also installs one search index for each add-on, which AEM maintains wherever the package is installed.

Component Audit is **off after installation** and is switched on for each environment.

## Status

**Early version (0.1).** Checked on local instances only.

| AEM | Checked |
| --- | --- |
| AEM as a Cloud Service | Local SDK Author and Publish. Not yet a Cloud Service environment or a Cloud Manager pipeline. |
| AEM 6.5 LTS | Local Author and Publish. |
| AEM 6.5 (not LTS) and AMS | Built and tested against their APIs. **Never run there.** |

The effect of an audit run on server response times has not been measured. The change log next to this file lists what the
build contains and what is not yet checked.

## Which build for which AEM

| Folder | AEM | Notes |
| --- | --- | --- |
| `aemaacs/` | AEM as a Cloud Service | Compiled against the Cloud Service SDK API. |
| `aemams/` | AEM 6.5 and AEM 6.5 LTS (Managed Services or on premise) | Compiled against the 6.5.0 API, the lowest common API. |

Both offer the same functions. Java 8 bytecode.

## Layout

```
<flavour>/<project>/CHANGELOG.md     what changed, per release
<flavour>/<project>/CONTEXT.md       this text
<flavour>/<project>/LATEST           the newest version for this project
<flavour>/<project>/<version>/       the bundle (.jar), the content package (.zip), SHA256SUMS and RELEASE.json
                                     (version, commit, build time, checksums)
```

`<project>` is `main` for the base product, or the name of a project that customises it. Verify a download with
`SHA256SUMS` before deploying. Installation steps are in the documentation. On AEM 6.5, wait until the search indexes are
built before the first audit.
