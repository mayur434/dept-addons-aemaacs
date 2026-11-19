# DEPT Component Catalog: release context

This folder is a build of the DEPT Component Catalog for AEM. It is published by the build pipeline and is meant to be
taken directly by project teams.

## What it is

A base that runs inside AEM and that a project team extends with its own customisations:

- **Component Catalog Setup**: an Author console under Tools that generates a snapshot of your component library, and a
  micro-site that serves the library from that snapshot.
- **Component Audit**: an Author console under Tools that analyses the live repository in a background job and stores an
  Excel report (or CSV plus a Markdown summary) in the DAM, with an Inbox notification when it is ready.

Both are Author-only; nothing is registered on Publish except the static snapshot the micro-site reads.

## Status

**Walking skeleton.** The build, the compatibility guards and the runtime checks exist. The consoles and the micro-site
are not in a release yet, so this build is not something to install on a project. The change log next to this file lists
what each release contains.

## Which build for which AEM

| Folder | AEM | Notes |
| --- | --- | --- |
| `aemaacs/` | AEM as a Cloud Service | Compiled against the Cloud Service SDK API. |
| `aemams/` | AEM 6.5.x and AEM 6.5 LTS (Managed Services or on premise) | Compiled against the 6.5.0 API, the lowest common API. Run on AEM 6.5 LTS; classic 6.5.x service packs have not been run yet. |

Both ship the same functionality. Java 8 bytecode.

## Layout

```
<flavour>/<project>/CHANGELOG.md     what changed, per release
<flavour>/<project>/CONTEXT.md       this text
<flavour>/<project>/LATEST           the newest version for this project
<flavour>/<project>/<version>/       the bundle (.jar), the content package (.zip, from the first release that has one),
                                     SHA256SUMS and RELEASE.json (version, commit, build time, checksums)
```

`<project>` is `main` for the base product, or the name of a project that customises it. Verify a download with
`SHA256SUMS` before deploying.
