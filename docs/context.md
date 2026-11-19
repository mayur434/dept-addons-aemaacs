# context.md: how the retired VS Code extension implemented the component catalog and the audit

Audience: AEM developers who build DEPT Addons inside AEM, first the Component Inventory micro-site and later Content
Analysis (this repository and its sibling for the other platform). You know AEM and Java; you have not read the TypeScript, and after this clean-up the
TypeScript is no longer in any working tree.

## What this document is

The "AEM Component Catalog" VS Code extension (version 2.3.0, with the `aem-catalog` command line) generated a component
library micro-site into an AEM project and produced an Excel audit of components, pages, templates, Experience Fragments
and Content Fragments. It has been **retired**. Its behaviour is the reference for what to build here, so this document
records **what it does, rule by rule**, in the terms of AEM (nodes, properties, paths), not of TypeScript. Where the
extension is wrong, incomplete or stale, the document says so, so that quirks are not copied by accident.

It is a specification of the old behaviour, **not** a design of the new one. The design is in
[ARCHITECTURE.md](ARCHITECTURE.md); [Part 6](#part-6-porting-map-and-the-decisions-a-port-must-take) connects the two.

## Where the code is

The source survives in a git archive: branch `archive/vscode-extension-2.3.0`, commit `c07a39d` ("working-tree
snapshot", 56 files changed against the last pushed state). It was created on the machine where the extension was
retired, in the local archive repository `~/Documents/code/archive/aem-component-catalog-vs-extension.git` (bare). **That
branch exists only there unless it has been pushed to a private remote; push it before anyone relies on this document.**
Every rule below cites its source as `path#symbol` relative to the root of that archive. To read a file:

```bash
git --git-dir=<archive> show archive/vscode-extension-2.3.0:src/audit/auditEngine.ts
```

[Part 7](#part-7-running-the-reference-engine) explains how to build and run the engine from the archive, which is how the
Java port is checked ("the extension is the oracle").

## Ownership and licence notice

The extension's `LICENSE` is the MIT licence with the line "Copyright (c) 2026 Pidilite Industries Limited", and the
code still carries traces of that first customer's branding (default colours and font, `CODEOWNERS`) and hard-coded
"DEPT" branding in the workbook ([Part 1](#part-1-product-overview-features-and-history) section 6.3). The Java port re-implements this logic. Who owns
it, and whether it may be reused and published under DEPT's name, is **not decided here**; it is an open decision
(ARCHITECTURE.md section 9, item 3) and has to be settled before the distribution repository is made public. This file
stays in the two private repositories; the public repository gets `PUBLIC-CONTEXT.md` instead.

## How to read it

- Seven parts. **Section numbers in running text ("see 4.4", "(3.5)") refer to the part they appear in.**
- `unclear: ...` marks something the author of that part could not determine from the code. Nothing was guessed.
- "Known gaps and quirks" lists describe behaviour a port should not copy blindly; "Port notes" are advice for Java on a
  live repository, not behaviour of the extension.
- **Code and tests win over documentation.** The extension's own docs are stale in several places (listed in Part 1,
  section 6.3).
- Tests are specifications: each part ends with the tests that pin its behaviour.

| You are building | Read |
| --- | --- |
| Component scan core (Component Inventory): components, classification, usage, duplicates | Part 3 sections 1 to 7, Part 2 section 2, Part 6 |
| Component Inventory: Setup console, snapshot and micro-site | Part 2 sections 3 and 4, Part 4, Part 1 sections 2 and 4, Part 6 |
| Content Analysis (parked): pages, templates, fragments, job, report, notification | Part 5, Part 3 sections 1, 2, 5 and 6, Part 6 |
| Checking the port against the extension | Part 7 and [reference/oracle-sample](reference/oracle-sample/README.md) |
| Repository, CI and release housekeeping | Part 1 section 5 |

## Contents

1. [Part 1: Product overview, features and history](#part-1-product-overview-features-and-history): what users saw,
   every control, glossary, the requirements and feedback history, governance files, open issues.
2. [Part 2: Discovery, configuration and generation](#part-2-discovery-configuration-and-generation): project and
   component scanning, the configuration model, the generation pipeline and its stale-data rule, the doctor checks.
3. [Part 3: Audit engine and analysis rules](#part-3-audit-engine-and-analysis-rules): the data model, inputs, pipeline,
   classification, usage, unused and duplicate detection, dialog analysis.
4. [Part 4: Generated runtime (micro-site)](#part-4-generated-runtime-micro-site): the Java classes, the servlet API,
   the catalog snapshot, usage and duplicate services, the front end, the configuration artefacts.
5. [Part 5: Excel report and audit options UI](#part-5-excel-report-and-audit-options-ui): the workbook sheet by sheet,
   formatting, limits, invariants, the options UI, POI and CSV port notes.
6. [Part 6: Porting map and the decisions a port must take](#part-6-porting-map-and-the-decisions-a-port-must-take).
7. [Part 7: Running the reference engine](#part-7-running-the-reference-engine).

---

## Part 1: Product overview, features and history

- What it is: the VS Code extension "AEM Component Catalog" (id `aem-catalog.aem-component-library-generator`, v2.3.0, MIT) plus the `aem-catalog` CLI. Both share one engine. It scans an AEM Maven reactor, generates an author-side "component catalog micro-site" (Java servlet and OSGi services in core/bundle, HTL page and clientlib in ui.apps/content, service user and RepoInit in ui.config, Oak index) and audits components, pages, templates, XFs and CFs from content packages into an Excel workbook.
- UI: one singleton tabbed webview "Catalog panel" (Overview, Configure, Audit), a two-view sidebar (Projects, Components), one status bar item, 11 commands. Almost everything about the reactor, Maven deploy, Cloud Doctor, rollback and the sidebar is `VS Code only`; the Configure fields, the Audit inputs and outputs, and the generated micro-site behaviour are what `carries over to an AEM console`.
- History: v1.3.0 (2026-05) then 2.0.0 (2026-07-22, AEMaaCS-only rewrite), a burst of micro-site work on 2026-07-25/29, 2.1.0 (panel consolidation, AMS fixes), then 2.3.0 (page-level audit, dated 2026-10-16 in CHANGELOG). 2.3.0 was never committed on main: it exists only in archive commit `c07a39d` (2026-11-01). There is no 2.2.0.
- Docs drift is real: docs-site still describes a removed "Create Micro-site wizard" and preflight/Doctor gating of VS Code Generate; README, USER_MANUAL and docs-site still place RepoInit under `config.author`; several files still say "AEMaaCS-only". The code and CHANGELOG are the truth (Section 6.3). No TODO/FIXME/XXX/HACK markers exist anywhere.
- Porter traps: the micro-site filter pills are Categories (website folder), not AEM component groups; VS Code Generate is ungated while CLI generate is gated; audit "usage" is `n/a` (not zero) without content packages, and "Template not provided" means no `/conf` definition was supplied, not that the page has no template.

### 1. Product overview

#### 1.1 Identity

| Item | Value | Source |
| --- | --- | --- |
| Display name | `AEM Component Catalog` (earlier: "AEM Component Library Generator"; "Enterprise" was dropped in commit 1cea5fd; USER_MANUAL title and registry.json still say "AEM Component Catalog Enterprise") | `package.json#displayName`, `USER_MANUAL.md`, `registry.json` |
| npm/extension name, publisher, id | `aem-component-library-generator`, `aem-catalog`, `aem-catalog.aem-component-library-generator` (renamed from `pidilite.aem-component-library-generator` in commit 051a450) | `package.json`, git log 051a450 |
| Version | 2.3.0 | `package.json#version` |
| Engine | VS Code `^1.100.0`, Node.js 20+ for source/CLI, `extensionKind: ["workspace"]` | `package.json#engines`, `README.md` |
| Trust and remote | `capabilities.untrustedWorkspaces.supported = "limited"`, `restrictedConfigurations = ["aemComponentLibrary.policyFile"]`, `virtualWorkspaces = false` | `package.json#capabilities`, pinned by `test/security.test.ts` |
| Licence | MIT, see 5.1 | `LICENSE` |
| CLI | `bin: aem-catalog -> ./out/cli.js` | `package.json#bin` |
| Activation | `workspaceContains:pom.xml`, `workspaceContains:*/pom.xml`, `onCommand:` for 10 of the 11 commands (all except `refreshSidebar`), `onView:aemCL.projects`, `onView:aemCL.components` | `package.json#activationEvents` |
| Runtime deps | `adm-zip`, `exceljs`, `fast-xml-parser`, `handlebars` | `package.json#dependencies` |
| Tagline | "Configure, generate, and deploy a browsable component showcase for your AEM as a Cloud Service project." (package description; README says AEMaaCS and AMS) | `package.json#description` |

#### 1.2 Who uses it

- Developers and tech leads on a brand/site reactor: run the Configure tab or the CLI to stand up the catalog. Source: `docs-site/docs/intro.md` ("Who it's for").
- Platform/governance owners: policy preset, Cloud Doctor SARIF in PR code scanning, quality-score trends. Same source.
- CI pipelines: gate on `aem-catalog preflight` and `aem-catalog doctor` exit codes. Same source.
- Audit users (tech leads, architects) auditing one or many reactors across AEMaaCS and AMS to find custom vs OOTB components, duplicates, unused components/templates/XFs/CFs and AEMaaCS compatibility problems. Source: `README.md` "Component audit".
- Micro-site readers: the generated detail page is explicitly split by audience: "For Business & Designers", "For Authors", "For Tech" (`src/templates/scripts.js.hbs#renderDetail`, commit 9ea7958). The catalog was reframed in commit df407b3 as "a designer/business showcase (governance off by default)". Commit b628d2a states `serveOnPublish` exists so "external design agencies can browse it", gated at the edge (sub-domain with basic auth), not by AEM ACLs.
- Multi-brand programmes: the original driver is several independent brand reactors each with its own component library (`docs-site/docs/intro.md` "Why this exists"). The first deployment's customer name was removed from source in 2.1.0 (enforced by `test/config.test.ts`, banned terms `pidilite`, `haisha`).

#### 1.3 Supported platforms

| Platform | Detection rule (verbatim logic) | Source |
| --- | --- | --- |
| AEM as a Cloud Service (`aemaacs`) | Root POM `packaging=pom` with modules, and (`aem-sdk-api` or `aemanalyser-maven-plugin` anywhere in root plus module POMs) OR (modules include `ui.config` and `all` and a `dispatcher`/`dispatcher.cloud` module or folder); rejected when `uber-jar` is present without a Cloud API marker | `src/scanner/projectDetector.ts#isAemCloudReactor` |
| AEM AMS incl. AEM 6.5.x (`ams`) | `uber-jar` or `cq-quickstart-product-dependencies` or `com.adobe.aem` in the POMs, plus a Java module (`core`, `bundle`, `*.core`, `*.bundle`) plus a content module (`ui.apps`, `content`, `*.ui.apps`, `*.content`) | `src/scanner/projectDetector.ts#isAmsReactor` |
| Anything else | Not supported ("Other on-premise setups that do not match either shape are not supported") | `README.md` Requirements |
| Edge Delivery Services | Stub adapter only; detection not wired | `src/scanner/platformAdapter.ts` (`EDS_ADAPTER`), `CHANGELOG.md` 2.1.0 |

- Discovery: workspace root plus one directory below it, sorted by path (`src/scanner/projectDetector.ts#detectAllProjects`).
- Module naming: AEMaaCS `core`/`ui.apps`/`ui.config`/`all` (+ `dispatcher` or legacy `dispatcher.cloud`); AMS may use `bundle`/`content` instead. Both naming conventions are tried regardless of platform (`src/scanner/platformAdapter.ts#AEM_ADAPTER`). `ui.config` and `all` are mandatory for generation on both (`src/core/preflight.ts#checkGenerationPrerequisites`).
- The strings "AEM 6.5 LTS" and "6.5 LTS" appear nowhere in the repo; only "AEM 6.5.x on AMS" and "AEM 6.5 service packs". Java 8 compatibility for 6.5 instances and Gson 2.8.5 are explicit constraints (`test/java-compile.test.ts`, `CHANGELOG.md` 2.3.0 "Gson").
- Cloud Doctor is AEMaaCS-specific (module layout, package separation); on AMS its package-boundary checks are "not recommended" (`docs-site/docs/usage-manual/getting-started.md`).

#### 1.4 End-to-end user flows

**A. Setup (VS Code).**
1. Install: `npm ci`, `npm run quality`, `npm run compile`, `npm run package:vsix`, then `code --install-extension aem-component-library-generator-<version>.vsix` (or Extensions view "Install from VSIX…"). Reload VS Code. Source: `USER_MANUAL.md` section 2, `README.md`.
2. Open the reactor (or a workspace with several). The Activity Bar container "AEM Component Catalog" appears; with no project the Projects view shows the welcome text (2.1).
3. Trust the workspace. Restricted Mode keeps read-only discovery; every write (generate, deploy, rollback) is blocked: `src/commands/projectSelection.ts#requireTrustedWorkspace` message "<action> is disabled until you trust this workspace."; Configure tab replies "Trust this workspace to generate files." (`src/webview/catalogTabs/configureTab.ts#handleGenerate`).
4. Open the Catalog panel: status bar `AEM CL`, the book icon on the Projects view title, the inline book icon on a project row, or command `AEM Component Catalog: Open Catalog Panel`.

**B. Configure.** Configure tab form (2.7). Nothing is written until Generate is clicked. If `.component-library.json` exists the form is populated from it, else from `getDefaults(artifactId)` (`src/webview/panelSelections.ts#loadExistingOrDefault`, `#currentSelections`). There is no JSON editing step: the first Generate writes the file ("It writes sensible defaults on first run — nothing to hand-edit", `README.md`).

**C. Generate.** Three entry points, all ungated by Doctor or full preflight in VS Code, only by `checkGenerationPrerequisites` (reactor recognised, `ui.config`, core/bundle, ui.apps/content, `all` present):
- Configure tab "Generate Micro-site": validates and whitelists the form, merges it into the existing config (never rebuilds from defaults, commit 75e3ef9), saves `.component-library.json`, builds the plan and applies it with a progress notification "Generating component micro-site". No confirmation prompt, `overwriteConflicts` is false. (`configureTab.ts#handleGenerate`, `src/commands/generate.ts#runGeneration`).
- Command `Generate (Use Existing Config)`: seeds defaults if no config exists, builds a plan, shows a modal with counts, optional "Generate Fresh (overwrite my edits)" button when hand-edited conflicts exist, then applies (`src/commands/generate.ts#executeGeneration`).
- Command `Preview Generation Plan`: renders the plan and diffs into a Markdown document without writing (`src/commands/preview.ts#previewCommand`).
- Plan statuses: `create`, `update`, `unchanged`, `conflict`; orphans `remove`, `modified`, `missing` (`src/core/generation.ts#GenerationPlan`). A rollback snapshot is written before any change. Writes are atomic (temp file in `.aem-catalog/tmp`, rename).
- CLI `aem-catalog generate --yes` is different: it runs preflight and Doctor first and refuses on failure unless `--force` (`src/cli.ts#generate`).

**D. Deploy.** "Deploy to Local AEM" (Configure tab button, Overview button, command, project context menu): confirm modal, then a VS Code task running `mvn -B clean install -pl <modules> -am -PautoInstallPackage,autoInstallBundle` (uses `./mvnw` when present). Modules are those of `core`, `bundle`, `ui.apps`, `ui.config` that exist on disk. `ui.content` is never deployed. Host/port are read from root POM `<aem.host>`/`<aem.port>`, defaults `localhost:4502`. Source: `src/commands/deploy.ts#deployLocal`, `src/scanner/platformAdapter.ts#deployableModules`. This is local-dev only; Cloud Manager is outside the extension ("complements rather than replaces Cloud Manager", `docs/ENTERPRISE_OPERATIONS.md`).

**E. Use (the micro-site).**
1. After deploy, open `<output.contentPath>.html` on Author (default `/content/<appId>/component-library.html`); the success message offers "Copy Author Path" (`generate.ts#reportResult`) and the Configure tab status shows the path as a code chip.
2. The page is an HTL page component (extends `core/wcm/components/page/v3/page` by default) whose script fetches JSON from the servlet at `<page>/_jcr_content.components.json` (`src/templates/scripts.js.hbs#getEndpoint`), and renders listing or detail from the URL suffix `<page>.html/<componentName>`.
3. Data comes from the generated servlet/services: an in-memory usage index (nightly crawl plus a one-shot job after activation), a duplicate index, a static catalog JSON written to DAM/content on a schedule, DAM-managed images under `output.assetRoot`, and README text served through `?readme=<name>`. Author-only unless `catalog.serveOnPublish` is true (`docs-site/docs/usage-manual/configuration-and-governance.md`, `CHANGELOG.md` 2.3.0).
4. Authors manage images in the DAM without a deploy (commit aee3a98).

**F. Audit.** Audit tab (place in the flow: after Configure, independent of generation):
1. Choose projects (all selected by default, or the preselected one when opened from a project's context menu).
2. Optionally toggle "Analyze content packages", read the "What to provide" guide, click "Add .zip file(s)".
3. Set the duplicate threshold (30-100, step 5, default 50), click "Run Component Audit".
4. Read the inline results dashboard, click "Export Excel Report" (save dialog) or "Run Again".
5. Headless equivalent: `aem-catalog audit --project <path> [--packages <path> ...] [--threshold n] [--format xlsx|json] [--output file]` (`src/cli.ts#auditMain`). The CLI accepts a zip, a folder of zips or an unzipped package; the VS Code picker accepts `.zip` files only.
- Without packages only components are audited and usage is `n/a`; with packages the page/template/XF/CF sheets are produced (`README.md` "Component audit"). Full detail is in the audit part of this reference.
- There is a second, dead audit path: `src/commands/audit.ts#auditCommand` (QuickPick "Do you want to analyze content packages (ZIPs) for usage data?", folder picker, save dialog `aem-component-audit-<yyyymmdd>.xlsx`, Markdown summary). It is exported but registered nowhere; `extension.ts` maps `aemComponentLibrary.audit` to the Catalog panel's Audit tab.

**G. Governance and CI (optional).** Add `catalogOwner`, `catalogStatus`, `catalogVersion`, `catalogTags` to component `.content.xml`; `aem-catalog init --yes` writes `.component-library.json` and `.aem-catalog-policy.json`; run Doctor (VS Code "(Advanced) Run AEM Cloud Doctor" or CLI) and upload SARIF; commit config, policy and `.aem-catalog-manifest.json`. Doctor "never blocks generation" in VS Code. Source: `README.md`, `docs/ENTERPRISE_OPERATIONS.md`.

#### 1.5 Packaging, release and distribution

| Step | How | Source |
| --- | --- | --- |
| Build | `npm run compile` = `tsc -p ./ --noEmit` (the `check` script) then `node esbuild.mjs`: bundles `src/extension.ts` -> `out/extension.js` and `src/cli.ts` -> `out/cli.js`, `platform node`, `format cjs`, `target node20`, external `vscode`, no minify, no sourcemaps; `out/` is wiped first | `package.json#scripts`, `esbuild.mjs` |
| Watch | `npm run watch` = `node esbuild.mjs --watch` | same |
| VSIX | `npm run package:vsix` = `vsce package`; `vscode:prepublish` re-runs compile; output `aem-component-library-generator-<version>.vsix` in repo root | `package.json`, `README.md` |
| VSIX contents | `.vscodeignore` drops `.vscode`, `.github`, `.aem-catalog`, `node_modules`, `docs-site`, `test`, `coverage`, `docs`, `src/**/*.ts`, config files, maps, `.d.ts`, `sbom.cdx.json`, CODE_OF_CONDUCT, CONTRIBUTING, `registry.json`. Because only `src/**/*.ts` is excluded, `src/templates/*.hbs` and `src/schemas/*.json` ship (templates are read from `../src/templates` relative to `out/`) | `.vscodeignore`, `src/utils/templateEngine.ts#getTemplateDirectory` |
| SBOM | `npm sbom --sbom-format cyclonedx > sbom.cdx.json` | `package.json#scripts.sbom` |
| Release | Push tag `v*` -> `release.yml`: `npm ci`, `quality`, `compile`, `package:vsix`, `sbom`, `sha256sum *.vsix sbom.cdx.json > SHA256SUMS`, `actions/attest-build-provenance@v2` on `*.vsix`, `gh release create <tag> *.vsix sbom.cdx.json SHA256SUMS --generate-notes --verify-tag`, GitHub environment `release` | `.github/workflows/release.yml` |
| Marketplace | Separate, explicitly approved manual step; the workflow "intentionally creates signed artifacts without publishing them automatically". The `vsce` Marketplace upload is not scripted anywhere | `docs/ENTERPRISE_OPERATIONS.md` |
| Docs site | Docusaurus 3.10.2, published to GitHub Pages `https://mayur434.github.io/aem-component-catalog-vs-extension/` by `deploy-docs.yml` on pushes to `main` touching `docs-site/**` | `docs-site/docusaurus.config.js`, `.github/workflows/deploy-docs.yml` |
| Checked-in artifacts | `releases/adobe-commerce-audit-1.0.0.vsix`, `releases/aem-component-library-generator-1.3.0.vsix`, `releases/aem-component-library-generator-2.0.0.vsix`; `registry.json` lists 2.0.0 of this extension and an unrelated "Adobe Commerce Code Audit" 1.0.0. `.gitignore` ignores `*.vsix` except `!releases/aem-component-library-generator-2.0.0.vsix` | `releases/`, `registry.json`, `.gitignore` |
| Versioning | SemVer. Template changes need fixture coverage and a SemVer release; config schema changes need a migration before the schema version changes; breaking config changes need a major version | `docs/ENTERPRISE_OPERATIONS.md`, `CONTRIBUTING.md` |

- unclear: whether `registry.json` is consumed by anything. No source file references it (only `.vscodeignore` excludes it). Its version (2.0.0) is stale against 2.3.0.
- unclear: why the unrelated `adobe-commerce-audit` extension and VSIX live in this repo (added 2026-05-13, commits 61207e8 and 1470bc4).
- unclear: whether the CLI was ever published to npm. `package.json` has `bin` and no `private` flag, `docs-site/docs/intro.md` calls `aem-component-library-generator` an "npm package", but no publish step exists in any workflow.

### 2. Feature inventory

Classification rule used in the "Port" column (this is a judgement, stated so you can override it): `VS Code only` = depends on the local filesystem, Maven reactor, VS Code UI, workspace trust, or the generate-into-source-tree model. `carries over to an AEM console` = content/config/report semantics that remain meaningful when the product runs inside AEM. Micro-site items are marked `carries over to an AEM console (micro-site)`.

#### 2.1 Activity Bar and sidebar (`src/sidebar/treeProviders.ts`)

| Item | Verbatim label / behaviour | Port |
| --- | --- | --- |
| Activity Bar container | id `aemComponentLibrary`, title "AEM Component Catalog", icon `resources/icon.svg` (layers glyph) | VS Code only |
| View "Projects" (`aemCL.projects`) | One row per discovered reactor: label = artifactId, description `<AEMaaCS or AEM AMS> · configured` or `· not configured`, icon `pass` (configured) or `circle-large-outline`. Tooltip `<groupId>:<artifactId>:<version>`, `Platform: …`, root path, `Modules: …`, "Right-click for actions, or use the toolbar button to open the Catalog panel." Children: `Platform: …`, `Group: …`, `Version: …`, `Modules: <n>`, `Java: <package>`, `Config: ✓` or `Config: —`. `contextValue = project` | VS Code only |
| Projects welcome text | "No AEM project detected in this workspace.\nOpen a workspace containing an AEMaaCS or AEM AMS Maven reactor (core/bundle, ui.apps, ui.config) to get started." | VS Code only |
| View "Components" (`aemCL.components`) | No projects: row "No AEM projects found". One project: components listed directly; several: one node per project. Scan failure row "Scan failed"; zero components "No components found". Summary row `<n> components · <m> categories`, or `<n> components · quality <avg>/100` only when `features.qualityScore` is true. Group nodes `<shortGroup> (<count>)` sorted by count desc (short group = text after the last `- `). Component rows: title, icon `symbol-class` (has dialog) or `symbol-interface`, description = status (`unset` if none) or `<score>/100 · <status>` when quality is on; click opens the component's `.content.xml` via `vscode.open`. Tooltip lists Resource Type, Super Type, Container, Dialog, README, Thumbnail, Layouts, Owner (`unowned`), Status, Version, Quality score and grade | VS Code only (the component facts carry over as catalog data) |
| View title buttons | `Open Catalog Panel` (book, on Projects, `navigation@1`), `Refresh Sidebar` (refresh, on both views, `navigation@2`) | VS Code only |
| Project context menu (`viewItem == project`) | inline: Open Catalog Panel; group `1_generate`: Configure & Generate Micro-site, Generate (Use Existing Config), Preview Generation Plan; `2_deploy`: Deploy to Local AEM; `3_audit`: AEM Component Audit; `9_advanced`: Roll Back Last Generation, (Advanced) Run AEM Cloud Doctor, (Advanced) Export Redacted Support Bundle. `Scan Components` is in no menu (palette only) | VS Code only |
| Auto refresh | On workspace-folder change and after every panel action (`extension.ts#refreshAll`) | VS Code only |

The sidebar was deliberately reduced to pure navigation in 2.1.0: the flat "Actions" list was removed (`CHANGELOG.md` 2.1.0).

#### 2.2 Status bar (`src/extension.ts#activate`)

`$(layers) AEM CL`, right aligned priority 100, tooltip "AEM Component Catalog", click runs `aemComponentLibrary.openCatalog`; shown only when at least one project is detected, re-evaluated on workspace-folder change. `VS Code only`.

#### 2.3 Commands (`package.json#contributes.commands`, handlers in `src/extension.ts` and `src/commands/*`)

All commands have `enablement: workspaceFolderCount > 0` except Refresh Sidebar. Context-menu invocations pass a tree item; `extension.ts#rootOf` normalises it to a project root.

| Command id | Title (verbatim) | Icon | Behaviour | Port |
| --- | --- | --- | --- | --- |
| `aemComponentLibrary.openCatalog` | AEM Component Catalog: Open Catalog Panel | `$(book)` | Opens or reveals the panel on Overview | VS Code only (panel shell) |
| `aemComponentLibrary.configure` | AEM Component Catalog: Configure & Generate Micro-site | `$(rocket)` | Opens the panel on Configure (preselecting the project) | carries over to an AEM console (as the Component Inventory Setup console) |
| `aemComponentLibrary.deployLocal` | AEM Component Catalog: Deploy to Local AEM (core/bundle, ui.apps, ui.config) | `$(cloud-upload)` | Maven deploy, see 1.4 D | VS Code only |
| `aemComponentLibrary.generate` | AEM Component Catalog: Generate (Use Existing Config) | `$(play)` | Prompted generation, see 1.4 C | VS Code only |
| `aemComponentLibrary.preview` | AEM Component Catalog: Preview Generation Plan | `$(eye)` | Markdown doc `# Generation Plan`, one `## <STATUS> — <path>` section per changed file with reason and diff; "All generated artifacts are up to date." | VS Code only |
| `aemComponentLibrary.scan` | AEM Component Catalog: Scan Components | `$(search)` | Markdown `# Component Governance Report — <artifactId>`: Components, Groups, Average quality, a table (Score, Status, Owner, Dialog fields, Model/Exporter, Usages, Component, Missing) and a Groups list. Palette only | VS Code only (data carries over) |
| `aemComponentLibrary.refreshSidebar` | AEM Component Catalog: Refresh Sidebar | `$(refresh)` | Refreshes both trees | VS Code only |
| `aemComponentLibrary.doctor` | AEM Component Catalog: (Advanced) Run AEM Cloud Doctor | `$(shield)` | Markdown report, toast `AEM Cloud Doctor passed/failed · <n> errors · <n> warnings.` with button "Export SARIF" (save dialog `aem-cloud-doctor.sarif`) | VS Code only |
| `aemComponentLibrary.rollback` | AEM Component Catalog: Roll Back Last Generation | `$(history)` | Modal "Restore every file from the most recent generation transaction?", detail "The rollback itself is recorded in the local enterprise audit log.", button "Roll Back"; toast "Rolled back generation transaction <id>." | VS Code only |
| `aemComponentLibrary.exportSupportBundle` | AEM Component Catalog: (Advanced) Export Redacted Support Bundle | `$(export)` | Save dialog (default `aem-catalog-support.json`, save label "Export Redacted Support Bundle"); toast "Redacted AEM component catalog support bundle exported." | VS Code only |
| `aemComponentLibrary.audit` | AEM Component Audit: Generate Tech Audit Report (AEMaaCS & AMS) | `$(checklist)` | Opens the panel on Audit | carries over to an AEM console (as the Content Analysis console, parked) |

Removed commands (history): `aemComponentLibrary.openDashboard` (replaced by `openCatalog`, 2.1.0), `createMicrosite`, `init`, `update` (removed 2026-07-26 in 1cea5fd: 13 -> 9 commands; `init`, `preflight`, `remediate`, `unlock` survive only in the CLI, `USER_MANUAL.md` section 4).

#### 2.4 Settings, schema validation, trust (`package.json#contributes`)

| Item | Detail | Port |
| --- | --- | --- |
| `aemComponentLibrary.policyFile` | string, default `.aem-catalog-policy.json`, "Workspace-relative enterprise policy file used by AEM Cloud Doctor." Restricted in untrusted workspaces | VS Code only |
| `aemComponentLibrary.showInformationFindings` | boolean, default `true`, "Show informational findings in Cloud Doctor reports." | VS Code only |
| `jsonValidation` | `**/.component-library.json` -> `src/schemas/component-library.schema.json`; `**/.aem-catalog-policy.json` -> `src/schemas/aem-catalog-policy.schema.json` | VS Code only (the config model carries over) |
| Persisted files | `.component-library.json` (desired config, schema v2, v1 auto-migrated in memory), `.aem-catalog-policy.json`, `.aem-catalog-manifest.json` (ownership hashes, commit it), `.aem-catalog/` (backups, `audit.jsonl`, lock, tmp; Git-ignored) | VS Code only |

#### 2.5 Catalog panel shell (`src/webview/catalogPanel.ts`)

| Item | Detail | Port |
| --- | --- | --- |
| Panel | `createWebviewPanel('aemCatalogPanel', 'AEM Component Catalog', ViewColumn.One, { enableScripts: true, retainContextWhenHidden: true })`; singleton (`currentPanel`); second open reveals it and posts `{ tab: '_shell', type: 'activateTab', activeTab }` | VS Code only |
| Header | eyebrow "AEM COMPONENT CATALOG", h1 "Component Catalog", subtitle "Configure, generate, deploy, and audit your team's component showcase." | VS Code only |
| Tabs | `tablist` "Catalog sections": buttons "Overview", "Configure", "Audit" (ids `tabbtn-*`, panels `tab-*`) | VS Code only |
| Security | CSP `default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-<random 18 bytes b64>'`; all CSS/JS inlined; no `asWebviewUri`; `acquireVsCodeApi()` called exactly once; each tab script wrapped in `(function(vscode){...})(vscode)`; every outgoing message carries `tab`; projects referenced by `projectId` = first 16 hex chars of SHA-256 of the root path, never a raw path | VS Code only |
| Message routing | `msg.tab` in `overview`/`configure`/`audit`; after every handled message the shell pushes `{ tab: 'overview', type: 'refreshHtml', bodyHtml }` (re-scan + Doctor for every project) and calls the sidebar refresh. Messages without a string `tab` are dropped | VS Code only |
| Theme | Colours come from `--vscode-*` CSS variables; `prefers-reduced-motion` honoured | VS Code only |

#### 2.6 Overview tab (`src/webview/catalogTabs/overviewTab.ts`)

| Control | Verbatim label | What it does / default | Port |
| --- | --- | --- | --- |
| Summary metrics | "Projects", "Configured" (`<configured>/<projects>`), "Components", "Categories" | Totals over all discovered projects (`aria-label` "Workspace summary") | `VS Code only` for Projects/Configured; Components and Categories counts carry over as a catalog summary |
| Project card header | eyebrow = groupId, h2 = artifactId, path line, badge "Configured" or "Not configured yet" | "Configured" = `.component-library.json` exists | VS Code only |
| Stats line | `<n> component(s) · <m> categor(y/ies)` | from `scanComponents` | carries over to an AEM console |
| Button "Configure & Generate" | `data-action=openConfig` | Switches to Configure tab and posts `selectProject` (no command executed) | VS Code only (navigation) |
| Button "Deploy to Local AEM" | `data-action=deployLocal` | Executes `aemComponentLibrary.deployLocal` with the project root | VS Code only |
| Button "Preview plan" | `data-action=preview` | Executes `aemComponentLibrary.preview` | VS Code only |
| Disclosure "Advanced — rollback, Cloud Doctor, support bundle" | native `<details>` | Collapsed by default | VS Code only |
| Buttons in Advanced | "Roll back last generation", "Run Cloud Doctor", "Export support bundle" | Execute `rollback`, `doctor`, `exportSupportBundle` | VS Code only |
| Cloud Doctor list (inside Advanced) | "Cloud Doctor" with `<n> error(s) · <n> warning(s)` or "All clear"; items "PASS" / "No Cloud Doctor findings" when none; on load failure a synthetic `catalog.config` error "Dashboard data could not be loaded" | First 8 findings as `<SEVERITY> title ruleId` | VS Code only |
| Component detail table (inside Advanced) | Heading "Component detail" with "showing 100 of <n>" or "<n> total"; columns "Resource type", "Owner", "Status", "Quality"; empty row "No components discovered." | Owner default `unowned`, status default `unset`; score class `good` >= 90, `warn` >= 70, else `bad`; first 100 components only | Table carries over only if quality/governance is in scope |
| Empty state | "No AEM project found" / "Open a workspace containing an AEMaaCS or AMS project with core, ui.apps, and ui.config modules." | `id=ov-noproject`, `role=alert` | VS Code only |
| Click guard | (none, behaviour) | Button is disabled for 3 s after a click | VS Code only |

Allowed `action` values (allow-list): `deployLocal`, `preview`, `doctor`, `rollback`, `exportSupportBundle`, `openConfig`; `projectId` must match `^[a-f0-9]{16}$` (`overviewTab.ts#isOverviewMessage`).

#### 2.7 Configure tab (`src/webview/catalogTabs/configureTab.ts`, `src/webview/panelSelections.ts`)

Messages: `generate`, `detectTheme`, `deploy` in; `detected`, `deployStarted`, `result`, `selectProject` out.

| Control | Verbatim label | Behaviour and default | Port |
| --- | --- | --- | --- |
| Empty state | "No AEM as a Cloud Service project was found in this workspace." (stale wording, AMS is supported) | shown when no project | VS Code only |
| Project select | "Project" | Hidden when only one project; preselected from the context menu or Overview | VS Code only |
| Brand name | "Brand name", placeholder `Acme`, max 40, help "Shown as the hero prefix — e.g. “Acme Component Catalog”." | Default = existing `hero.titlePrefix` if different from artifactId, else `prettyBrand(artifactId)` (first `-` segment capitalised, `acme-component-library` -> `Acme`). Drives `hero.badge`, `hero.titlePrefix`, `hero.footerText`, `hero.description` | carries over to an AEM console |
| Catalog title | "Catalog title", placeholder `Component Catalog`, max 80 | Default = `output.pageTitle`. Sets `output.pageTitle` and `hero.titleHighlight` | carries over to an AEM console |
| Title presets | pills "Component Catalog", "Design System", "Component Library", "UI Library", "Pattern Library" | Click fills the title (`TITLE_PRESETS`) | carries over to an AEM console |
| Description | "Description (optional)", placeholder "Auto-filled from the brand name…", max 240 | If blank: `Browse the <brand> component library — every component, grouped by category, with examples and authoring options.` | carries over to an AEM console |
| Theme / Detect | heading "Theme", button "Detect from workspace" (shows "Scanning…") | Scans clientlib CSS/LESS/SCSS under the ui.apps/content `jcr_root` (skips dot-folders and `clientlib-componentlibrary`; depth <= 12, <= 800 files, budget 400 files read): colours on CSS variables whose name contains primary, brand, accent, theme, secondary or highlight weigh 6, any hex weighs 1; keeps saturation > 0.18 and lightness 0.12-0.9; top 8; hint "Found <n> brand color(s) in your clientlib CSS — shown with a dashed outline." or "No brand colors detected in the workspace clientlib CSS." | VS Code only (reads the source tree) |
| Colours | "Primary", "Accent", "Background" swatch rows + native colour picker ("Custom <key> color") | Swatches: primary `#03438E #0A66C2 #005289 #1D6B3F #7A1F2B #452B6D #00767B #1E1E1E`; accent `#4CADE9 #00ABE8 #FFD700 #4CAF50 #FF7043 #9C27B0 #26C6DA #F4A62A`; background `#F4F7FB #FFFFFF #F5F5F7 #0F1115 #1E1E1E #FAF6EF`. Must match `^#[0-9a-fA-F]{6}$` else the existing value is kept. Derived: `primaryLight` = lighten 0.08, `primaryDark` = darken 0.2, `primaryDeeper` = darken 0.4, `accentHover` = darken 0.12. `gold`, `sky`, `font`, `fontFallback` are not editable here | carries over to an AEM console |
| Preview | "Preview" mini hero (badge, title, "Browse components" button), luminance-aware text colour | live | carries over to an AEM console |
| Sub-category (fallback) | heading "Sub-category (fallback)", label "Use this property when a component defines it…", placeholder `catalogSubCategory`, max 60, help "…otherwise it falls back automatically to the component's componentGroup." | Default `catalogSubCategory`; must match `^[a-zA-Z_][a-zA-Z0-9:_-]*$` else previous value kept. Sets `taxonomy.subCategoryProperty` | carries over to an AEM console |
| Site domains | heading "Site domains"; columns "Content root (under /content)", "Production domain", "Stage domain", "Path to strip"; per-row "Remove"; "+ Add site"; long help text explaining content-root vs category and dispatcher rewrites | Rows pre-seeded from `taxonomy.categoryLabels` keys when `siteDomains` is empty (so none appear if `categoryLabels` is `{}`, the default). Sanitising: category must match `^[a-zA-Z0-9._-]+$` and be unique else the row is dropped; domain must match `^https?://.+` else blanked; path must be absolute, no whitespace or `<>&"'` else blanked. Empty array = no SiteDomainService generated. Placeholders `e.g. mysite (the /content root)`, `https://www.example.com`, `https://stage.example.com`, `/content/<category>` | carries over to an AEM console |
| Features | heading "Features"; toggles (role `switch`): "Search bar" / "Full-text search across components"; "Category filters" / "Filter pills by website/category"; "Screenshot lightbox" / "Zoomable layout previews"; "Code snippets" / "Copy-ready HTL usage"; "README docs" / "Render component READMEs"; "Relationships" / "Super-type siblings on detail pages"; "Accessibility notes" / "A11y guidance section"; "Dark mode" / "Dark theme toggle in the site" | Keys `search`, `groupFilters`, `lightbox`, `codeSnippets`, `readme`, `dependencyGraph`, `accessibility`, `darkMode`. Defaults: all true except `darkMode` false | carries over to an AEM console |
| Governance (optional) | sub-block "Governance (optional)": "Quality metrics" / "Adds a quality score badge to every card — most showcases skip this" | Key `qualityScore`, default false; when true adds quality strip and Status/Owner/Quality facets to the micro-site | carries over to an AEM console |
| Button "Deploy to Local AEM" | ghost button | Posts `deploy`; status "Deploy started — confirm the prompt; watch the terminal + toast." or "Could not start deploy." | VS Code only |
| Button "Generate Micro-site" | primary button | Status "Generating…"; success `✓ Generated · <created> created · <updated> updated. Next: deploy, then open <contentPath>.html`; errors shown in red | VS Code only (the act of writing source files); the config it saves carries over |
| Generate side effects | n/a | `output.servletPackage = project.javaPackage` always; text sanitised by `safeLine` (strips `< > & " ' { }`, collapses whitespace); `features.*` set to `=== true` for the 9 keys; `taxonomy.siteDomains` replaced by the sanitised rows; all other config fields untouched (`catalog.*`, `governance.*`, `taxonomy.categoryLabels`, ...). Result message does not report the `removed` count | VS Code only |

#### 2.8 Audit tab (place only; details live in the audit part)

Entry points: command `AEM Component Audit: Generate Tech Audit Report (AEMaaCS & AMS)`, project context menu, Audit tab button. Controls that matter to the feedback items in 4.2: card "Projects" (with "Select all" / "Deselect all" when > 1 project), card "Content Packages" with badge "Optional" and switch "Analyze content packages", the `.cp-guide` block ("What to provide", "How to get them"), button "Add .zip file(s)", card "Configuration" with slider "Duplicate detection threshold" (30-100, step 5, default 50), button "Run Component Audit", results banner "AUDIT RESULTS" with "Run Again" and "Export Excel Report". Source: `src/webview/catalogTabs/auditTab.ts#auditBodyHtml`. Branding leftovers: "Prepared by DEPT", save dialog "Save DEPT Audit Report", default file `dept-aem-audit-<yyyymmdd>.xlsx`, `excelReporter.ts` sets `workbook.creator = 'DEPT — AEM Component Audit'`; the CLI default is `aem-component-audit-<date>.xlsx`. Do not carry the DEPT branding over.

#### 2.9 Generated micro-site UI (`src/templates/body.html.hbs`, `scripts.js.hbs`, `styles.css.hbs`)

All `carries over to an AEM console (micro-site)` unless noted.

| Area | Verbatim labels and behaviour |
| --- | --- |
| Shell | Sticky top bar (`<titlePrefix> <titleHighlight>`, fades in on scroll); hero with badge, h1, description, stats "Components" and "Categories" plus `hero.stats` entries; loading text "Discovering components…"; footer = `hero.footerText` |
| Search | Input aria-label "Search components", placeholder "Search components… (press / to focus)"; scope select "All" or "Authoring options" (matches the dialog field labels and names carried on each card as `data-fields`); all typed words must match, whole-word typo tolerance, best match first, debounced; Escape clears only inside the search box |
| Sort | Label "Sort", options "Latest updated" (`updatedAt`), "Most used" (selected, default), "Name (A–Z)"; also `?sort=` URL state |
| Filter pills | "All `<count>`", "★ Favorites", then one pill per Category with count; when more than 8 categories only the 6 biggest get pills and the rest go into a button `<n> more ▾` that opens a searchable, scrollable menu ("Filter `<n>` groups…", "No matching groups"); the chosen category shows on the button; `?category=` URL state, unknown category ignored |
| Facets and metrics | Only when `features.qualityScore`: selects "Status", "Owner", "Quality" (options "Any", "Ready (≥70)", "Needs work (<70)"), button "Reset"; chips "Avg quality", "Documented", "Governed", "Authorable" |
| Results bar | "Showing N of M components" when any filter is active |
| Listing | Sections Category -> Sub category with counts; cards with favourite star (aria-label "Add to favorites", stored per catalog in localStorage), thumbnail or placeholder icon, title, sub-category badge, description (fallback sentence derived from group or type when empty), meta `Category › Sub category`, usage "N page(s)" or "Unused", "Also in N categories", "N example(s)". Empty state "No components found" / "Try adjusting your search or filter criteria."; error state "Unable to load components"; stale banner "Component definitions in this catalog were last generated N days ago. Newly deployed components may be missing until the next run." (shown from 7 days) |
| Detail | Breadcrumb "Component Library" > title; category badge; title; description; deprecation banner "Deprecated" + note (default "This component is deprecated and should not be used in new pages.") when status is `deprecated`; "Preview" carousel (prev/next, dots, counter, caption with type badge, lightbox when enabled; images ordered desktop, mobile, then alphabetical) |
| Detail: For Business & Designers | "Overview" rows: Category, Sub category, Used on, Authoring options, Example images, Resource type, Owner, Status, Version, Tags, Quality, Last updated, Created; card "Where it’s used" with "View all pages" opening a filterable modal ("Filter pages…") |
| Detail: For Authors | "Authoring options" list with a `required` tag, or "No configurable options — this component renders as-is." |
| Detail: For Tech | "Duplicate Components" ("Structurally identical to"), "Relationships" ("Built on the same core component", "Variants in other categories"), "Inheritance Chain", code blocks "HTL Usage" and "Content XML" with "Copy" (when `codeSnippets`), README ("Loading documentation…" / "Documentation not available."; when `readme`) |
| Shortcuts modal | `/` Focus search; `Esc` Clear search / close modal; `↑ ↓` Navigate cards; `Enter` Open focused card; `f` Toggle favorites filter; `?` Show this help |
| Accessibility | Dialogs trap and restore focus and keep `aria-hidden` in step; `aria-pressed` on filters; announced result count; keyboard carousel; `prefers-reduced-motion` honoured |

#### 2.10 CLI (`src/cli.ts#help`, `README.md`, `USER_MANUAL.md` section 10) - `VS Code only` as a delivery vehicle, same engine

`init` (needs `--yes`), `doctor`, `preflight` (exit 1 if blocked), `remediate [<id>]` (list/preview, apply with `--yes`), `unlock`, `scan`, `plan`, `generate` (needs `--yes`), `rollback` (needs `--yes`), `support`, `audit`, `templates`, `version`. Options `-p/--project`, `--policy`, `--format pretty|json|sarif|csv`, `-o/--output`, `-y/--yes`, `--force`, `-h/--help`; audit adds `--packages` (repeatable), `--threshold 0-100` (default 50), `--format xlsx|json`. The help banner still prints "AEM Component Catalog Enterprise CLI 2.0.0".

### 3. Glossary

| Term | Meaning as used in the code and UX | Source |
| --- | --- | --- |
| AEMaaCS | AEM as a Cloud Service; primary target; generated output must also compile against the SDK API | `README.md`, `CONTRIBUTING.md` |
| AMS | AEM as a Managed Service; in this project the label for "AEM 6.5.x reactors" (`uber-jar`/`cq-quickstart` marker). UI label "AEM AMS" | `projectDetector.ts#isAmsReactor` |
| reactor | The root Maven `pom.xml` with `packaging=pom` and its modules; one reactor = one "project" in the UI | `projectDetector.ts` |
| module names | `core` (AMS `bundle`) Java; `ui.apps` (AMS `content`) code package; `ui.config` OSGi/RepoInit; `ui.content` authored content (never written or deployed); `all` aggregator; `dispatcher` / legacy `dispatcher.cloud` | `platformAdapter.ts`, `preflight.ts` |
| `appId` | Artifact/site identifier from the reactor; seeds every default (package, clientlib category, content path, service user, index prefix) | `src/config/defaults.ts#getDefaults` |
| catalog / micro-site | The generated browsable component showcase (HTL page + servlet + clientlib), default path `/content/<appId>/component-library` | `defaults.ts` (`output.contentPath`) |
| Catalog panel | The single tabbed VS Code webview (Overview / Configure / Audit) | `catalogPanel.ts` |
| Category | First path segment under `components.root` (the website/brand folder); displayed through `taxonomy.categoryLabels`, auto-prettified if unmapped (`mysite` -> `Mysite`). The filter pills are Categories | `docs-site/.../configuration-and-governance.md`, `scripts.js.hbs#renderListing` |
| Sub Category | Value of the property named by `taxonomy.subCategoryProperty` when present, else the AEM `componentGroup` | same |
| `componentGroup` ("group") | The AEM component-group string on `cq:Component`; `components.groups.exclude` defaults to `['.hidden']` | `defaults.ts` |
| structural components | `container`, `responsivegrid`, `parsys`, `page`, `xfpage`, `structure`, `root`, or super type containing the listed tokens; hidden from the catalog | `defaults.ts` (`components.exclude`) |
| proxy component | A project component whose `sling:resourceSuperType` points at an OOTB (Core/foundation) component. Audit: `proxied` ("Proxied (Pure)") when it adds nothing, `proxied-customized` ("Proxied + Customized") when it carries a custom dialog, HTL, clientlib, editConfig or design dialog. In the usage crawl, proxies are followed through up to 6 `sling:resourceSuperType` levels (site -> brand -> library) | `componentClassifier.ts`, `CHANGELOG.md` 2.3.0 |
| OOTB | Out-of-the-box: resource types starting with prefixes such as `core/wcm/components/`, `wcm/foundation/components/`, `foundation/components/`, `cq/`, `granite/ui/components/`, `dam/` (full list in `OOTB_PREFIXES`). Audit label "Pure OOTB" | `componentClassifier.ts` |
| Pure Custom | Audit classification `custom`: no OOTB ancestor | `excelReporter.ts#classificationLabel` |
| legacy / deprecated foundation component | `foundation/components/*` and listed `wcm/foundation/components/*` names; "still resolvable on AEM 6.5, absent or unsupported on AEMaaCS"; shown on Unresolved References as "Deprecated foundation component" | `componentClassifier.ts#isLegacyResourceType`, `excelReporter.ts#addUnresolvedSheet` |
| overlay | A component under `/apps` using a `/libs`-style resource type (OOTB overlay); flagged for AEMaaCS | `types.ts#AuditComponent.isOverlay` |
| content package | A CRX package zip (or folder of zips, or unzipped `jcr_root`) exported from CRX Package Manager with filters `/content/<site>` and/or `/conf/<site>`; embedded sub-packages (nesting depth 2) and wrapping folders are read; limits 1.5 GiB per zip, 25 MiB per entry | `fileVaultSource.ts`, `auditTab.ts` guide |
| FileVault / `jcr_root` / `_jcr_content` | Package on-disk layout; `_jcr_content` folder names are decoded to `jcr:content` | `jcrPaths.ts`, `CHANGELOG.md` 2.3.0 Fixed |
| XF / CF / CF model | Experience Fragment (`/content/experience-fragments`), Content Fragment (`/content/dam`), Content Fragment model (`/conf/**/settings/dam/cfm/models`) | `README.md` audit table |
| editable vs static template | Editable (`cq:Template` under `/conf`) vs legacy static (`/apps/**/templates`); static still in use is a high-impact finding | `types.ts#TemplateRecord.kind`, `auditEngine.ts` |
| policy | Template content policy (`/conf/**/policies`) controlling allowed components; "policy-allowed" per component. `rep:policy` ACL nodes under `/conf/**/templates` are not templates | `CHANGELOG.md` 2.3.0 |
| structure / initial components | Template structure and initial-content components listed on the Templates sheet | `excelReporter.ts#addTemplatesSheet` |
| usage / Unused / `n/a` | Without content packages usage is `n/a` ("Unused (no content)" tile, status `unknown`), never zero. With packages: `Heavy` (>= 10 instances), `Moderate` (>= 3), `Light`, `Via proxies`, `UNUSED` | `excelReporter.ts#usageStatusLabel`, `auditTab.ts` |
| Via Proxies | Usage Analysis column: instances of components that inherit from this one via `sling:resourceSuperType`; such components are no longer reported unused | `types.ts#indirectUsageCount` |
| coverage | `usageCoverage` per project: its component "sites" (first segment) versus site roots found in the content packages. `Full` (all sites covered), `Partial`, `Missing`, or "No Packages". Columns Project, Sites, Coverage, Covered Sites, Pages Found, Missing Sites | `auditEngine.ts#buildUsageCoverage`, `auditTab.ts` |
| unresolved | A reference content makes that nothing audited defines: a resource type ("Component not defined in project", "Deprecated foundation component") or a template ("Template not provided"). Sheet "Unresolved References"; every using page is listed | `excelReporter.ts#addUnresolvedSheet` |
| Template not provided | A page's `cq:template` path that matches no template definition found in the audited projects' checked-in `jcr_root` or the supplied packages (typically because the `/conf/<site>` package was not supplied). Its structure and policies are not analysed and it cannot be marked used/unused. It is not "page has no template" (that is counted separately as "with no template") | `contentAnalyzer.ts#finalize` (`unresolvedTemplates`), `excelReporter.ts#addTemplatesSheet` |
| duplicate / similarity / threshold | Pairs of components with the same base name compared by SHA-256 of normalised files; similarity = matching hashes / unique files x 100; pairs >= threshold reported; recommendations `merge`, `keep-separate`, `remove-duplicate`; `canonical` = the better-used one to keep. Versioned folders (`teaser/v1`, `v2`) are grouped by base name | `duplicateDetector.ts`, `types.ts#DuplicateMatch`, `auditTab.ts` derivation box |
| cross-site reuse | Same leaf component name in several sites; "Identical" or `<n>%` | `auditTab.ts` |
| Sling Model / exporter | Java `@Model` class bound to a component resource type; `@Exporter` JSON; found through resource type, constants, several per file, or `data-sly-use` | `CHANGELOG.md` 2.3.0 |
| Core Component model override | A project Sling Model overriding/extending a Core Component model ("Core Model Overrides" vs "Using OOTB Model") | `types.ts#coreModelOverride` |
| dialog / inherited dialog / classic dialog | Granite `_cq_dialog`; dialog inherited via super type; classic UI `cq:Dialog`/`xtype` (unsupported on AEMaaCS). "Authoring options" in the micro-site = dialog fields | `types.ts` |
| Oak index | Lucene property index on `sling:resourceType` backing the usage crawl; name `<2-5 char prefix>.componentUsage-custom-<n>`; delivered in the ui.apps code package under `_oak_index/` (FileVault mangles `oak:index`); new default `-custom-2`, legacy `-custom-1` kept unchanged | `defaults.ts`, `generated-artifacts.md` |
| RepoInit | Sling repository-initializer script in an OSGi factory config that creates the service user and read ACLs (principal-based, not on the immutable `/apps` tree) | commit 5a7b02e |
| service user / subservice | `<appId>-componentlibrary-service`, subservice `component-library`, mapped to bundle `<appId>.core`; collides with the archetype's `<appId>-service` if reused | `defaults.ts`, `CHANGELOG.md` 2.3.0 |
| author-only / `serveOnPublish` | Servlet returns 404 outside the `author` run mode unless `catalog.serveOnPublish` is true (default false); dispatcher allow rules are generated only then | `defaults.ts`, commit b628d2a |
| static catalog JSON / "snapshot" | The scheduled `CatalogGeneratorService` writes `components-catalog.json` to DAM (fallback `/content`); the servlet overlays live usage, duplicates and DAM images on it. The page warns when "the static snapshot is more than a week old". "Snapshot" also means the rollback snapshot of a generation transaction, and (git) the archive commit `c07a39d` | `README.md`, `CHANGELOG.md`, `scripts.js.hbs#staleNotice` |
| usage crawl / usage index | Nightly (`catalog.usageCron` 02:00) plus one-shot job after activation: page counts per component from published pages | `defaults.ts`, `CHANGELOG.md` |
| `requirePublishedUsage` | Opt-in to hide components with zero published usage (default false); fails open when the environment has no usage data | commits 0382189, 32ad473 |
| quality score / grade | Weights: Author dialog 25, README 20, Thumbnail 15, Owner 15, Lifecycle status 15, Version 10; shown in the micro-site only if `features.qualityScore` | `USER_MANUAL.md` section 6 |
| governance metadata | `catalogOwner`, `catalogStatus` (`draft`/`active`/`deprecated`), `catalogVersion`, `catalogTags` on `.content.xml` (property names configurable) | `README.md` |
| Cloud Doctor / policy preset | Validator with rules `aemaacs.*`, `catalog.*`, `component.*`; severities `error`/`warning`/`info`/`off`; presets `recommended-aemaacs`, `strict-aemaacs`; SARIF output | `docs/POLICY_REFERENCE.md` |
| preflight / remediation / generation lock | Side-effect-free readiness checks, reviewable fixes (backups in `.aem-catalog/remediation-backups/`), and a per-project write lock with stale-lock reclaim (`aem-catalog unlock`) | `USER_MANUAL.md` section 4a |
| ownership manifest | `.aem-catalog-manifest.json`: relative path -> SHA-256 of what the tool wrote; a file without a matching hash is a `conflict` and preserved | `docs/ARCHITECTURE.md` |
| conflict / orphan / "Fresh" | `conflict` = existing unowned or hand-edited target; orphan = previously generated file the new config no longer produces (`remove` when untouched, `modified` when hand-edited, `missing`); "Fresh (overwrite my edits)" / CLI `--force` overwrites conflicts and removes modified orphans | `generation.ts`, `commands/generate.ts` |
| Workspace Trust | VS Code mode; untrusted = read-only discovery, writes blocked | `projectSelection.ts` |
| SBOM / provenance | CycloneDX file and GitHub build attestation produced on release | `release.yml` |
| EDS | Edge Delivery Services; stub adapter only | `platformAdapter.ts` |
| DAM image folder (`assetRoot`) | `/content/dam/<appId>/catalog/<component-relative-path>/` with `thumbnail.*` for the card and other images for the carousel; author-managed, never written by generation | `defaults.ts`, commit aee3a98 |

### 4. Requirements and decisions history

#### 4.1 Chronology

| Date | Version / commit | Decision or requirement | Source |
| --- | --- | --- | --- |
| 2026-05-12 | `c73f1b7`, `2bf7f0f`, `30fdca2`, `4f3d8cc` | Initial "AEM Component Library Generator"; VSIX 1.3.0 and `registry.json` added for marketplace distribution | git log, `releases/` |
| 2026-05-13 | `61207e8`, `1470bc4` | Unrelated "Adobe Commerce Code Audit" 1.0.0 added to registry (unclear why) | git log, `registry.json` |
| 2026-07-22/23 | 2.0.0, `265882b` | Enterprise rewrite: AEMaaCS-only discovery and package validation, Cloud Doctor and policy presets, scoring, planned/atomic/rollback-able generation, author-only RepoInit and runtime, CSP dashboard with Workspace Trust, headless CLI, support bundle, SBOM and provenance. Config schema v2 (v1 auto-migrated), manifest v2, minimum VS Code 1.100. Removed: AEM 6.5 and AMS detection, generators, templates, docs | `CHANGELOG.md` 2.0.0 |
| 2026-07-25 | `f5f5b15` | Two-level taxonomy: Category (website folder) + Sub Category (`catalogSubCategory` property else `componentGroup`); pills become Categories; label "Groups" -> "Categories" | git log |
| 2026-07-25 | `1872056` | Guided "Create Micro-site" wizard (Back/Next/Cancel), preflight, detect-and-guide remediation, generation lock, facets/metrics, relationships, CLI `preflight`/`remediate`/`unlock` | git log |
| 2026-07-25 | `465126f`, `28c9305` | Doctor's Dispatcher check demoted to a warning rule, then dropped: the tool only generates an author-only micro-site and "a shared component library ... legitimately ships no dispatcher module" | git log |
| 2026-07-25 | `506ce78` | Refocus on micro-site generation: Generate is ungated (no Doctor, no preflight); visual Configure & Generate panel replaces the wizard (wizard files deleted). Selections validated and whitelisted server-side | git log |
| 2026-07-25 | `5551c9d` | Config panel v2 after "UX feedback that the panel was too limited": free-text title with presets as chips, Description, sub-category as a fallback property, colour pickers, Background, theme auto-detect | git log |
| 2026-07-25 | `38c3edd`, `550141f`, `a4eea2b` | Local deploy limited to core, ui.apps, ui.config (never ui.content); generation self-heals FileVault filter coverage for generated `/apps` paths using roots one level under `/apps/<appId>` | git log |
| 2026-07-25 | `f9b19a0`, `5e6cb6d` | Page extends `core/wcm/components/page/v3/page` (configurable `output.pageSuperType`) so it renders without a base page; node-level read ACL on components/clientlibs | git log |
| 2026-07-25 | `df407b3`, `1d2f00b` | Catalog reframed as designer/business showcase; `features.qualityScore` default false; "Brand name" field | git log |
| 2026-07-25 | `aee3a98`, `409b41c`, `a4e9e5b`, `b7507b5` | DAM-managed images (`output.assetRoot`); compact carousel; compact hero, sticky bar, mobile fixes | git log |
| 2026-07-25 | `aabd004`, `cac9ced`, `9cd5882`, `a49f6dd`, `0efb80a`, `9992958`, `0382189`, `8c0c199` | Usage index and "Where it's used" modal; sort (default most used); proxies resolved through `sling:resourceSuperType`; structural components excluded; only published pages counted; reuse chip; opt-in `requirePublishedUsage`; `ReplicationStatus` API | git log |
| 2026-07-26 | `ad28fa0` | Oak index via RepoInit for the usage query (superseded on 07-29) | git log |
| 2026-07-26 | `c94eaa0`, `75e3ef9`, `1cea5fd` | `categoryLabels` default `{}`; Generate merges into the existing config (a production incident reset `requirePublishedUsage` to false and re-exposed 292 components instead of 66); UX redesign: commands 13 -> 9, Dashboard becomes showcase-toned (Projects/Configured/Components/Categories), Doctor/rollback/support under "Advanced" disclosure, quality only shown when the feature is on | git log |
| 2026-07-29 | `44235af` | Service-user mapping and RepoInit moved from `config.author` to `config/` (all run modes) so the usage service does not hit `LoginException` on Publish; Doctor rule `catalog.author-only` now flags RepoInit scoped to `config.publish` only | git log |
| 2026-07-29 | `5a7b02e` | AEMaaCS deployment-safety: principal-based ACL (no write under immutable `/apps`), compliant Oak index name `<prefix>.componentUsage-custom-1`, index moved to the ui.apps code package with the required build config, per-tier published-usage logic, `serveOnPublish` flag | git log |
| 2026-07-29 | `b628d2a`, `865e02a`, `32ad473`, `81b0176` | Optional publish exposure with dispatcher allow rules, emitted as a portable root file `component-catalog-dispatcher-filters.any`; catalog never blanks on an environment with no usage data (`hasUsageData`); bare `/oak:index` structure-package root documented | git log |
| 2026-07-30 | `f4d7ed7`, `7459e8d`, `803ed8c` | Fall back to the request resolver when the service user cannot read `/apps` (principal ACLs not reflected in the Permissions UI); `[DIAG]` logs | git log |
| 2026-07-31 to 08-05 | `e828885`, `3b67d7c`, `8e0f3cd`, `efa2660`, `38807a1`, `9ea7958`, `c793bbf` | Port of component-library features (fuzzy search, favourites, shortcuts, scope dropdown, deprecation banner, dependency chain), accessibility and enablement guards, image ordering and type badges, audience-grouped detail page, duplicate-component detection | git log |
| 2026-08-08/09 | 2.1.0, `051a450` | Dashboard, Configure and Tech Audit panels merged into one Catalog panel; sidebar actions removed; `openDashboard` -> `openCatalog`; AMS mis-scans fixed via shared `PlatformAdapter`; `bundle` accepted as a deploy module; corrupt ZIP no longer aborts an audit; sort default aligned ("Most used"); EDS stub; extension de-branded from the first customer (`pidilite.` -> `aem-catalog.`); Docusaurus docs and Pages workflow | `CHANGELOG.md` 2.1.0 |
| 2026-08-19 | `3207369` | Architecture data-flow diagrams and VSIX guide | git log |
| 2026-08-23 | `f06c984` (CHANGELOG "Unreleased", later merged under 2.3.0) | AMS `bundle`/`content` alt naming accepted by generation/preflight/Doctor; OSGi factory configs suffixed `~<appId>-componentlibrary` and default service user `<appId>-componentlibrary-service` to stop colliding with the archetype's `~<appId>` files (RepoInit silently skipped as `conflict`); Doctor matches the exact generated filename | `CHANGELOG.md` |
| 2026-10-16 | 2.3.0 (working tree only) | Page-level audit (pages, templates, XF, CF, unresolved), usage `n/a` without packages, duplicate rewrite, compatibility findings, `aem-catalog audit`, no truncated Excel cells, stale-file removal on regenerate, many-groups filter, static-catalog overlay, XSS/attribute-injection fixes, per-user cache fix, usage crawl rework, Oak index `-custom-2`, endpoint/ETag changes, accessibility, scanner parity, javac and jsdom tests | `CHANGELOG.md` 2.3.0 |
| 2026-11-01 | `c07a39d` | Working tree archived (56 files, +8154/-1325) before the AEM-native rewrite starts in `aem-component-catalog/` | git log |

#### 4.2 User-feedback items

**(a) Component-group filter with more than 40 groups needs a better experience.** Done.
- Implementation: `src/templates/scripts.js.hbs#renderListing` (pill build; `MAX_PILLS = 8`: with more than 8 categories only the 6 largest get pills), `#buildMoreMenu`, `#bindMoreMenu`, `#clearCategoryPills`, `#closeMoreMenu`; styles `src/templates/styles.css.hbs` (`.pcl-pill--more`, `.pcl-more*`: fixed-position, `max-height: min(320px, 50vh)`, so mobile strips cannot clip it).
- Behaviour: button `<n> more ▾` opens a searchable menu "Filter <n> groups…" (empty text "No matching groups"), Escape closes and refocuses the button, selected group replaces the button label, "All" resets it, `?category=` persists, unknown category ignored.
- Pinned by: `test/catalog-dom.test.ts` "collapses 40+ groups into a searchable "more" menu instead of 40 pills" (45 groups; at most 8 pills; search `group 4`; selection filters to 1 card; "All" restores 45); "applies a sort from the URL and ignores an unknown category".
- Notes: the threshold in code is 8, not 40 (40 is the scale of the complaint and the test). The "group" being filtered is the Category (website folder), from `data.categories`; componentGroup/Sub Category has no pill filter. unclear: whether the requester meant Category or componentGroup.

**(b) After the catalog configuration changes, regeneration must override old data completely; nothing stale.** Done for generated files.
- Implementation: `src/core/generation.ts#buildGenerationPlan` (orphans = manifest files no longer produced, status `remove` / `modified` / `missing`), `#applyGenerationPlan` (deletes `remove` orphans, and `modified` ones only with `overwriteConflicts`; backs them up so rollback restores them; prunes empty folders but never above `jcr_root`), `#formatPlan` (`REMOVE` and `KEEP ... (hand-edited; removed only with --force)` lines). VS Code prompt in `src/commands/generate.ts#executeGeneration`: "; N outdated generated file(s) will be removed", and button `Generate Fresh (overwrite my edits)` when conflicts exist. CLI: `generate --force`. Result toast reports `<n> removed`.
- The Configure tab path (`configureTab.ts#handleGenerate` -> `runGeneration`) also removes untouched orphans automatically but never overwrites hand-edited ones and shows no prompt; its status line reports created/updated (and the toast preserved) but not removed.
- Pinned by: `test/generation.test.ts` "removes files the new configuration no longer produces, and rolls that back" and "keeps a hand-edited orphan unless forced" (suite "regenerating after a configuration change").
- Related: `src/webview/panelSelections.ts#applySelections` merges into the existing config (opposite risk: unexposed fields silently reset), pinned by `test/panelSelections.test.ts` "preserves fields the panel does not expose across a Generate click". 
- unclear: whether the feedback also meant runtime data (static catalog JSON in DAM, usage index). Those are rebuilt on schedule (daily crons, one-shot job after activation, cache invalidation on rebuild) and a stale banner appears after 7 days; no regeneration-time purge of DAM JSON was found. Also unclear: the 2.3.0 upgrade note says to "remove the old index in a later release", while orphan removal deletes the old `-custom-1` definition file on the first regeneration after the index name changes.

**(c) Content-package picker simplified to a single "Add .zip file(s)" action (no folder picker).** Done.
- Implementation: `src/webview/catalogTabs/auditTab.ts#handleBrowsePackages` (`showOpenDialog` with `canSelectFiles: true`, `canSelectFolders: false`, `canSelectMany: true`, filter `AEM content packages: zip`, `openLabel: 'Add Package'`, title "Select AEM content package .zip file(s)", opens in `~/Downloads` when it exists) and the button `id="aud-browsePkgs"` text "Add .zip file(s)" in `#auditBodyHtml`; per-file note from `#describePackagePath` is posted as `notes` and shown joined by ` · ` in `aud-cpStatus` (for example `<name>.zip: package zip`).
- Pinned by: `test/webview/auditBrowse.test.ts` ("posts a browse request and lists the folders the extension sends back": button text, `aud-cpManual` is null; "opens a zip-file picker and relays the choice to the page": `canSelectFolders: false`; "describes what a path holds so a wrong pick is caught before the audit runs").
- Leftovers a porter will see: the empty-list text is still "No folders selected."; `describePackagePath` still has folder branches (folder of zips, unzipped `jcr_root`) that the UI can no longer reach; the engine and CLI still accept folders (`test/audit-content.test.ts` passes a directory); `src/commands/audit.ts#auditCommand` (dead) still has the old folder picker.

**(d) Excel: no truncated cells, one list item per row with merged parent cells.** Done.
- Implementation: `src/audit/excelReporter.ts#addGroupedTableSheet` (columns flagged `list: true` expand one item per row; non-list columns of the entity are merged down via `#mergeDown`, a quadratic-merge workaround; `MAX_SHEET_ROWS = 1_000_000` continues on a `"<name> (2)"` sheet; entity zebra striping), called by `#addClassificationSheet`, `#addDuplicateSheet`, `#addUsageSheet`, `#addCrossSiteSheet`, `#addRecommendationsSheet`, `#addComponentPageMap`, `#addPagesSheet`, `#addTemplatesSheet`, `#addExperienceFragmentsSheet`, `#addContentFragmentsSheet`, `#addUnresolvedSheet`; `CHANGELOG.md` lists the same set. Earlier behaviour: lists cut to a few items plus "… +N more", Component-Page Map capped at 200,000 rows, unresolved references showed 5 sample pages.
- Pinned by: `test/audit-content.test.ts` "never truncates a list: every item gets its own cell and parent cells are merged" (no cell matches `/\+\d+ more|and \d+ more/`, 30 components x 12 pages listed fully, page path merged over 30 rows, all 12 pages on Unresolved References).
- Note: the inline Audit tab still truncates its own on-screen lists ("...and N more. Export to Excel for the full list.", top 20 unused, top 10 used, 20 duplicates, 15 cross-site) by design; only the workbook is untruncated.

**(e) Template name and path columns in the Pages and Components sheets.** Done (other sheets too).
- Implementation: `excelReporter.ts#templateLookup` (name = template title or leaf name, `(none)` when absent, `—` for unknown pages); Pages sheet columns "Template Name", "Template Path"; Component-Page Map columns "Template Name", "Template Path" (`#addComponentPageMap`); Usage Analysis (the per-component sheet) columns "Page Template Name", "Page Template Path" (list columns, `#addUsageSheet`).
- Pinned by: `test/audit-content.test.ts` "shows template name and path next to pages and reconciles page totals on Templates".
- Note: there is no sheet literally named "Components"; the per-component sheets are "Usage Analysis" and "Component Inventory". unclear which the reporter meant by "Components sheet"; all component-level page lists got the columns.

**(f) Pages missing in Templates analysis.** Done in a form; the original defect is not described anywhere.
- Implementation: `excelReporter.ts#addTemplatesSheet`: per template "Pages" (count) and "Used By Pages" (full list); a banner note `Pages by template: <matched> on templates listed here + <unresolved> on templates not in the supplied content (see Unresolved References) + <none> with no template = <sum> of <total> pages.`; templates not supplied are listed on "Unresolved References" with all their pages (`#addUnresolvedSheet`); `src/audit/contentAnalyzer.ts#finalize` produces `unresolvedTemplates` and the warning "N template(s) used by M page(s) were not found, so their structure and policies are not analysed. Include the /conf/<site> content (templates, policies) in a package, then re-run. They are listed on the Unresolved References sheet."; `src/audit/auditEngine.ts` adds recommendation "N template(s) are referenced by pages but not found in the audited projects or packages".
- Pinned by: `test/audit-content.test.ts` "shows template name and path next to pages and reconciles page totals on Templates" (note matches `= <n> of <n> pages`) and "never truncates a list..." (warning regex `/1 template\(s\) used by 12 page\(s\) were not found.*\/conf\/<site>/`).
- unclear: no baseline exists to compare (the Pages/Templates sheets are new in 2.3.0, never committed); the reading above is inferred from the reconciliation note, which exists precisely so page totals tie out.

**(g) The meaning of "Template not provided".** Done (label + guide text).
- Implementation: literal finding string in `excelReporter.ts#addUnresolvedSheet` (rows from `content.unresolvedTemplates`: path, "Template not provided", instances "—", page count, page list). Explained to the user in the Audit tab guide note: "Without /conf, pages still show which template they use, but those templates are listed as not provided and unused templates cannot be detected."
- Definition (from code): `contentAnalyzer.ts#finalize`, `knownTemplates` = templates found in project jcr_roots plus supplied packages; a used `cq:template` path not in that set is "not provided".
- Pinned by: only indirectly. No test asserts the literal "Template not provided"; the warning text and Unresolved sheet contents are tested (see f).

**(h) Templates included in the content package alongside pages; picker description tells the user the expected input.** Done.
- Implementation: the analyzer reads `/conf` templates, policies and CF models from the same package inputs as pages (`src/audit/contentAnalyzer.ts#analyzeContent`, `#ingestTemplateNode`; `TemplateRecord.origin` is `project`, `content-package` or `both`). The Audit tab guide (`auditTab.ts#auditBodyHtml`, class `cp-guide`): lead "Add both packages for each site. Pages tell the audit where components are used; templates tell it how pages are built and which templates are unused."; table rows `/content/<site>` (pages, XFs under `/content/experience-fragments`, CFs under `/content/dam`) -> Pages, Component-Page Map, per-component usage, XF and CF sheets, and `/conf/<site>` (editable templates, policies, CF models) -> Templates sheet and policy-allowed components; steps "Open CRX Package Manager on your AEM instance (/crx/packmgr/index.jsp)", create one package per filter (or one with both), build and download, click "Add .zip file(s)"; note: "If a site has several brands, add each brand's /conf. Packages zipped inside a wrapping folder and embedded sub-packages are read too." The card hint: "Provide AEM content packages to analyze real usage: which pages, templates, Experience Fragments and Content Fragments use each component. Without them the audit covers components only; usage and page-level sheets are skipped."
- Pinned by: `test/webview/auditBrowse.test.ts` (guide text contains `/content/<site>`, `/conf/<site>`, `Templates sheet`); `test/audit-content.test.ts` "maps pages, templates, fragments and unresolved references from a content package" (templates, policies and pages in one zip) and "reads a package zipped inside a wrapping folder and warns about one with no content".

#### 4.3 Standing invariants and rules (still stated in docs; some stale)

- `docs/ARCHITECTURE.md#Invariants` (8): only positively identified AEMaaCS reactors (stale: AMS also accepted); generated paths stay inside the reactor; render everything before writing; change existing content only when the manifest proves ownership or forced; a failed transaction restores all touched files; the webview never supplies a filesystem path to a privileged handler; the runtime catalog is author-only even if content is copied; CLI and VS Code share the same core functions (partly stale: VS Code Generate is ungated, CLI generate is gated).
- `CONTRIBUTING.md`: generated Java must compile against the SDK API and the 6.5 uber-jar; add tests for policy/scanner/generator/config/template changes; keep transactional and path-containment invariants; never weaken CSP or accept filesystem paths from webview messages; document user-visible changes in `CHANGELOG.md`; no telemetry or credential storage without security review; Conventional Commit-style titles; breaking config changes need migration and a major version.

### 5. Governance and repo files

| File | What it says or does | Reuse as a template |
| --- | --- | --- |
| `LICENSE` | "MIT License" / "Copyright (c) 2026 Pidilite Industries Limited" (first customer's name; standard MIT text) | Replace the copyright holder |
| `CODE_OF_CONDUCT.md` | One paragraph: contributors communicate respectfully, welcome constructive technical disagreement, avoid harassment or discrimination; maintainers may remove content or participation; report conduct concerns privately to maintainers, not in public issues | Yes, short generic text |
| `SECURITY.md` | Supported versions: latest `2.x`, legacy `1.x` unsupported. Do not open public issues; report privately via the repository security advisory feature with affected version, minimal reproduction, impact and required interaction, and whether it affects the extension, generated AEM code or CLI; do not include credentials, customer content or unredacted support bundles. Boundaries: writes need Workspace Trust, webview messages identify only discovered projects, generated paths contained in the reactor, AEM runtime author-only with a least-privilege service user, no Adobe/AEM/Cloud Manager/RDE credentials stored, no telemetry; dependencies audited in CI, releases carry an SBOM and provenance attestation | Yes, adapt the boundaries to the AEM-native product |
| `CONTRIBUTING.md` | Node 20+; `npm ci`, `quality`, `test:coverage`, `test:integration`, `test:java` (JDK + Maven, in-memory repository), `compile`, `package:vsix`; PR rules listed in 4.3 | Partly (tooling is npm/VS Code specific) |
| `.github/pull_request_template.md` | Sections Summary, Validation (checkboxes: `npm run quality`, `npm run test:coverage`, `npm run package:vsix`, AEMaaCS fixture or local SDK validation, docs and changelog updated), Security and compatibility ("AEMaaCS-only scope preserved" is stale, "Workspace Trust, CSP, path containment, and conflict preservation remain intact") | Yes, swap the checklist |
| `.github/CODEOWNERS` | `* @pidilite` | Replace owner |
| `.github/dependabot.yml` | npm weekly (limit 5 open PRs; development dependencies grouped as `development-tooling`); github-actions monthly | Yes. Would need a Maven ecosystem entry for a Java project |
| `.github/workflows/ci.yml` | Name "CI"; on push to `main` and `codex/**`, on pull_request and manual dispatch; `permissions: contents: read`. Job `quality` runs `npm ci`, `npm run quality` and `npm run compile` on a matrix of ubuntu, macos and windows (Node 20, npm cache, `fail-fast: false`). Job `integration` runs `xvfb-run -a npm run test:integration` (real VS Code via `@vscode/test-electron`). Job `package` (needs both) runs `npm audit --audit-level=high`, `test:coverage`, `compile`, `package:vsix`, `sbom`, and uploads artifact `aem-component-catalog-enterprise` (`*.vsix`, `sbom.cdx.json`, `coverage/lcov.info`). It does not run `test:java` (the in-memory Sling harness) | Yes: OS matrix, audit gate, SBOM and artifact upload are reusable; add `mvn` build and the Java harness for the Java product |
| `.github/workflows/deploy-docs.yml` | On push to `main` for `docs-site/**` or the workflow, or manual; `pages: write`, `id-token: write`; concurrency group `pages` (no cancel); builds Docusaurus with Node 20 (cache keyed on `docs-site/package-lock.json`), uploads `docs-site/build` and deploys via `actions/deploy-pages@v4` to environment `github-pages` | Yes, if a docs site is kept |
| `.github/workflows/release.yml` | On tag `v*`; `contents: write`, `id-token: write`, `attestations: write`; environment `release`; quality, compile, package, sbom, SHA256SUMS, build-provenance attestation, `gh release create` with generated notes and `--verify-tag`; no Marketplace publish | Yes for any artifact-producing project |
| `.prettierrc.json` / `eslint.config.mjs` / `tsconfig.json` | Prettier single quotes, trailing commas, width 110; ESLint 9 flat config with typescript-eslint (`consistent-type-imports` error, `no-explicit-any` off, unused vars with `_` prefix allowed); strict TS, target ES2020, `src/templates` excluded | TypeScript-specific |
| `vitest.config.ts` | Tests in `test/**/*.test.ts`; coverage (v8) over `src/core`, `config`, `scanner`, `utils`, `webview` with thresholds lines/functions/statements 75, branches 65 | Pattern only |
| `.gitignore` / `.vscodeignore` / `.prettierignore` | See 1.5; `.gitignore` also ignores `out/`, `node_modules/`, `.vscode-test/`, `.aem-catalog/`, `coverage/`, `sbom.cdx.json`, `test/java-harness/src/main/`, `test/java-harness/target/` | Pattern only |

### 6. Open issues, TODO/FIXME, documented limitations

#### 6.1 Marker search

`grep -rn -E 'TODO|FIXME|XXX|HACK'` over `src`, `docs`, `docs-site/docs`, `README.md`, `USER_MANUAL.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, `SECURITY.md`, `test`, `.github` returned nothing. There are no in-code open-issue markers, and no issue tracker content in the snapshot.

#### 6.2 Documented or code-evident limitations

- Platform: unrecognised on-prem setups unsupported; Doctor is AEMaaCS-specific (false positives on AMS); EDS adapter is a stub and detection is not wired (`platformAdapter.ts`, `CHANGELOG.md` 2.1.0).
- Never generated: `ui.content`; any real dispatcher module (only the opt-in root snippet `component-catalog-dispatcher-filters.any`, which "is not deployed here"); an existing unowned file at a target path is always `conflict` (`generated-artifacts.md`).
- Deploy: allow-list is `core`, `bundle`, `ui.apps`, `ui.config`. The AMS-named content module `content` (which holds the generated page component and clientlib on alt-named AMS reactors) is not in `deployableModules`, although the CHANGELOG says AMS's `content` module "remain[s] permanently excluded". unclear: whether alt-named AMS projects can be locally deployed at all through this command.
- Publish exposure is off by default; rules only make the catalog reachable and are "not authentication" (commit b628d2a).
- Oak index: AEMaaCS forbids editing a deployed index; changing the definition requires a new `-custom-N` name and a later release to drop the old one (`CHANGELOG.md` 2.3.0 upgrade note).
- Quality score only appears when `features.qualityScore` is on; usage-based features need the usage crawl; on a fresh environment the usage index may be empty and `requirePublishedUsage` fails open (commit 32ad473).
- Audit: usage is unknown (`n/a`) without content packages; oversized zips (> 1.5 GiB) and entries (> 25 MiB) are skipped with a warning; nested packages to depth 2; the Core Component version-drift hint is advisory from a hard-coded table (`componentClassifier.ts#LATEST_CORE_VERSION`); Excel sheets split at 1,000,000 rows.
- Local-only caps in the VS Code UI: Overview shows 8 Doctor findings and 100 components per project; theme detection reads at most 400 CSS files.
- Local deploy assumes Maven (`mvn` or `./mvnw`) on PATH; target host/port come from the root POM `<aem.host>`/`<aem.port>` only.
- No telemetry and no credential storage (by design, `SECURITY.md`).
- Gson: the generated Java avoids `JsonParser.parseReader/parseString` (needs Gson 2.8.6+; older 6.5 service packs ship less); `--release 8` compile is required for 6.5 on Java 8.

#### 6.3 Documentation that disagrees with the code (code wins)

| Doc statement | Actual | Source |
| --- | --- | --- |
| "Create Micro-site wizard" with Back/Next/Cancel, then preflight, remediation, Doctor, generation (`docs-site/docs/intro.md`, `features.md`, `usage-manual/getting-started.md`, `usage-manual/commands-reference.md`) | Wizard files deleted in commit 506ce78; `Configure & Generate` is a webview form; VS Code generation runs only `checkGenerationPrerequisites` (no preflight or Doctor gate); only the CLI gates | `src/commands/generate.ts` header comment, `configureTab.ts` header comment |
| Service-user mapping and RepoInit under `ui.config/.../config.author` (`README.md`, `USER_MANUAL.md` section 9, `docs/ARCHITECTURE.md` diagram, `generation-safety-and-ci.md`) | Moved to `config/` (all run modes) in commit 44235af; `generated-artifacts.md` is correct | `generated-artifacts.md`, git log |
| "Only positively identified AEMaaCS reactors are accepted" (`docs/ARCHITECTURE.md`, `docs-site/docs/architecture.md`, `troubleshooting.md`, PR template) | AMS reactors are accepted too | `projectDetector.ts` |
| USER_MANUAL command "Run Component Audit" | Command title is "AEM Component Audit: Generate Tech Audit Report (AEMaaCS & AMS)" | `package.json` |
| Webview "uses external assets" (`generation-safety-and-ci.md`) vs "inlines all CSS and JS" (`USER_MANUAL.md`) | Inline; CSP `default-src 'none'; style-src 'unsafe-inline'; script-src 'nonce-…'`; no `localResourceRoots` surface | `catalogPanel.ts`, `test/security.test.ts` |
| Configure empty state "No AEM as a Cloud Service project was found in this workspace." | AMS projects are valid | `configureTab.ts` |
| Servlet endpoint `<pagePath>.components.json` (`body.html.hbs` comment) | Script requests `<pagePath>/_jcr_content.components.json` | `scripts.js.hbs#getEndpoint` |
| CLI banner "AEM Component Catalog Enterprise CLI 2.0.0", `templateSetVersion: '2.0.0'`, `registry.json` 2.0.0 | Package is 2.3.0 | `src/cli.ts#help`, `src/core/templateRegistry.ts`, `registry.json` |
| Docs-site feature pages describe the audit as a cross-reactor duplicate report | 2.3.0 audit also maps pages, templates, XFs, CFs (only `README.md` and `USER_MANUAL.md` document this) | `README.md`, `USER_MANUAL.md`, `CHANGELOG.md` |
| Remaining brand leftovers | Default `brand.*` palette and font `articulat-cf` and the `#03438E` swatch come from the first customer; "DEPT" branding in the audit tab and workbook; `LICENSE` and `CODEOWNERS` name the first customer | `defaults.ts`, `auditTab.ts`, `excelReporter.ts` |

### 7. Tests as specification for the webview layer

Harness: `test/helpers/vscodeMock.ts` replaces the `vscode` module via `vi.mock('vscode', ...)` in each file (the `vi.mock` call must be literal in each file for hoisting). It provides `workspace.workspaceFolders`/`isTrusted` (set with `setWorkspaceFolders`, `setWorkspaceTrusted`), `window.createWebviewPanel` returning a panel with `webview.html`, `postMessage`, `reveal`, `onDidDispose` and `emitMessage` (invokes the registered message handler), spies for `showErrorMessage`, `showWarningMessage`, `showInformationMessage`, `showOpenDialog`, `showSaveDialog`, `showTextDocument`, `withProgress`, `commands.executeCommand`, `tasks`, `env.openExternal`, tree/status/URI/enum stubs; `resetVscodeMock()` clears spies; `getLastPanel()`. `test/helpers/fixture.ts#createAemCloudFixture` builds a temp reactor `sample-site` (modules core, ui.apps, ui.config, ui.content, all, dispatcher.cloud; one `button` component with dialog, README, thumbnail, governance props, a Sling Model; a saved default config); `createAmsFixture` and `createAmsAlternateNamingFixture` exist for AMS. `vitest.config.ts` counts `src/webview/**` in coverage thresholds (75/75/75, branches 65).

| Test file | Behaviours pinned |
| --- | --- |
| `test/webview/catalogPanel.test.ts` | Opening creates exactly one panel and renders three `<section class="tab-panel" id="tab-overview">`, `id="tab-configure"` and `id="tab-audit"` sections, only the requested tab unhidden; `acquireVsCodeApi` appears exactly once; exactly three `(function(vscode){` tab IIFEs; no duplicate DOM id in the assembled document; every `vscode.postMessage({...})` call site includes a `tab` field; a second `openCatalogPanel` reuses the panel, calls `reveal` and posts `{ tab: '_shell', type: 'activateTab', activeTab: 'configure' }`; an `overview` action message runs `executeCommand('aemComponentLibrary.preview', root)`, pushes an Overview `refreshHtml` and calls `onRefresh`; a message without `tab` is dropped (no command, no refresh, no `onRefresh`). Uses `vi.resetModules()` to reset the `currentPanel` singleton |
| `test/webview/overviewTab.test.ts` | Empty state `id="ov-noproject"` with no workspace folders; a fixture project renders `sample-site`, exactly one `id="ov-content"`, styles scoped under `#tab-overview` (`.metric`, `.eyebrow`, `.actions`), no `acquireVsCodeApi`; `refreshOverviewHtml()` returns unwrapped inner HTML (never contains `id="ov-content"`); `handleOverviewMessage` ignores: missing action, action outside the allow-list (`deleteEverything`), malformed project id (not 16 hex); shows one error for an unknown valid-shaped id; executes `aemComponentLibrary.deployLocal` with the root for a matching action; `openConfig` posts `activateTab` (configure) then `selectProject` and executes no command |
| `test/webview/configureTab.test.ts` | Empty state `id="cfg-noproject"`; form ids `cfg-project`, `cfg-brandInput`, `cfg-generate`, `cfg-deploy`; styles scoped under `#tab-configure` (`.card`, `.swatch`, `.footer`); no `acquireVsCodeApi`; `preselectId` embedded in STATE (`"preselectId":"<id>"`); `detectTheme` replies `{ tab: 'configure', type: 'detected' }` (a real regression: the `tab` field was missing); `deploy` with an unknown id replies `{ tab, type: 'deployStarted', ok: false }`; `generate` in an untrusted workspace replies `{ ok: false, error: 'Trust this workspace to generate files.' }` and does not call `onRefresh`; `generate` in a trusted workspace replies `ok: true` and calls `onRefresh` exactly once |
| `test/webview/auditTab.test.ts` | Empty state `id="aud-noproject"`; ids `aud-projectList`, `aud-runBtn`, `aud-resultsSection`; the `:root custom properties` doc comment is the only unscoped CSS, real rules are under `#tab-audit` (`.card{`, `.run-btn{`, `.project-list{`); no `acquireVsCodeApi`; `preselectId` in STATE equals `projectId(preselectRoot)` (STATE is the first script line `const STATE=<json>;`); export before any audit shows `No audit results available. Run the audit first.` and opens no save dialog; `runAudit` with no projects posts `{ type: 'auditError', error: 'No projects selected.' }`; `browsePackages` calls `showOpenDialog`; end-to-end `runAudit` on the fixture posts `auditComplete` with `totalComponents` 1, `withSlingModel` 1, `withDialog` 1 (the file relies on test order because of module-level `lastAuditResult`) |
| `test/webview/auditBrowse.test.ts` | In jsdom: toggling "Analyze content packages" reveals `aud-cpConfig`; clicking `aud-browsePkgs` posts `{ tab: 'audit', type: 'browsePackages' }`; its text is exactly "Add .zip file(s)" and `aud-cpManual` does not exist; the guide mentions `/content/<site>`, `/conf/<site>`, `Templates sheet`; a `packagesSelected` message lists the path in `aud-cpPaths`; `handleAuditMessage('browsePackages')` opens a dialog with `canSelectFiles: true`, `canSelectFolders: false` and relays `paths`; `describePackagePath` rejects a missing path, an empty folder and a non-zip file, accepts a `.zip` and a folder with zips (`<dir>: 1 zip file(s)`), and notes `jcr_root` for an unzipped package |
| `test/panelSelections.test.ts` | `applySelections` merges into the saved config: `catalog.requirePublishedUsage`, `catalog.usageIndexName`, `taxonomy.categoryLabels`, `governance.ownerProperty` survive a Generate (the production bug in 75e3ef9); panel fields still apply (hero prefix, page title, primary colour, feature flags, servlet package); a never-configured project falls back to defaults (`prettyBrand('brand-new-site')` = `Brand`); `currentSelections` reads the same merged source; `siteDomains` round-trips and gets `shortenPath` normalised to `''`; one site-domain row is pre-seeded per known category when none saved; sanitiser drops unsafe or duplicate categories and blanks malformed domains and paths (`not-a-url`, `content/campaign`) |
| `test/security.test.ts` (webview-related) | Source assertion: `catalogPanel.ts` contains `default-src 'none'` and not `asWebviewUri`; no tab posts a message containing `projectRoot`; `overviewTab.ts` imports from `../../utils/webviewHelpers` and uses `escapeHtml(`; `package.json` has `untrustedWorkspaces.supported = 'limited'` and `virtualWorkspaces = false` |
| `test/integration/suite/index.cjs` (real VS Code via `test/integration/run.mjs`, `--disable-extensions`) | Extension `aem-catalog.aem-component-library-generator` activates; commands `openCatalog`, `configure`, `audit`, `doctor`, `generate`, `rollback`, `exportSupportBundle` are registered; trust and virtual-workspace capabilities as above |
| `test/catalog-dom.test.ts` (generated micro-site in jsdom with the servlet mocked at `fetch`) | Card link does not contain the favourite button; hostile component data is escaped; all searched words required, best match first, order restored on clear; `?sort=` applied and unknown `?category=` ignored; 40+ groups collapse into the searchable "more" menu (see 4.2 a); Escape clears the search only inside the search box; `?` opens the shortcuts dialog and keeps `aria-hidden` in step; favourites namespaced per catalog with `aria-pressed`; stale-snapshot warning; readable error when the endpoint returns HTML (login page); detail view routes by slash-separated suffix, loads usages on demand, renders governance data; usage dialog focus management and author-editor links; README fetched via the servlet and rendered safely; unknown component says so instead of showing the listing; old `%2F` links still work |
| `test/catalog-script.test.ts` (helper-level checks of `scripts.js.hbs`) | Quote escaping in attributes; slashes kept in detail links; component name read from the URL suffix incl. legacy encoded links; sort by `updatedAt` newest first and by usage then title; inheritance chain resolution; date formatting; safe Markdown rendering (code, restricted links, CRLF, nested/ordered lists, tables); fuzzy multi-word search; usage links to the editor on author; stable derived group colours; favourite button outside the card link; stale-snapshot notice only when old |

The test suites for generation, scanner, doctor, audit engine and Java compile are covered by other parts of this reference.

### Inventory

| Source file | Role |
| --- | --- |
| `README.md` | Product description, requirements, quick start, audit overview, CLI, safe-generation model, Mermaid data-flow diagrams, build/package guide |
| `USER_MANUAL.md` | Scope, install, first-time workflow, command table, configuration sections, quality weights, Doctor, rollback, CI usage, troubleshooting |
| `CHANGELOG.md` | Version history 2.0.0, 2.1.0, 2.3.0 (includes merged "Unreleased" fixes); primary source for the feedback items |
| `CONTRIBUTING.md`, `SECURITY.md`, `CODE_OF_CONDUCT.md`, `LICENSE` | Governance files (Section 5) |
| `docs/ARCHITECTURE.md` | Module boundaries, invariants, extension points, persisted state, data-flow diagrams |
| `docs/ENTERPRISE_OPERATIONS.md` | Rollout steps, PR gate, release management, recovery, privacy |
| `docs/POLICY_REFERENCE.md` | Cloud Doctor rule table and presets |
| `docs-site/docs/*.md`, `docs-site/docs/usage-manual/*.md` | Docusaurus pages: intro, features, outcomes, architecture, getting started, commands, configuration field reference with defaults, generated artifacts, safety/CI, troubleshooting |
| `docs-site/docusaurus.config.js`, `sidebars.js`, `package.json` | Docs site config (GitHub Pages base `/aem-component-catalog-vs-extension/`, Mermaid theme) |
| `package.json` | Manifest: commands, views, menus, settings, activation, capabilities, scripts, dependencies |
| `esbuild.mjs`, `tsconfig.json`, `eslint.config.mjs`, `.prettierrc.json`, `vitest.config.ts` | Build and quality tooling |
| `.vscodeignore`, `.gitignore`, `.prettierignore` | Packaging and ignore rules |
| `registry.json`, `releases/*.vsix` | Marketplace-style registry and checked-in VSIX files (usage unclear) |
| `.github/workflows/ci.yml`, `deploy-docs.yml`, `release.yml` | CI matrix, docs publish, tagged release with SBOM, checksums and provenance |
| `.github/dependabot.yml`, `CODEOWNERS`, `pull_request_template.md` | Dependency updates, ownership, PR checklist |
| `src/extension.ts` | Activation: registers tree providers, 11 commands, status bar item, folder-change refresh |
| `src/commands/generate.ts`, `deploy.ts`, `preview.ts`, `scan.ts`, `doctor.ts`, `rollback.ts`, `support.ts` | VS Code command handlers (prompts, toasts, reports) over the shared core |
| `src/commands/projectSelection.ts` | Project discovery across workspace folders, quick pick, Workspace Trust guard |
| `src/commands/audit.ts` | Dead legacy audit command (folder picker); not registered |
| `src/sidebar/treeProviders.ts` | Projects and Components tree views |
| `src/webview/catalogPanel.ts` | Singleton tabbed webview shell, CSP, message router, Overview refresh push |
| `src/webview/catalogTabs/overviewTab.ts`, `configureTab.ts`, `types.ts` | Overview and Configure tab modules and the tab contract (id prefixes `ov-`, `cfg-`, `aud-`, scoped CSS, `tab` field) |
| `src/webview/catalogTabs/auditTab.ts` | Audit tab (covered in the audit part; here only its place, picker and guide) |
| `src/webview/panelSelections.ts` | Pure config <-> form translation, presets, feature list, sanitisers, shade derivation |
| `src/utils/webviewHelpers.ts` | `projectId` (SHA-256 prefix), `escapeHtml`, `dateStamp` |
| `src/scanner/platformAdapter.ts`, `projectDetector.ts` | Platform adapters (AEM/AMS/EDS stub), reactor detection (cited for platform facts) |
| `src/templates/body.html.hbs`, `scripts.js.hbs`, `styles.css.hbs` | Generated micro-site front end (cited for UX and the many-groups filter) |
| `src/audit/excelReporter.ts`, `contentAnalyzer.ts` | Cited for feedback items (d) to (h) |
| `test/webview/*.test.ts`, `test/panelSelections.test.ts`, `test/helpers/vscodeMock.ts`, `test/helpers/fixture.ts` | Webview-layer tests and harness (Section 7) |
| `test/security.test.ts`, `test/integration/**`, `test/catalog-dom.test.ts`, `test/catalog-script.test.ts`, `test/generation.test.ts`, `test/audit-content.test.ts` | Cross-referenced tests pinning CSP/trust, activation, micro-site behaviour, regeneration and Excel output |

---

## Part 2: Discovery, configuration and generation

The extension detects one AEM Maven reactor (Cloud Service, or AMS / AEM 6.5 which it calls `ams`) and scans its checked-in `cq:Component` definitions under ONE root (`components.root`, default `/apps/<appId>/components`); nothing in this area talks to a live repository.
Each surviving component becomes a fixed metadata model (title, group, supertype, dialog fields, owner/status/version, thumbnail, model class, usage count, quality score) after three exclusion filters (group name list, leaf-name list, supertype-token list); there are no include lists or path patterns.
Configuration is `.component-library.json`: defaults deep-merged with user JSON (arrays and scalars REPLACE defaults, they are not merged), then strictly validated; several keys are validated and stored but consumed by nothing (see Known gaps).
Generation renders 19 artifacts (up to 23) from Handlebars templates, classifies each as create/update/unchanged/conflict by comparing content hashes with an ownership manifest, and applies them in a locked, backed-up, rollbackable transaction; "nothing stale" is achieved by deleting manifest-tracked files the new config no longer produces (hand-edited ones are kept unless forced).
Doctor, preflight, remediation, CLI, policy, SARIF, support bundle, deploy and lock are project-file or VS Code/Node specific; the portable parts are the filter semantics, validation rules, quality score, dialog-extraction rules, category/sub-category rules and the replace-not-merge discipline (which the extension does NOT guarantee for the runtime DAM JSON snapshot).

### 1. Project detection

Entry points: `src/scanner/projectDetector.ts#detectAllProjects` (workspace root plus immediate sub-folders), `#detectProject` (first of those), `#parseAemProject` (Cloud rule first, AMS rule second). Everything here is Node/file based and dev-tool specific; the rules matter only as a description of which module names the generated Java and package paths assume.

**Candidate roots.** The workspace root plus every direct child directory whose name does not start with `.` (one level only, not recursive). Each candidate is parsed; non-reactors are dropped; the result is sorted by absolute root path (`localeCompare`). An unreadable workspace root returns `[]`. The CLI (`src/cli.ts#resolveProjectRoot`) first tries the given/cwd folder directly, then falls back to `detectProject` (first reactor below it).

**Common gate (both platforms).** `pom.xml` exists and parses (`fast-xml-parser`, attributes kept); a `<project>` element exists; `<packaging>` (default `jar` when absent) equals `pom`; `<modules><module>` yields at least one entry (single string or array; Maven profiles are not read). Any exception means "not a reactor".

**POM text used for marker search.** `#reactorPomText` = root POM plus `<root>/<module>/pom.xml` of every declared module, concatenated (unreadable module POMs contribute nothing). The AEM API dependency is usually in `core`/`all`, not the root POM (CHANGELOG 2.3.0).

**Cloud Service rule** (`#isAemCloudReactor`, `#parseAemCloudProject`, platform id `aemaacs`, label `AEMaaCS`):
- `hasCloudApi` = concatenated POM text contains `aem-sdk-api` OR `aemanalyser-maven-plugin`.
- `hasCloudStructure` = declared modules include `ui.config` AND `all` AND (module `dispatcher` or `dispatcher.cloud` declared, OR a directory `dispatcher` or `dispatcher.cloud` exists at the root).
- `explicitlyLegacy` = text contains `uber-jar` AND NOT `hasCloudApi`.
- Accepted = `!explicitlyLegacy && (hasCloudApi || hasCloudStructure)`. No module is required by name apart from the structure branch, so `core`/`ui.apps` are not demanded by detection.

**AMS rule** (`#isAmsReactor`, `#parseAmsProject`, platform id `ams`, label `AEM AMS`; this is also how AEM 6.5 / 6.5 LTS reactors are recognised, the test fixture uses `uber-jar` 6.5.19). Only tried when the Cloud rule fails:
- `hasAemDependency` = text contains `uber-jar` OR `cq-quickstart-product-dependencies` OR `com.adobe.aem` (the last also matches the Cloud SDK groupId).
- `hasCoreModule` = some declared module equals `core` or `bundle`, or ends with `.core` or `.bundle`.
- `hasContentModule` = some declared module equals `ui.apps` or `content`, or ends with `.ui.apps` or `.content`.
- Accepted = all three. `ui.config` and `all` are NOT required by detection.

**Detected values (`ProjectInfo`).** `root`; `artifactId` = `<artifactId>`; `groupId` = `<groupId>` else `<parent><groupId>`; `version` = `<version>` else `<parent><version>`; `modules`; `platform`; `javaVersion`; `javaPackage`.
- `javaVersion` (informational only; displayed by the audit, not used by generation): first match of, in order, `maven.compiler.release`, `maven.compiler.source`, `maven.compiler.target`, `<release>`, `<source>`, `java.version` (digits and dots) in the concatenated POM text; default `'11'`.
- `javaPackage` (`#detectJavaPackage`, becomes `output.servletPackage` on init): collect `package x.y;` of every `.java` under `core/src/main/java` and `bundle/src/main/java` (skips dot-folders, reads at most 3000 files per Java root). `#basePackage` = longest common dotted prefix of all packages; if the prefix contains a `core` or `bundle` segment, cut after the later of the two; then drop trailing kind segments (`models, model, impl, filters, services, servlets, listeners, schedulers, workflows, utils`) while more than 2 segments remain; fewer than 2 segments means "none". Result = base, with `.servlets` appended unless it already ends with it. Fallback: `<groupId>.core.servlets`, or `com.<artifactId with non-alphanumeric runs replaced by '.'>.core.servlets`. Example pinned by test: packages `com.example.core.filters` and `com.example.core.models.impl` give `com.example.core.servlets`.

**Module names used downstream (the "alt naming" contract).**

| Concern | Names accepted | Source |
|---|---|---|
| Generation: Java module | directory `core`, else `bundle` (first existing wins) | `src/utils/aemPaths.ts#resolveAemPaths` (`requireModuleFrom`) |
| Generation: code package module | directory `ui.apps`, else `content` | same |
| Generation: config + aggregator | `ui.config` and `all` directories REQUIRED (exact names) | same; `src/core/preflight.ts#checkGenerationPrerequisites` |
| `ui.content` | optional, resolved but unused by any generator | `resolveAemPaths` (`optionalModule`) |
| Dispatcher module | not required (only used as a Cloud detection signal) | `#isAemCloudReactor` |
| Component scan roots | `ui.apps/src/main/content/jcr_root`, `content/src/main/content/jcr_root` (both tried on either platform) | `src/scanner/platformAdapter.ts#AEM_ADAPTER.componentRoots` |
| Usage/content roots | `ui.content/...`, `ui.apps/...`, `content/...` (all `src/main/content/jcr_root`) plus the component roots | `AEM_ADAPTER.usageRoots`, `componentScanner.ts#contentJcrRoots` |
| Java/model roots | `core/src/main/java`, `bundle/src/main/java`, plus every top-level directory's `src/main/java` | `AEM_ADAPTER.modelRoots`, `componentScanner.ts#modelRoots` |
| Local deploy allowlist (dev tool) | `core`, `bundle`, `ui.apps`, `ui.config`; never `ui.content` | `AEM_ADAPTER.deployableModules`, `src/commands/deploy.ts` |

Notes: AMS detection accepts suffixed names (`acme.core`, `acme.content`) but generation and scanning only look for the exact directories above, so a suffix-named reactor is detected and then blocked by the prerequisites check. `AMS_ADAPTER` is a copy of `AEM_ADAPTER` (identical lists); `getAemAdapter()` is what the scanner uses. An `eds` adapter (`blocks` root) exists as an unused stub.

### 2. Component scanning

Entry: `src/scanner/componentScanner.ts#scanComponents(projectRoot, config)` returning `ScanResult { total, groups, components, averageQualityScore }`. In the new product this is replaced by traversal of the live repository; the TS file handling is not portable, the rules are. The live-repo equivalent already exists in the generated Java: `src/templates/CatalogGeneratorService.java.hbs#collectComponents/#addComponent/#findDialog/#collectDialogFields` and `src/templates/ComponentLibraryServlet.java.hbs#addComponent` (documented in 2.7).

#### 2.1 What is read

1. **Root resolution** (`#resolveComponentsDir`): for each of the two component jcr_roots (`ui.apps/...`, then `content/...`) join the path segments of `config.components.root` (e.g. `/apps/acme/components`); the first directory that exists is used. If none exists the result is the empty scan `{ total: 0, groups: {}, components: [], averageQualityScore: 0 }` (no error).
2. **Walk** (`#walk`): visits the root directory and every sub-directory except those whose name starts with `.` or `_cq_`. A directory is a candidate when it contains `.content.xml`. Descent continues below non-component directories (versioned/nested components such as `teaser/v2` are found).
3. **Definition filter** on the `.content.xml` root (`jcr:root`, or the document itself): `jcr:primaryType` must equal `cq:Component`; `componentGroup` must be present and non-empty (a component without a group is silently skipped); the group must not be in `components.groups.exclude`; the directory leaf name (lower-cased) must not be in `components.exclude.leafNames` (lower-cased); `sling:resourceSuperType` (lower-cased) must not contain any `components.exclude.superTypeTokens` entry (lower-cased substring). A malformed definition is skipped silently (reported only by Doctor).
4. **Definition properties read** (attribute or element, string form): `jcr:title` (fallback: directory name), `jcr:description`, `componentGroup`, `sling:resourceSuperType`, `cq:isContainer` (true when the text is `true` or `{Boolean}true`), the governance properties named by `governance.ownerProperty/statusProperty/versionProperty` (strings), `governance.tagsProperty` (array: a real array, or text with surrounding `[ ]` removed, split on `,`, trimmed, blanks dropped), `taxonomy.subCategoryProperty` (default `catalogSubCategory`). NOT read by the scanner: `cq:icon`, `cq:noDecoration`, `cq:htmlTag`, `cq:template`, `jcr:created`/`jcr:lastModified`/`cq:lastModified` (the live Java does read the dates), the contents of `cq:editConfig`/`cq:design_dialog`.
5. **Child folder/file probes**: `_cq_editConfig` or `cq:editConfig` exists (`hasEditConfig`); `_cq_design_dialog` or `cq:design_dialog` exists (`hasDesignDialog`); `README.md` exists (`hasReadme`); thumbnail files (2.2); `layouts` folder images.
6. **Dialog**: inline `cq:dialog` element in the definition, plus every `.content.xml` under folder `_cq_dialog` and under folder `cq:dialog` (recursive); see 2.3.
7. **HTL**: only `*.html` files directly in the component folder, and only to find `data-sly-use` Java class names by regex `data-sly-use(?:\.\w+)?\s*=\s*["']([\w.]+)["']` (`src/audit/modelIndex.ts#htlUsedClasses`). No other HTL parsing, no i18n parsing, no clientlib parsing (clientlib CSS is read only by the VS Code Configure tab to suggest brand colours, `src/webview/catalogTabs/configureTab.ts#detectThemeColors`; dev-tool specific).
8. **Sling Models** (`src/audit/modelIndex.ts#buildModelIndex`, project-source specific): every `.java` under the model roots; `@Model` classes indexed by fully-qualified class name and, when `resourceType = "..."` / `{...}` / a `static final String` constant (local or `Class.CONSTANT`) is present, by normalised resource type (strip leading `/apps/` or `/libs/` and slashes, trailing slash; values without `/` ignored). A component's `modelClass` = the model bound to its resource type, else the first class named in its HTL `data-sly-use` that is a known `@Model`; `exporter` = the model FILE matches `@Exporter\s*\(`.
9. **Usage** (`#buildUsageIndex`, source-control view, project-file specific): every `.xml` under each content/component jcr_root except under `<jcr_root>/apps/`; each `sling:resourceType="..."` occurrence is normalised and credited to the library component it equals or reaches through `sling:resourceSuperType` links of components under any `/apps/*/components` (max 6 hops); `usageCount` = number of DISTINCT pages (page key = file folder cut at `_jcr_content` / `jcr:content`). It is 0 when no content is checked in; it is not live usage.
10. **Thumbnails / layouts**: see `thumbnailFile` and `layoutFiles` below. A DAM thumbnail checked in as content (`<output.assetRoot>/<name>/<first image>` under a content jcr_root) also counts.

#### 2.2 Component metadata model (`ScannedComponent`, every field)

| Field | Type | Meaning / rule |
|---|---|---|
| `name` | string | Folder path relative to the components root, `/`-separated (e.g. `content/promo`, `brand/content/hero`). Used as the key for detail URLs, usage, duplicates and DAM image folders. |
| `title` | string | `jcr:title`, else the folder name. |
| `description` | string | `jcr:description`, else `''`. |
| `group` | string | `componentGroup`, verbatim, case-sensitive. |
| `category` | string | Display label of `categoryKey`: `taxonomy.categoryLabels[categoryKey]` else `prettifyCategory` (first letter upper-cased, rest unchanged; empty key gives `General`). |
| `categoryKey` | string | First segment of `name` when `name` contains `/`, else `''`. |
| `subCategory` | string | Value of the `taxonomy.subCategoryProperty` property when non-empty, else `group`. |
| `resourceType` | string | `<components.root>/<name>` with leading `/apps/` removed. |
| `superType` | string | `sling:resourceSuperType` verbatim, else `''`. |
| `dependencies` | string[] | `[superType]` or `[]`. |
| `isContainer` | boolean | `cq:isContainer` is `true`/`{Boolean}true`. |
| `hasDialog` | boolean | Own dialog exists, or a dialog is inherited (2.4). |
| `dialogInherited` | boolean | No own dialog but `inheritsDialog` is true. |
| `hasEditConfig` | boolean | `_cq_editConfig`/`cq:editConfig` present. |
| `hasDesignDialog` | boolean | `_cq_design_dialog`/`cq:design_dialog` present. |
| `hasReadme` | boolean | `README.md` file in the component folder. |
| `hasThumbnail` | boolean | `thumbnailFile !== ''`. |
| `thumbnailFile` | string | First existing of `components.thumbnails.fileNames` (default `thumbnail.png`, `thumbnail.svg`, `thumbnail.jpg`) in the component folder; else an image (`svg|png|jpe?g|webp`, case-insensitive) in `<layouts.folderName>/` that MATCHES a `layouts.exclude` glob, returned as `layouts/<file>`; else a checked-in DAM image path; else `''`. |
| `layoutFiles` | string[] | Images in `<layouts.folderName>/` that do NOT match any `layouts.exclude` glob, sorted by name. |
| `path` | string | `<components.root>/<name>` (JCR path). |
| `sourcePath` | string | Absolute filesystem path of the `.content.xml` (dev-tool only; redacted in the support bundle). |
| `owner`, `status`, `version` | string | Governance properties (`''` when absent). |
| `tags` | string[] | `governance.tagsProperty` parsed as above. |
| `dialogFields` | `DialogField[]` | See 2.3. |
| `modelClass` | string | Fully-qualified Sling Model class or `''`. |
| `exporter` | boolean | Model source file contains `@Exporter(`. |
| `usageCount` | number | Distinct checked-in pages using it directly or through a proxy. |
| `quality` | `{score, grade, missing[]}` | See 2.6. |

`ScanResult`: `total` = component count; `groups` = `componentGroup` to count (insertion order, not sorted); `components` sorted by `title.localeCompare`; `averageQualityScore` = rounded mean of scores (0 if none). The scan result has no `categories` map (the live Java JSON has both `groups` and `categories`).

#### 2.3 Dialog field extraction (`src/scanner/dialogFields.ts`)

- Documents merged in this order: inline `cq:dialog` object, then `.content.xml` files found by recursive directory walk of `_cq_dialog`, then of `cq:dialog` (directory enumeration order of the OS; a malformed file is skipped and does not hide the others). FileVault splits large dialogs across many files and inlines small ones, hence the merge.
- `fieldsFromDialogDocs` visits EVERY node of every document (depth-first, children after the node). A node is a field when its `name` attribute starts with `./`. There is no whitelist of field types: `resourceType` is stored verbatim from `sling:resourceType` (e.g. `granite/ui/components/coral/foundation/form/textfield`). Tabs, containers, fieldsets, `items`, `multifield`, `composite` are traversed transparently; there is no notion of nesting or of "inside a multifield" in the output.
- Skipped: names ending in `@Delete`, `@TypeHint`, `@DefaultValue`, `@ValueFrom`, `@MoveFrom`, `@CopyFrom`, `@IgnoreBlanks` (Granite helper fields); hidden system fields (`resourceType` ends with `/hidden` AND name matches `^\./(sling|jcr):`); a name already listed (repeated names, e.g. multifield composite children, are listed once).
- Captured per field: `name` (e.g. `./title`), `label` = `fieldLabel`, else `jcr:title`, else the name without `./`, `resourceType`, `required` (`required` is `true` or `{Boolean}true`).
- NOT captured: default values, option lists (select/radio items), descriptions, validation, min/max, `emptyText`, tab/section membership, ordering metadata. Field order = document order.
- Pinned by `test/project-scanner.test.ts` ("reads split dialogs..."): result `['./title','./subtitle']`; `./title@Delete` omitted.

#### 2.4 Super-type chain, `/libs`, proxies

- `/libs` is never scanned and never appears as a catalog entry. Only components under `components.root` are listed; a Core Component proxy in the project (`sling:resourceSuperType="core/wcm/components/button/v2/button"`) is listed like any other component provided it has a `componentGroup`.
- Types are normalised (`#normalizeType`): trim, strip a leading `/apps/` or `/libs/`, strip leading slashes. (`/libs/foundation/x` becomes `foundation/x` and is NOT treated as core.)
- Dialog inheritance (`#inheritsDialog`, `#dialogDocsFor`, depth limit `MAX_SUPER_TYPE_DEPTH = 6`): when the component has no own dialog, walk its super type chain: an ancestor that is a listed project component with its own dialog gives `true`; an ancestor not in the listed set continues through the map of every `sling:resourceSuperType` found under any `/apps/*/components`; reaching a type that starts with `core/wcm/components/` gives `true` WITHOUT inspecting `/libs`. Consequence: a core proxy has `hasDialog: true, dialogInherited: true` and `dialogFields: []`; `dialogFields` of a project-inherited dialog come from the nearest project ancestor that owns one.
- Proxies and usage: a site proxy under another app (`/apps/brand/components/promo` extending `sample-site/components/content/promo`) is not listed; its pages are credited to the library component it extends (test "counts pages (not nodes), credits proxies...": two pages, however many nodes).

#### 2.5 Grouping and ordering

- Three levels exist: `category` (website/brand folder: first path segment under the root), `subCategory` (curated property or componentGroup) and raw `group`. Doc text in `docs-site/docs/usage-manual/configuration-and-governance.md` confirms: Category = website, Sub Category = `subCategoryProperty` value else `componentGroup`.
- Ordering: scanner sorts by title (locale-aware); the generated static JSON sorts by title case-insensitively (`CatalogGeneratorService.java.hbs#run`); the servlet's live traversal sorts by `usageCount` desc then title (`ComponentLibraryServlet.java.hbs#buildCatalog`); the micro-site re-sorts per the Sort control (`updated`, `usage` default, `name`), and orders sections/sub-sections by summed usage (usage mode) or alphabetically (`src/templates/scripts.js.hbs#renderSections`, `#orderSubs`).
- Group badge label strips a leading `<appId> - ` prefix (any dash glyph) at runtime (`scripts.js.hbs#APP_PREFIX_RE`, `#groupLabel`); groups other than `content, common, commerce, form, structure` get a stable hash colour (`#badgeStyle`).

#### 2.6 Quality score (`src/core/quality.ts#assessComponentQuality`)

Additive: author dialog 25, README documentation 20, thumbnail 15, owner 15, lifecycle status 15, version 10 (total 100); a criterion counts when the value is truthy. `missing` lists the labels `author dialog`, `README documentation`, `thumbnail`, `owner`, `lifecycle status`, `version` in that order. Grade: A >= 90, B >= 80, C >= 70, D >= 60, else F.

#### 2.7 Live-repository equivalents (where the generated Java differs from the TS scanner)

| Aspect | TS scanner (project files) | Generated Java (live repo) |
|---|---|---|
| Component detection | `.content.xml` root with `cq:Component` | Resource `jcr:primaryType == cq:Component`, recursion through all descendants (`collectComponents`) |
| Filters | group null/excluded, leaf name, supertype token | identical sets baked in as constants: `EXCLUDED_GROUPS`, `EXCLUDED_LEAF_NAMES`, `EXCLUDED_SUPER_TOKENS` |
| Dialog resolution | own, project ancestors, `core/wcm/components/` assumed | `_cq_dialog` or `cq:dialog` child; else follow `sling:resourceSuperType` via `/apps/<type>` (or absolute path) then `/libs/<type>`, depth guard 6 (`findDialog`); fields read from the resolved dialog resource, so core component fields are real |
| Dialog field rules | as 2.3 | same rules (`collectDialogFields`: `./` prefix, helper suffix regex, hidden system regex, dedupe by name, label from `fieldLabel` then `jcr:title` then name) in JCR child order |
| Thumbnail | files in component folder, layouts fallback, checked-in DAM | generator: none (it always appends `thumbnail` to `missing` and never adds the 15 points, so the static JSON caps at 85); servlet overlay: DAM folder `<assetRoot>/<name>` (`damThumbnail`), and on author a fallback to `/apps` files |
| Dates / tags | none / array or bracket text | `createdAt` from `jcr:created`; `updatedAt` from `jcr:lastModified`, else `cq:lastModified`, else `createdAt`; tags `String[]` or single string |
| `modelClass`, `exporter` | yes | not emitted |
| Usage | static, source-control | `ComponentUsageService.pagesFor(name)` overlay |
| Output extra fields | n/a | `readmePath` (`<path>/README.md` when a `README.md` child exists), `qualityScore`, `qualityGrade`, `qualityMissing`, `createdAt`, `updatedAt` |

### 3. Configuration

#### 3.1 File, loading, merge, precedence

- File: `.component-library.json` at the reactor root (`src/config/loader.ts#configPath`). Schema doc: `src/schemas/component-library.schema.json`, wired in `package.json` `contributes.jsonValidation` as an editor aid ONLY (not enforced by the loader; it is out of date, see Known gaps).
- `loadConfig` steps and verbatim errors: missing file `Config not found: <path>. Run "AEM Component Library: Init" first.`; read failure `Cannot read config file: <msg>`; bad JSON `Invalid JSON in .component-library.json: <msg>`; not an object `.component-library.json must contain a JSON object.`; no usable `appId` `"appId" is required and must be a non-empty string in .component-library.json`; then `migrateConfig`, `deepMerge(getDefaults(appId), migrated)`, `validateConfig`; failures throw `Config validation failed:` followed by one line per error prefixed with `• `.
- `migrateConfig` (pure, does not mutate input): deletes `projectType`; forces `schemaVersion = 2` (so the stored value is ignored and an unversioned file loads); renames `features.groupFilter` to `features.groupFilters` when the new key is absent; copies `serviceUser.systemUser` to `serviceUser.name` when `name` is absent and removes `systemUser`.
- Precedence: built-in defaults (`src/config/defaults.ts#getDefaults(appId)`) < user file. `deepMerge` recurses only into plain objects present on both sides; EVERY ARRAY AND SCALAR IN THE USER FILE REPLACES THE DEFAULT WHOLESALE. Consequences: a user `components.groups.exclude: ["Foo"]` removes the default `.hidden`; a user `components.exclude.leafNames` drops the structural defaults; `hero.stats` is replaced, never appended. Unknown keys pass through untouched (nothing rejects them); an explicit `null` replaces the default and is not guarded (later code may throw).
- Persistence: `saveConfig` writes the FULL merged configuration (defaults included) as pretty JSON, atomically (temp file, mode `0600`, rename). So after `init` or a panel Generate the file pins every default; later default changes do not propagate.
- `getDefaults` derives identity values from `appId`: `oakIndexPrefix(appId)` = first dash-segment of `appId`, non-alphanumerics removed, lower-cased, first 3 chars, fallback `cat`, padded with `x` to at least 2 chars (`acme-widgets` gives `acm`).

#### 3.2 Every key

`A` = `appId`. "Check" = rule enforced by `validateConfig` (3.3). "Used by" lists the verified consumers; `none` means no code or template reads it.

| Key | Type | Default | Check | Semantics / used by |
|---|---|---|---|---|
| `schemaVersion` | `2` | `2` | must be 2 (forced by migration) | Format version. |
| `appId` | string | required (no default) | `^[a-z][a-z0-9-]*$` | Site/app identifier: names the generated `/apps/<A>/...` tree, content paths, default service user, OSGi file suffix, UI prefix stripping. |
| `brand.primary` | color | `#03438E` | `^#[0-9a-fA-F]{3,8}$` | CSS `--pcl-primary` (styles.css). |
| `brand.primaryLight` | color | `#024997` | same | `--pcl-primary-light`. |
| `brand.primaryDark` | color | `#002D62` | same | `--pcl-primary-dark`. |
| `brand.primaryDeeper` | color | `#001B3D` | same | `--pcl-primary-deeper`. |
| `brand.accent` | color | `#4CADE9` | same | `--pcl-accent`. |
| `brand.accentHover` | color | `#3A9AD6` | same | `--pcl-accent-hover` and `--pcl-gold-hover`. |
| `brand.gold` | color | `#FFD700` | same | `--pcl-gold`. |
| `brand.sky` | color | `#00ABE8` | same | `--pcl-sky`. |
| `brand.background` | color | `#F4F7FB` | same | none (not referenced by `styles.css.hbs`; surfaces are hard-coded). |
| `brand.font` | string | `articulat-cf` | non-empty, no `{ } ; < >` or control chars | none (only validated). |
| `brand.fontFallback` | string | `Roboto, sans-serif` | same | `--pcl-font`. |
| `components.root` | path | `/apps/<A>/components` | starts `/apps/`, safe JCR path | The single discovery root (scanner, Java services, RepoInit input). |
| `components.groups.exclude` | string[] | `['.hidden']` | none | Component groups dropped (exact, case-sensitive). Baked into Java as `EXCLUDED_GROUPS`. |
| `components.groups.labels` | map | `{}` | none | none (documented as display labels but unused). |
| `components.exclude.leafNames` | string[] | `container, responsivegrid, parsys, page, xfpage, structure, root` | none | Folder-name exclusion (case-insensitive exact). |
| `components.exclude.superTypeTokens` | string[] | `wcm/components/container`, `wcm/foundation/components/parsys`, `wcm/foundation/components/responsivegrid`, `wcm/components/page`, `wcm/foundation/components/page` | none | Exclude when `sling:resourceSuperType` contains a token (case-insensitive substring). |
| `components.thumbnails.fileNames` | string[] | `thumbnail.png`, `thumbnail.svg`, `thumbnail.jpg` | none | Candidate thumbnail names in order. |
| `components.thumbnails.fallbackIcon` | string | `grid` | none | none. |
| `components.layouts.folderName` | string | `layouts` | none | Per-component folder of layout/variant images. |
| `components.layouts.exclude` | string[] | `['thumbnail.*']` | none | Case-insensitive globs (only `*` is a wildcard; other characters literal, anchored) over file names in the layouts folder; a match removes the file from `layoutFiles` and makes it eligible as thumbnail fallback. |
| `features.search` | bool | `true` | none | none (no template reads it). |
| `features.groupFilters` | bool | `true` | none | none (the filter pills are always rendered). |
| `features.lightbox` | bool | `true` | none | Controls lightbox markup/handlers (body.html, scripts.js). |
| `features.codeSnippets` | bool | `true` | none | Controls HTL snippet blocks (scripts.js). |
| `features.readme` | bool | `true` | none | Controls README rendering (scripts.js). |
| `features.darkMode` | bool | `false` | none | none. |
| `features.qualityScore` | bool | `false` | none | Governance view: metrics strip and Status/Owner/Quality facets (body.html, scripts.js); also the sidebar tree. |
| `features.dependencyGraph` | bool | `true` | none | none. |
| `features.accessibility` | bool | `true` | none | none. |
| `output.servletPackage` | string | `com.<A with - as .>.core.servlets` | `^[a-zA-Z][a-zA-Z0-9]*(\.[a-zA-Z][a-zA-Z0-9]*)*$` | Java package and directory of all generated Java; init overrides it with the detected `javaPackage`. |
| `output.clientlibCategory` | string | `<A>.componentlibrary` | `^[a-zA-Z0-9._-]+$` | `categories` of the generated clientlib; `customheaderlibs/customfooterlibs`. |
| `output.contentPath` | path | `/content/<A>/component-library` | starts `/content/`, safe JCR path | Catalog page created by RepoInit; dispatcher rules. |
| `output.pageTitle` | string | `Component Catalog` | none | `jcr:title` of the page component and of the RepoInit page. |
| `output.pageResourceType` | string | `<A>/components/page/componentlibrary` | `^[a-z0-9][a-z0-9/_-]*$` | `sling:resourceType` of the content page and the servlet binding. It does NOT move the generated component folder (always `apps/<A>/components/page/componentlibrary`). |
| `output.pageSuperType` | string | `core/wcm/components/page/v3/page` | same regex | `sling:resourceSuperType` of the page component. |
| `output.assetRoot` | path | `/content/dam/<A>/catalog` | starts `/content/dam/`, safe JCR path | DAM folder for thumbnails/gallery AND location of the snapshot file `components-catalog.json`. |
| `serviceUser.name` | string | `<A>-componentlibrary-service` | non-empty; `^[a-zA-Z0-9._-]+$` | System user created by RepoInit. |
| `serviceUser.subServiceName` | string | `component-library` | `^[a-zA-Z0-9._-]+$` | Sub-service name in the user mapping and `getServiceResourceResolver`. |
| `serviceUser.bundleSymbolicName` | string | `<A>.core` | non-empty | Bundle in the user mapping; must equal the real bundle's symbolic name. |
| `hero.badge` | string | `<A>` | none | Hero badge (XML-escaped). |
| `hero.titlePrefix` | string | `<A>` | none | Title and top bar. |
| `hero.titleHighlight` | string | `Component Catalog` | none | Highlighted part of title. |
| `hero.description` | string | `The unified component ecosystem — auto-discovered from the <A> codebase.` | none | Hero text. |
| `hero.stats` | `{label,value}[]` | `[{label:'Version', value:'v1.0'}]` | none | Extra hero stat tiles. |
| `hero.footerText` | string | `<A> — Enterprise Component Catalog · Auto-Discovered Design System` | none | Footer. |
| `catalog.deploymentTarget` | `'author'` | `author` | must be `author` | Gate only; validation message `catalog.deploymentTarget must be "author" for the AEMaaCS enterprise catalog`. |
| `catalog.cacheSeconds` | int | `60` | integer 0..3600 | Servlet response cache TTL and `Cache-Control: private, max-age`. |
| `catalog.pageSize` | int | `250` | integer 25..1000 | Servlet default page size; the client requests `?offset=..&limit=<pageSize>`. |
| `catalog.usageCron` | Quartz cron | `0 0 2 * * ?` | non-empty, only `-0-9*?/,` and whitespace | Usage index rebuild schedule. |
| `catalog.generatorCron` | Quartz cron | `0 30 2 * * ?` | same | Snapshot (static JSON) regeneration schedule. |
| `catalog.requirePublishedUsage` | bool | `false` | none | Hide components with zero usage (fails open when no usage data). |
| `catalog.usageIndexName` | string | `<prefix>.componentUsage-custom-2` | `^[a-z0-9]{2,5}\.[A-Za-z0-9-]+-custom-\d+$` | Name of the Oak Lucene index node; `-custom-1` generates the legacy analyzed definition. |
| `catalog.serveOnPublish` | bool | `false` | none | Servlet also answers on publish; also triggers the dispatcher rules file. |
| `governance.policyFile` | path | `.aem-catalog-policy.json` | non-empty, not absolute, no `..` segment | Doctor policy location (dev tool). |
| `governance.ownerProperty` | JCR property | `catalogOwner` | `^[a-zA-Z_][a-zA-Z0-9:_-]*$` | Component property read as owner. |
| `governance.statusProperty` | JCR property | `catalogStatus` | same | Lifecycle status. |
| `governance.versionProperty` | JCR property | `catalogVersion` | same | Version. |
| `governance.tagsProperty` | JCR property | `catalogTags` | same | Tags. |
| `taxonomy.categoryLabels` | map key to label | `{}` | key `^[a-zA-Z0-9._-]+$`; label a string without `<`, `>` or control chars | Display names for category keys. |
| `taxonomy.subCategoryProperty` | JCR property | `catalogSubCategory` | `^[a-zA-Z_][a-zA-Z0-9:_-]*$` | Curated sub-category property. |
| `taxonomy.siteDomains[]` | `{category, prodDomain, stageDomain, shortenPath}` | `[]` | category `^[a-zA-Z0-9._-]+$`; domains empty or `^https?://.+`; `shortenPath` empty or `^/[^\s<>&"']*$` | Per-site public domain mapping for "where used" links; non-empty list activates `SiteDomainService` generation. Blank domains/shortenPath are valid ("not configured"). |

Other defaults: none. `components.root`, `output.contentPath`, `output.assetRoot` additionally pass `isSafeJcrPath`: no `..`, no backslash, quotes, angle brackets or control chars, and every segment matches `^[a-zA-Z0-9._:-]+$`.

#### 3.3 Validation messages (verbatim, `src/config/loader.ts#validateConfig`)

`appId is required`; `appId must start with a lowercase letter and contain only lowercase letters, numbers, and hyphens`; `schemaVersion must be 2`; `output.servletPackage is required`; `output.servletPackage must be a valid Java package name (e.g. com.example.core.servlets)`; `output.contentPath must start with /content/`; `output.contentPath contains unsafe path segments`; `output.pageResourceType is required`; `output.pageResourceType must be a safe relative resource type`; `output.pageSuperType is required`; `output.pageSuperType must be a safe relative resource type`; `output.assetRoot must start with /content/dam/`; `output.assetRoot contains unsafe path segments`; `output.clientlibCategory is required`; `output.clientlibCategory contains unsupported characters`; `serviceUser.name is required`; `serviceUser.bundleSymbolicName is required`; `serviceUser.name contains unsupported characters`; `serviceUser.subServiceName contains unsupported characters`; `brand.<field> must be a valid hex color (got "<value>")`; `brand.<font|fontFallback> contains unsafe CSS characters`; `components.root must start with /apps/`; `components.root contains unsafe path segments`; `catalog.deploymentTarget must be "author" for the AEMaaCS enterprise catalog`; `governance.<name> must be a valid JCR property name`; `governance.policyFile must be a project-relative path without parent traversal`; `taxonomy.subCategoryProperty must be a valid JCR property name`; `taxonomy.categoryLabels key "<k>" must be a safe folder segment`; `taxonomy.categoryLabels["<k>"] must be a safe label`; `taxonomy.siteDomains category "<c>" must be a safe folder segment`; `taxonomy.siteDomains["<c>"].prodDomain must start with http:// or https://, or be empty` (and `.stageDomain` likewise); `taxonomy.siteDomains["<c>"].shortenPath must be an absolute path (e.g. /content/mysite), or be empty`; `catalog.cacheSeconds must be an integer between 0 and 3600`; `catalog.pageSize must be an integer between 25 and 1000`; `catalog.usageCron must be a valid quartz cron expression`; `catalog.generatorCron must be a valid quartz cron expression`; `catalog.usageIndexName must follow the AEMaaCS custom-index convention <prefix>.<indexName>-custom-<version>, e.g. "acme.componentUsage-custom-1" (2-5 char lowercase prefix, and the -custom-<number> suffix is mandatory)`.

Not validated: `components.exclude.*`, `components.thumbnails.*`, `components.layouts.*`, `components.groups.*`, `features.*` value types, `hero.*`, `output.pageTitle`, `catalog.requirePublishedUsage`, `catalog.serveOnPublish`, the cron fields beyond a character whitelist. Values reach Java via the `javaString` helper (JSON-quoted), OSGi JSON via `osgiString`, XML via `xml`, so free text is escaped at render time, not at validation time. Defaults can themselves fail validation (an `appId` segment starting with a digit, e.g. `my-2024-site`, yields default package `com.my.2024.site.core.servlets`).

#### 3.4 How filters work

| Filter | Applies to | Match rule | Default |
|---|---|---|---|
| `components.groups.exclude` | `componentGroup` of each component | exact string equality, case-sensitive | `.hidden` |
| missing `componentGroup` | each component | component is dropped (cannot be re-included) | always |
| `components.exclude.leafNames` | last folder name | lower-cased equality | `container, responsivegrid, parsys, page, xfpage, structure, root` |
| `components.exclude.superTypeTokens` | `sling:resourceSuperType` | lower-cased substring | five `wcm/...` tokens |
| `components.layouts.exclude` | image file names in the layouts folder | case-insensitive glob, `*` only | `thumbnail.*` |
| `catalog.requirePublishedUsage` | runtime listing | hide zero-usage components; ignored when the usage index is empty | `false` |
| `components.root` | scope | single prefix path under `/apps` | `/apps/<A>/components` |

There are NO include lists, NO path include/exclude patterns, NO regular expressions and no per-category filters in configuration. The same three exclusion sets are applied by the scanner, `CatalogGeneratorService` and `ComponentLibraryServlet` (each re-implements the checks with the same rules, verified in `#addComponent`/`#isStructural`), and are also rendered into `ComponentDuplicateService` from the same config values (its use of them was not read).

#### 3.5 Many groups (40+): where it is handled

User feedback: the group filter must work well with more than 40 groups. Implementation found (micro-site front end, not the config side):

- Code: `src/templates/scripts.js.hbs#renderListing` (pill construction), `#MAX_PILLS` (`= 8`), `#buildMoreMenu`, `#bindMoreMenu`, `#bindPills`, `#clearCategoryPills`, `#closeMoreMenu`; styling `src/templates/styles.css.hbs` classes `.pcl-pill--more`, `.pcl-more`, `.pcl-more__search`, `.pcl-more__list`, `.pcl-more__item`, `.pcl-more__empty`; container `#pcl-filter-pills` in `src/templates/body.html.hbs`; CHANGELOG 2.3.0 ("Many component groups no longer break the filter bar").
- Test: `test/catalog-dom.test.ts` "collapses 40+ groups into a searchable "more" menu instead of 40 pills" (45 categories).
- Behaviour (verbatim UI text in quotes):
  - The pills are built from `data.categories` (category = website folder, label from `taxonomy.categoryLabels`), NOT from `componentGroup`, although the menu text says "groups".
  - The threshold is more than 8 categories (`MAX_PILLS = 8`), not 40. Above it: the `MAX_PILLS - 2 = 6` categories with the highest component counts (ties by name) get a pill (displayed in alphabetical order), the rest go into the overflow set. "All" and "Favorites" pills are always present; a button `N more ▾` (attribute `data-more-label`, `aria-haspopup`, `aria-expanded`) opens the menu.
  - Menu (`#pcl-more-menu`, fixed position so a horizontally scrolling strip cannot clip it, width `min(320px, viewport - 16)`, list height `min(320px, 50vh)`): a search input with placeholder `Filter N groups…` and aria-label `Filter groups` (case-insensitive substring), one button per overflow category with its count, empty text `No matching groups`. Opening clears the search and focuses it; Escape closes and returns focus to the button; an outside click, window resize closes it; scrolling repositions it.
  - Selecting an overflow item makes the More button active, shows the category name as its label, stores it in `data-filter`, writes `?category=<name>` to the URL and filters. Picking "All" or a regular pill resets the More button to `N more`. If the URL names an overflow category, the More button renders as active with that name; an unknown `?category=` is cleared.
  - The only explicit key handler inside the menu is Escape.
- The configuration side has no group picker: `components.groups.exclude` is editable only in JSON (`src/webview/catalogTabs/configureTab.ts` has no group/exclude UI; panel fields listed in 3.6). The sidebar tree lists groups as collapsed nodes (`src/sidebar/treeProviders.ts`).
- `unclear: whether the feedback refers to the micro-site filter bar (implemented) or to a group-selection control in the new Setup console (no precedent in this code)`.

#### 3.6 Configure panel merge semantics (VS Code, but the merge rule is a spec)

`src/webview/panelSelections.ts` (pure, no vscode dependency): `loadExistingOrDefault` = saved config if it loads, else fresh defaults (also on a load error). `applySelections(project, message)` starts from that merged config and changes only: `output.servletPackage` (ALWAYS reset to the detected `project.javaPackage`, overriding a hand-set value); `hero.badge` and `hero.titlePrefix` = brand name (`message.brandName` sanitised: remove `< > & " ' { }`, collapse whitespace, max 40, else `prettyBrand(appId)` = first dash-segment capitalised); `hero.footerText` = `<brand> — Component Catalog · Auto-discovered design system`; `hero.description` default sentence then `message.description` (sanitised, max 240) when given; brand colours from `message.primary/accent/background` only when `^#[0-9a-fA-F]{6}$` (else keep), with derived shades `primaryLight = +8% lighter`, `primaryDark = 20% darker`, `primaryDeeper = 40% darker`, `accentHover = 12% darker` (linear blend toward white/black, `#panelSelections.ts#shade`); `output.pageTitle` and `hero.titleHighlight` = `message.title` (sanitised, max 80) when non-empty; `taxonomy.subCategoryProperty` when it matches the JCR property regex; all nine `features.*` set to `message.features[key] === true` (missing means false); `taxonomy.siteDomains` REPLACED by the sanitised rows (invalid or duplicate category drops the row; malformed domain/shortenPath becomes `''`; no rows or no array gives `[]`). Everything else (requirePublishedUsage, usageIndexName, categoryLabels, governance names, ...) survives untouched (test). `currentSelections` pre-seeds one empty site-domain row per `categoryLabels` key when none is saved. Presets: `TITLE_PRESETS` (Component Catalog, Design System, Component Library, UI Library, Pattern Library) and swatches (UI only).

### 4. Generation pipeline

Entry: `src/core/generation.ts#buildGenerationPlan` then `#applyGenerationPlan`. Used by VS Code (`src/commands/generate.ts#executeGeneration`, `#runGeneration`), the Configure panel and the CLI. Files are written into the user's Maven project; in the new product the equivalent is writing repository content/OSGi state, so this section is the semantic spec of ownership, replacement and removal.

#### 4.1 Artifacts (every file; paths relative to the reactor root; `<core>` = `core` or `bundle`, `<apps>` = `ui.apps` or `content`; `<pkg>` = `output.servletPackage` with dots as slashes)

| # | Path | Kind | Template | Template variables |
|---|---|---|---|---|
| 1 | `<core>/src/main/java/<pkg>/ComponentUsageService.java` | java | `ComponentUsageService.java.hbs` | `package`, `componentRoot`, `subServiceName`, `catalogContentRoot` (`/content/<A>`), `usageCron`, `hasSiteDomains` (siteDomains non-empty) |
| 2 | `.../ComponentLibraryServlet.java` | java | `ComponentLibraryServlet.java.hbs` | `package`, `appId`, `componentRoot`, `assetRoot`, `staticCatalogDamPath` (`<assetRoot>/components-catalog.json`), `staticCatalogContentPath` (`/content/<A>/catalog-data`), `resourceType` (= `output.pageResourceType`), `subServiceName`, `excludedGroups`, `excludedLeafNames`, `excludedSuperTypeTokens`, `thumbnailFileNames`, `layoutFolderName`, `layoutExclude`, `ownerProperty`, `statusProperty`, `versionProperty`, `tagsProperty`, `subCategoryProperty`, `categoryLabels` (`[{key,label}]`), `cacheSeconds`, `pageSize`, `requirePublishedUsage`, `serveOnPublish` |
| 3 | `.../CatalogGeneratorService.java` | java | `CatalogGeneratorService.java.hbs` | `package`, `componentRoot`, `subServiceName`, `staticCatalogDamPath`, `staticCatalogContentPath`, `generatorCron`, `excludedGroups`, `excludedLeafNames`, `excludedSuperTypeTokens`, `categoryLabels`, owner/status/version/tags property names, `subCategoryProperty` |
| 4 | `.../ComponentFingerprint.java` | java | `ComponentFingerprint.java.hbs` | `package` |
| 5 | `.../ComponentDuplicateService.java` | java | `ComponentDuplicateService.java.hbs` | `package`, `componentRoot`, `subServiceName`, `excludedGroups`, `excludedLeafNames`, `excludedSuperTypeTokens`, `categoryLabels`, governance property names, `subCategoryProperty` |
| 6 | `<apps>/src/main/content/jcr_root/apps/<A>/components/page/componentlibrary/.content.xml` | htl | `componentDef.content.xml.hbs` | `appId`, `pageTitle`, `pageSuperType` (emits `componentGroup=".hidden"`) |
| 7 | `.../componentlibrary/body.html` | htl | `body.html.hbs` | `appId`, `hero`, `features` |
| 8 | `.../componentlibrary/customheaderlibs.html` | htl | `customheaderlibs.html.hbs` | `clientlibCategory` |
| 9 | `.../componentlibrary/customfooterlibs.html` | htl | `customfooterlibs.html.hbs` | `clientlibCategory` |
| 10 | `<apps>/.../jcr_root/apps/<A>/clientlibs/clientlib-componentlibrary/.content.xml` | clientlib | inline string | `cq:ClientLibraryFolder`, `allowProxy="{Boolean}true"`, `categories="[<clientlibCategory>]"` |
| 11 | `.../clientlib-componentlibrary/js.txt` | clientlib | inline | `#base=js\nscripts.js\n` |
| 12 | `.../clientlib-componentlibrary/css.txt` | clientlib | inline | `#base=css\nstyles.css\n` |
| 13 | `.../clientlib-componentlibrary/js/.content.xml` | clientlib | inline | `nt:folder` |
| 14 | `.../clientlib-componentlibrary/js/scripts.js` | clientlib | `scripts.js.hbs` | `appId`, `features`, `components`, `hero`, `catalog` |
| 15 | `.../clientlib-componentlibrary/css/.content.xml` | clientlib | inline | `nt:folder` |
| 16 | `.../clientlib-componentlibrary/css/styles.css` | clientlib | `styles.css.hbs` | `brand`, `features` |
| 17 | `ui.config/src/main/content/jcr_root/apps/<A>/osgiconfig/config/org.apache.sling.serviceusermapping.impl.ServiceUserMapperImpl.amended~<A>-componentlibrary.cfg.json` | osgi | `serviceUserMapper.cfg.json.hbs` | `bundleSymbolicName`, `subServiceName`, `serviceUserName`; content `{"user.mapping": ["<bundle>:<subService>=<user>"]}` |
| 18 | `.../osgiconfig/config/org.apache.sling.jcr.repoinit.RepositoryInitializer~<A>-componentlibrary.cfg.json` | osgi | `repoinit.cfg.json.hbs` | `serviceUserName`, `contentPath`, `componentRoot`, `appId`, `assetRoot`, `pageResourceType`, `pageTitle`, `pagePaths` (`[{path, target}]`: each ancestor from the second segment of `contentPath`, `target` = last), `usageIndexName` (of these the template actually uses `serviceUserName`, `appId`, `assetRoot`, `pageResourceType`, `pageTitle`, `pagePaths`) |
| 19 | `<apps>/src/main/content/jcr_root/_oak_index/<catalog.usageIndexName>/.content.xml` | content | `oakIndex.content.xml.hbs` | `analyzed` = name matches `-custom-1$` |
| 20 (opt.) | `<core>/src/main/java/<pkg>/SiteDomainService.java` | java | `SiteDomainService.java.hbs` | `package`, `ocdName` (`<A> - Site Domain Mapping`), `exampleEntry` (`<firstCategory>=https://www.example.com=/content/<firstCategory>`), `siteDomainCategories` (`[{category, entry:'<category>='}]`); only when `taxonomy.siteDomains` has a non-blank category |
| 21-22 (opt.) | `ui.config/.../osgiconfig/config.prod/<servletPackage>.SiteDomainService.cfg.json` and `config.stage/...` | osgi | `siteDomainService.cfg.json.hbs` | `siteDomains` = per unique category `"<category>=<domain>=<shortenPath>"` (prod uses `prodDomain`, stage `stageDomain`, `shortenPath` in both); never under `config.author` |
| 23 (opt.) | `component-catalog-dispatcher-filters.any` (reactor root, loose file) | content | `dispatcherFilters.any.hbs` | `appId`, `contentPath`, `assetRoot`; only when `catalog.serveOnPublish` is true |

Without site domains and with `serveOnPublish=false` there are exactly 19 items (pinned by test). Generation order: servlet(5), page component(4), clientlib(7), osgi(2), site-domain service(0-1), site-domain osgi(0-2), oak index(1), dispatcher(0-1) (`#buildGenerationPlan`). Fixed names: page component folder and clientlib folder do not follow `output.pageResourceType`; only `appId` places them.

RepoInit content (template `repoinit.cfg.json.hbs`, spec-relevant): `create service user <user> with forced path system/cq:services/<A>`; `create path (sling:OrderedFolder) /content` and `<assetRoot>`; `set principal ACL for <user>` allowing `jcr:read on /apps`, `jcr:read,rep:write,jcr:versionManagement on <assetRoot>`, `jcr:read,rep:write on /content/<A>`, `jcr:read on /content`; `/conf/<A>/settings/wcm/templates/component-library-page` template; the `cq:Page` chain to `contentPath` with `sling:resourceType`, `jcr:title` and `cq:template`. The Oak index is deliberately not created by RepoInit (test).

Template engine (`src/utils/templateEngine.ts`): Handlebars with `noEscape: true`; templates located at `../src/templates`, `../templates` or `cwd/src/templates` (Node-specific). Helpers: `eq`, `unless_eq`, `json`, `join`, `replace`, `pkgPath`, `javaString` (JSON string literal), `osgiString` (JSON string without quotes), `xml` (escapes `& < > " '`). Template registry (`src/core/templateRegistry.ts`): SHA-256 per `.hbs`, plus digest; dev-tool only.

#### 4.2 Steps in order

Plan (`buildGenerationPlan`, side-effect free):
1. `validateConfig` (3.3); failure throws `Configuration is invalid:` plus `- <error>` lines.
2. `resolveAemPaths` (1); every returned path is checked to be inside the reactor root (`Generated output escapes the AEM project root: <path>`); missing modules throw `None of the required modules ("core" or "bundle") were found under <root>` / `Required AEMaaCS module "ui.config" not found at <path>`.
3. Render all artifacts (4.1) in memory.
4. `ensureUniqueArtifacts`: duplicate relative path throws `Generator produced duplicate output: <path>`.
5. `loadManifest`: `.aem-catalog-manifest.json` (schemaVersion 2) or null; legacy `.clgen-manifest.json` is converted (absolute paths made relative, entries outside the project ignored, `kind` inferred from the file name); an unparseable manifest throws.
6. `configHash` = first 16 hex of SHA-256 over a key-sorted stable JSON of the config (recorded in manifest/audit/transaction; never used to skip work).
7. Classify each artifact (`#planArtifact`): file absent gives `create`; identical content gives `unchanged`; differing content whose CURRENT hash equals the manifest hash gives `update` (owned and unmodified); differing content otherwise (not in manifest, or edited since) gives `conflict` (reason `Existing content is not owned by the current manifest or was manually modified.`). Hash = first 16 hex of SHA-256 of UTF-8 text (no newline normalisation). A line-diff is stored per item (`createDiff`: trims common head/tail, LCS over the middle, 200 line cap, `... diff truncated ...`).
8. Orphans = manifest paths not produced now, classified `missing` (file gone), `remove` (current hash equals manifest hash) or `modified` (edited). Every orphan path is checked to be inside the root.

Apply (`applyGenerationPlan`):
1. `ensureFilterCoverage` and `ensureOakIndexPackagingAllowed` (4.5), even for a no-op apply.
2. `actionable` = `create` + `update` + (`conflict` when `overwriteConflicts`). `removals` = orphans `remove` + (`modified` when `overwriteConflicts`). If `isCancelled()` already: throw `Generation cancelled before changes were applied.`
3. Nothing actionable and no removals: if only `missing` orphans exist their manifest entries are dropped; return (no transaction).
4. `acquireLock` (4.4). Throws `Another generation is in progress (pid <pid>, <actor>, started <iso>). Wait for it to finish, or clear the stale lock if that process is gone.`
5. Transaction id `<ISO timestamp with : and . replaced by ->-<pid>`; folder `.aem-catalog/backups/<id>/files`; copy current manifest to `backups/<id>/.aem-catalog-manifest.json`; write `transaction.json` (records per file: path, existed, mode, beforeHash, afterHash, removed) BEFORE touching anything.
6. For each actionable item: cancellation check (throws `Generation cancelled; all applied changes were rolled back.`); copy the existing file to the backup; write via temp file in `.aem-catalog/tmp` and rename (falls back to a sibling temp file on `EXDEV`), file mode preserved (new files `0644`).
7. For each removal: back up, `unlink`, then `removeEmptyParents` (deletes now-empty folders upward, stopping at a folder named `jcr_root`, at the reactor root, or at the first non-empty folder).
8. Rebuild the manifest from scratch: new `configHash`; every plan item is recorded with the hash of the generated content, EXCEPT unapplied conflicts, which keep their previous manifest entry (if any); hand-edited orphans that were kept stay tracked with their old entry; removed or missing orphans disappear. Save atomically (mode `0600`).
9. Rewrite `transaction.json`, append `audit.jsonl` (`outcome: applied`), return the summary (`created`, `updated` = update + overwritten conflicts, `unchanged`, `skipped` = unapplied conflicts, `removed`, per-file actions `create|update|unchanged|conflict|skipped|removed`).
10. Any exception: restore every applied file from backup (delete files that did not exist before), restore or delete the manifest, audit `failed-and-rolled-back`, rethrow.

Rollback (`#rollbackLastGeneration`): picks the newest transaction folder (by name) without `rolledBackAt`, restores every file in its record (including removed orphans) and the manifest, stamps `rolledBackAt`, audits `manual-rollback`. Errors: `No generation transaction is available to roll back.` / `All recorded generation transactions have already been rolled back.` Rollback takes no lock and does not undo the `filter.xml`/POM patches. Backups are never pruned.

#### 4.3 The stale-data guarantee

Requirement: after a config change and regenerate, old output is replaced and nothing stale remains. How the extension achieves it, exactly:

1. **Full re-render, never patch.** Every artifact is rendered from the whole config each time. A changed artifact is overwritten whole (`update`) when it is unmodified since it was generated (hash equals manifest hash).
2. **Manifest ownership.** `.aem-catalog-manifest.json` (reactor root, intended to be committed): `{schemaVersion: 2, generatorVersion, generatedAt, configHash, files: {<relative path>: {hash, generatedAt, kind}}}`. A file is "ours" only if it is listed and still hashes to the listed value.
3. **Orphan deletion.** Any manifest path the new config no longer produces is deleted (with backup) when unmodified: examples that change paths are `output.servletPackage` (all Java files move), `appId` (the whole `/apps/<A>/...` tree and OSGi suffix), `catalog.usageIndexName` (old `_oak_index/<old>` node), emptying `taxonomy.siteDomains` (SiteDomainService.java plus both `.cfg.json`), `catalog.serveOnPublish` true to false (the `.any` file). Empty folders left behind are removed up to `jcr_root`.
4. **Hand-edited files are protected.** A modified orphan is reported (`KEEP      <path> (hand-edited; removed only with --force)`, Doctor `Generated file is orphaned`) and kept unless `overwriteConflicts` (CLI `--force`, VS Code "Fresh (overwrite my edits)"). A modified current artifact is `conflict` and skipped unless forced. This is the only intentional residue.
5. **Idempotence.** A second run with the same config reports all `unchanged` and no orphans (tests).
6. **Recoverability.** Every run is a backed-up transaction; Roll Back restores the previous state, including deleted orphans (test).

What is never touched (even by a forced run): files not in the manifest (the archetype's own `~<A>` OSGi files, hand-written sources, anything unowned, including a file merely sharing a generated folder), `.component-library.json`, the policy file, `.aem-catalog/` history, and any live AEM repository (RepoInit scripts are additive: changing `contentPath`, `assetRoot` or the service user leaves the old pages, folders, users and ACLs in a deployed instance). Side edits made by `ensureFilterCoverage` and `ensureOakIndexPackagingAllowed` are additive and never reverted (stale `filter.xml` roots for an old `appId` or old index name stay).

Residual risks (facts from code): (a) with no committed manifest (fresh clone, or manifest deleted) previous output is unowned, so differing files become conflicts and old-name files are never removed; (b) the manifest is only rewritten when the apply has something to do; (c) the plan is built before the lock is taken and files are not re-hashed at apply time; (d) the generated runtime does not share the guarantee, see (e); (e) RUNTIME SNAPSHOT: `CatalogGeneratorService.run` replaces `components-catalog.json` (DAM `jcr:data`, fallback `/content/<A>/catalog-data` property `catalogJson`) on each run, but SKIPS the write, keeping the old JSON, when the service user cannot see the root or its children, when a LoginException or any exception occurs, and when the scan returns zero components ("skipping DAM write to preserve existing data"); exclusions are baked into the Java at generation time; the servlet uses the static JSON as the membership list (`ComponentLibraryServlet.java.hbs#buildCatalog`, `#overlayLiveData`) and only overlays usage, duplicates, images and quality, so a changed exclusion filter only takes effect after the new bundle is deployed AND the generator runs again (one-shot 10 minutes after activation plus `generatorCron`); the UI shows `Component definitions in this catalog were last generated N days ago. Newly deployed components may be missing until the next run.` after 7 days (`scripts.js.hbs#staleNotice`).

Tests pinning the guarantee: `test/generation.test.ts` "regenerating after a configuration change" (removes files the new configuration no longer produces and rolls that back; keeps a hand-edited orphan unless forced) and "transactional generation" (idempotent; conflicts preserved then forced; rollback). Detail in section 9.

#### 4.4 Lock, state directory, audit

Project-local state `.aem-catalog/` (git-ignored in the extension's own repo; nothing in `src` writes a `.gitignore` for the user's project): `generation.lock`, `backups/<id>/{transaction.json, .aem-catalog-manifest.json, files/**}`, `tmp/`, `audit.jsonl` (one JSON line per run/rollback/remediation: timestamp, transactionId, actor, outcome, configHash, per-file before/after hashes, no content), `remediation-backups/<timestamp>/`. Lock (`src/utils/lock.ts`): JSON `{pid, actor, hostname, createdAt}`, TTL `STALE_LOCK_MS` = 10 minutes; stale when older than the TTL, or (same host) the PID is gone; a fresh lock from another host is never stale; `acquireLock` throws if a different live PID holds it; release only deletes the lock it owns; `clearStaleLock` refuses a live lock (`The generation lock is held by a live process (pid <pid>); refusing to clear it.`). Path safety (`src/utils/pathSecurity.ts`): `assertPathInside` resolves symlinks of the deepest existing ancestor; escape throws `<label> escapes the AEM project root: <path>`. All dev-tool specific except as a pattern for single-flight generation.

#### 4.5 Side effects outside the artifact set (project-build specific)

- `src/core/filterCoverage.ts#ensureFilterCoverage`: loads the config from disk, then adds missing `<filter root="..."/>` entries (additive, idempotent, creates `filter.xml` if absent, swallows all errors) to `<apps>/src/main/content/META-INF/vault/filter.xml` for `/apps/<A>/components`, `/apps/<A>/clientlibs` and `/oak:index/<usageIndexName>` (exact node, never bare `/oak:index`), and to `ui.config/.../filter.xml` for `/apps/<A>/osgiconfig`. A root is covered when equal to or below an existing rule.
- `src/core/oakIndexPackaging.ts#ensureOakIndexPackagingAllowed`: best-effort regex patching of `ui.apps/pom.xml` and `ui.apps.structure/pom.xml`: `allowIndexDefinitions=true`, `noIntermediateSaves=true`, `immutableRootNodeNames` = `apps,libs,oak:index` in the `jackrabbit-packagetype` validator, and `<filter><root>/oak:index</root></filter>` in `ui.apps.structure`. (Note: it patches `ui.apps` literally, not `content`.)

### 5. Doctor, preflight and remediation

Classification key for the live-AEM Setup console: KEEP = still meaningful against a live repository; ADAPT = idea survives but the check target changes; DROP = depends on project files, Maven, VS Code or the local file tree.

#### 5.1 Structural gate (`src/core/preflight.ts#checkGenerationPrerequisites`)

Used before Configure/Generate/init. Returns `{ok, platform, failures[]}`. Failure messages (verbatim): `No supported AEM reactor was detected at this location. A recognized AEM as a Cloud Service or AEM as a Managed Service (AMS) Maven reactor is required.`; `The ui.config module is missing. It is required on both AEMaaCS and AEM AMS projects to generate the service-user mapping and RepoInit (repository initializer) configuration the catalog depends on.`; `The core (or bundle) module is missing. It is required to host the generated catalog servlet.`; `The ui.apps (or content) module is missing. It is required to host the generated page component and clientlib.`; `The all module is missing. It is required as the aggregator package for the generated content.` Checks directories only. DROP (project layout).

#### 5.2 Preflight (`#runPreflight`, report `{schemaVersion:1, generatedAt, projectRoot, checks[], summary:{passed, failures, warnings}}`; `passed` = zero `fail`)

| id | status when not OK | What it verifies / message intent | Auto-fix (`remediationId`) | Live-AEM |
|---|---|---|---|---|
| `workspace-trust` | fail `Workspace is not trusted` (detail `Trust the workspace to allow the generator to write files.`) | Only emitted when the caller passes `trusted` (VS Code); pass title `Workspace is trusted` | none | DROP (VS Code) |
| `platform-detected` | fail `No supported AEM reactor detected` | Reactor rule (1); pass title `Detected AEMaaCS|AEM AMS project “<artifactId>”` | none | DROP |
| `ui-config-present` | fail `ui.config module is missing` | `ui.config` directory exists | none | DROP |
| `required-modules` | fail `Required Maven modules are missing`, detail `Missing: <list>.` (`core (or bundle)`, `ui.apps (or content)`, `ui.config`, `all`) | Directory presence, alt naming accepted | none | DROP |
| `catalog-config` | fail `Catalog configuration is missing` (detail `No .component-library.json was found.`) / `Catalog configuration is invalid` (detail = load or validation errors joined by `; `) | Config file exists and passes `validateConfig`; pass titles `Catalog configuration is present and valid` / `Catalog configuration is valid` | `create-config` only for the missing case | KEEP (validation rules 3.3), file part DROP |
| `state-writable` | fail `Not writable: project state directory (.aem-catalog)`, detail `Grant write permission to <rel>.` | Nearest existing ancestor of `.aem-catalog` is writable; pass `Writable: project state directory (.aem-catalog)` | none | DROP |
| `components-present` | fail `Components could not be scanned` / `No components found` (detail `Nothing was discovered under <components.root>.`) | Scan finds at least one component; pass `<n> components discovered` | none | ADAPT: configured root resolvable and readable by the service user, at least one component after filters |
| `governance-metadata` | warn `<n> component(s) missing governance metadata` (detail `Owner, status, or version is unset; the catalog will show them as “Unset”.`) | Count of components lacking any of owner/status/version; pass `All components carry governance metadata` | `scaffold-governance-metadata` | KEEP as informational count |
| `readme-coverage` | warn `<n> component(s) missing a README` (detail `Detail pages will show no documentation for these components.`) | Count without README; no pass entry is emitted | `scaffold-readme` | KEEP as informational count |
| `write-targets` | fail `A generation target is not writable`, detail `Cannot write to: <paths>.` | Literal `core/src/main/java`, `ui.apps/src/main/content`, `ui.config/src/main/content` writable (does not use `bundle`/`content`: for alt-named reactors the nearest existing ancestor is tested); pass `Generation targets are writable` | none | DROP |
| `generation-lock` | warn `A stale generation lock was found` (detail `Left by pid <pid> (<actor>) at <iso>.`) / fail `A generation is already in progress` (detail `Held by pid <pid> (<actor>) since <iso>.`) | Lock file state; pass `No competing generation is in progress` | `clear-stale-lock` (see Known gaps: not a registered remediation) | ADAPT: single-flight guard for the generate job (cluster safe) |
| `generation-plan` | fail `Generation plan cannot be built` / warn `<n> artifact(s) have unowned changes` (detail `These files were hand-edited and will be preserved unless you force an overwrite.`) | `buildGenerationPlan` succeeds; conflicts counted; pass `Generation plan builds cleanly (<n> artifacts)` | none | ADAPT: "plan can be built" = config valid and paths resolve; hand-edit conflicts DROP |

Checks 7-12 only run when a valid config is available. CLI: `formatPreflight` prints `AEMaaCS generation preflight — READY|BLOCKED`, glyphs `✔ ▲ ✖`, `[id] title`, detail, `fix: <id>`.

#### 5.3 Doctor (`src/core/doctor.ts#runDoctor`; report `{schemaVersion:1, generatedAt, projectRoot, project, policy, findings[], summary:{errors, warnings, information, components, averageQualityScore, passed}, scan}`; `passed` = no `error` finding; each finding `{ruleId, severity, title, message, file?, line?, component?, recommendation?}`; findings sorted by severity, ruleId, title)

Severity of each rule is `policy.rules[ruleId] ?? fallback`; `off` suppresses (5.4). Default (recommended) severities below.

| ruleId | Default | Title and trigger | Live-AEM |
|---|---|---|---|
| `catalog.config` | error | `Policy file is invalid` (policy JSON unreadable or a bad level); `Catalog configuration is missing`; `Catalog configuration is invalid` (load/validation error text); `Invalid catalog configuration` (one finding per `validateConfig` message when a config object was passed in); `Duplicate component resource type` (effectively unreachable) | KEEP config validation; DROP file/policy parts |
| `aemaacs.project` | error | `No supported AEM reactor detected` (recommendation: use the current AEM Cloud or AMS archetype) | DROP |
| `aemaacs.modules` | error | `Required module is missing: <core|ui.apps|ui.config|all>` unless the module is declared in `<modules>` AND its directory exists (`core` also `bundle`, `ui.apps` also `content`); a Dispatcher module is deliberately not checked | DROP |
| `aemaacs.package-separation` | error | `<module> packageType must be <expected>` (`ui.apps` application, `ui.config` container, `all` container; literal module names); `ui.apps workspace filter is missing`; `ui.apps claims the entire /oak:index tree` (root `/oak:index`; `/oak:index/<name>` is allowed); `ui.apps contains mutable content` (any filter root not starting `/apps/`); `ui.config workspace filter is missing`; `ui.config contains a non-/apps filter` | DROP |
| `aemaacs.all-embeds` | warning | `<core|ui.apps|ui.config> may not be embedded by all` when `all/pom.xml` does not contain that text | DROP |
| `aemaacs.repoinit` | error | `RepoInit OSGi configuration is invalid` for any `*RepositoryInitializer*.cfg.json` under `ui.config` that is not JSON or whose `scripts` is not an array of strings | ADAPT: validate the generated RepoInit-equivalent setup |
| `catalog.author-only` | error | `Catalog is not author-only` (`deploymentTarget !== 'author'`, message `Enterprise component metadata must not be provisioned on Publish.`); `Catalog RepoInit is scoped to publish only` (the catalog's own `...RepositoryInitializer~<A>-componentlibrary.cfg.json` under a `config.publish` path) | KEEP intent: run-mode gate |
| `component.require-dialog` | warning | `Component is missing author dialog`; message `<title> does not provide author dialog.`; recommendation `Add author dialog to make the component enterprise-ready.` | KEEP |
| `component.require-readme` | warning | same pattern, label `README documentation` | KEEP |
| `component.require-thumbnail` | warning | label `thumbnail` | KEEP (DAM-based) |
| `component.require-owner` | warning | label `owner metadata` | KEEP |
| `component.require-status` | warning | label `lifecycle status`; plus `Component has an unsupported lifecycle status` when status not in `allowedStatuses` (message `“<status>” is not one of draft, active, deprecated.`) | KEEP |
| `component.require-version` | info | label `version metadata` | KEEP |
| `component.minimum-quality` | warning | `Component quality is <score>/100` when score < `minimumQualityScore` (default 70); message `Missing: <labels or none>.`; recommendation `Add the missing documentation, governance metadata, and authoring assets.` | KEEP |
| `catalog.generated-drift` | warning | error `Generated file has unowned changes` (conflict); warning `Generated file is stale` (update: `Configuration or generator output has changed.`, recommendation `Run Preview and then Update.`); warning `Generated file is orphaned` (every manifest path no longer produced; recommendation `Run Update: unmodified orphans are removed automatically; hand-edited ones need --force.`); error `Generation plan cannot be built` | ADAPT: "snapshot older than current config/paths" |

Doctor also runs the config validation, `scanComponents` and the plan. `formatDoctorReport`: `# AEM Cloud Doctor — PASS|FAIL`, counts, `## <SEVERITY> [<ruleId>] <title> — <file>[:line]`, message, `Component: ...`, `Recommendation: ...`; `No findings.` when empty.

#### 5.4 Policy (`src/core/policy.ts`, schema `src/schemas/aem-catalog-policy.schema.json`; dev-tool specific)

File `.aem-catalog-policy.json` (path from `governance.policyFile` or the VS Code setting `aemComponentLibrary.policyFile`, must stay inside the project): `{schemaVersion: 1, extends: ["recommended-aemaacs" | "strict-aemaacs"], rules: {<ruleId>: error|warning|info|off}, minimumQualityScore: 0..100 (default 70, rounded and clamped), allowedStatuses: string[] (default draft, active, deprecated)}`. `strict-aemaacs` first promotes every built-in `warning` to `error`, then explicit `rules` apply. An invalid level throws `Invalid policy level for <rule>: <level>`; a path outside the project throws `Policy file escapes the AEM project root: ...`. Absent file means defaults. The recommended table is the Default column above (all rule ids in 5.3, `aemaacs.all-embeds` warning, `catalog.generated-drift` warning, `component.require-version` info).

#### 5.5 Remediations (`src/core/remediation.ts`; dev-tool specific, they edit project sources)

| id | Safe | Resolves | Action |
|---|---|---|---|
| `create-config` | yes | `catalog.config` | Writes `.component-library.json` from `getDefaults(artifactId)` with `output.servletPackage = detected javaPackage` and hero badge/titlePrefix = artifactId, plus a default policy file if missing. Requires a Cloud project (`parseAemCloudProject`): on AMS it throws `No AEM as a Cloud Service project was detected to configure.` |
| `create-policy-file` | yes | `catalog.config` | Writes the default policy (`recommended-aemaacs`, rules table, `minimumQualityScore` 70) |
| `scaffold-governance-metadata` | no | `component.require-owner`, `component.require-status`, `component.require-version`, `component.minimum-quality` | For each component missing them, inserts XML-escaped attributes after `jcr:primaryType="cq:Component"`: owner `Unassigned`, status `draft`, version `1.0` (property names from `governance.*`); skips existing attributes |
| `scaffold-readme` | no | `component.require-readme` | Creates a `README.md` stub (title, description, a `data-sly-resource` usage snippet, Authoring and Notes headings) in each component folder without one |

Apply: backs up changed files under `.aem-catalog/remediation-backups/<timestamp>/`, writes atomically, appends `audit.jsonl` (`outcome: remediation`). Remediations never touch generated artifacts.

#### 5.6 What carries over to a live-AEM Setup console

KEEP: config validation rules (3.3: path prefixes `/apps/`, `/content/`, `/content/dam/`, safe JCR segments, cron, cacheSeconds, pageSize, service-user names, taxonomy and site-domain shapes, usage index naming); "root resolvable and non-empty after filters" (`components-present`); the author-only run-mode stance (`catalog.author-only`); component completeness counts (dialog, README, thumbnail, owner, status, version, quality score) as informational summary; `minimumQualityScore`/`allowedStatuses` semantics if governance is kept; single-flight guard (`generation-lock`). ADAPT: drift becomes "snapshot is older than the configuration or content it was built from"; RepoInit validity becomes "service user, ACL and paths exist". DROP: everything about reactors, modules, packageType, filter.xml, POM patches, `ui.config` files, workspace trust, write targets, `.aem-catalog` state, SARIF, support bundle, deploy, hand-edit conflicts.

### 6. CLI and other dev-tool pieces (non-audit)

#### 6.1 CLI (`src/cli.ts`, bin `aem-catalog`, Node; dev-tool specific)

Usage `aem-catalog <command> [options]`; at most one positional after the command (a remediation id). Commands: `init`, `doctor` (alias `validate`), `preflight`, `remediate [<id>]`, `unlock`, `scan`, `plan`, `generate` (alias `apply`), `rollback`, `support`, `templates`, `version` (also `--version`), `audit` (separate parser, see Part audit). Options: `-p, --project <path>`, `--policy <path>` (doctor and generate only), `--format pretty|json|sarif|csv`, `-o, --output <file>`, `-y, --yes`, `--force`, `-h, --help`. No command or `--help` prints help, exit 0.

| Command | Behaviour | Exit |
|---|---|---|
| `init` | Requires `--yes` (`Initialization is non-interactive. Review the defaults, then pass --yes.`); refuses an existing config without `--force` (`<path> already exists. Pass --force to replace it.`); requires prerequisites; writes full default config (`servletPackage` = detected, hero badge/titlePrefix = artifactId) and the default policy (policy replaced only with `--force`) | 0, else 2 |
| `doctor`/`validate` | `pretty`, `json` or `sarif` (csv rejected) | 0 pass, 1 errors found |
| `preflight` | `pretty` or `json`; uses the config if it loads, else reports it missing | 0 ready, 1 blocked |
| `remediate` | No id: list `<id> safe|guard <title>`; with id and no `--yes`: dry run listing `CREATE|UPDATE <path>`; `--yes` applies and prints JSON | list 0; dry run 1 if changes pending else 0; apply 0 |
| `unlock` | Clears a stale lock (`Cleared a stale generation lock.` / `No stale generation lock was present.`); a live lock throws | 0, else 2 |
| `scan` | `pretty` table, `json`, or `csv` with header `resourceType,title,group,owner,status,version,qualityScore,dialogFields,modelClass,exporter,usageCount` (sarif rejected) | 0 |
| `plan` | `pretty` (`formatPlan`) or `json` (items without `content`, no `previousManifest`) | 1 if any conflict, else 0 |
| `generate`/`apply` | Requires `--yes` (`Generation is non-interactive. Review `aem-catalog plan`, then pass --yes to apply.`); runs preflight then Doctor, aborting (`Preflight blocked generation. ...` / `Cloud Doctor reported errors. ...`) unless `--force`; then plan + apply with `overwriteConflicts = --force`, actor `cli`; prints the JSON result | 1 if any artifact skipped (conflict kept), else 0 |
| `rollback` | Requires `--yes` | 0, else 2 |
| `support` | Prints the support bundle JSON | 0 |
| `templates` | Prints the template registry JSON | 0 |
| `version` | Prints `aem-catalog 2.0.0` (hard-coded, package is 2.3.0) | 0 |

Any thrown error (unknown command, bad option, missing value, no project found): message `Error: <message>` on stderr, exit 2. `--force` therefore means three things: replace config (init), overwrite conflicts and delete hand-edited orphans (generate), bypass preflight/Doctor gates (generate).

#### 6.2 VS Code surface (dev-tool specific, brief)

Commands (ids `aemComponentLibrary.*`): `openCatalog`, `configure`, `deployLocal`, `generate`, `preview`, `scan`, `refreshSidebar`, `doctor`, `rollback`, `exportSupportBundle`, `audit`. Settings: `aemComponentLibrary.policyFile` (default `.aem-catalog-policy.json`), `aemComponentLibrary.showInformationFindings` (default `true`). Generate flow (`src/commands/generate.ts`): requires a trusted workspace, project selection, the structural gate, seeds a default config when none exists, builds the plan, says `Component micro-site is already up to date.` when nothing changes, otherwise a modal showing counts (`<n> outdated generated file(s) will be removed`, `<n> hand-edited file(s) are preserved unless you choose Fresh`) with `Generate Micro-site` and, when conflicts exist, `Generate Fresh (overwrite my edits)`; no Doctor or preflight gate. The Configure tab Generate saves config via `applySelections` then runs generation with `overwriteConflicts=false`, no confirmation modal. Local deploy runs `mvn -B clean install -pl <existing of core,bundle,ui.apps,ui.config> -am -PautoInstallPackage,autoInstallBundle` (never `ui.content`; host/port from the root POM `aem.host`/`aem.port`, default `localhost:4502`).

#### 6.3 Policy, quality, SARIF, support bundle, template registry

- **Policy** (dev-tool specific): see 5.4. **Quality** (portable): 2.6. 
- **SARIF** (dev-tool specific): `src/core/sarif.ts#doctorReportToSarif` converts a Doctor report to SARIF 2.1.0 (one run, tool `AEM Component Catalog Cloud Doctor`; `error` to `error`, `warning` to `warning`, `info` to `note`; file locations relative to the project root).
- **Support bundle** (dev-tool specific): `src/core/supportBundle.ts#createSupportBundle` returns `{schemaVersion:1, generatedAt, extensionVersion:'2.0.0', runtime:{platform, architecture, node}, project (Cloud projects only), config (redacted: keys matching password|secret|token|credential|private.?key become `<redacted>`), doctor (root replaced by `<project-root>`, paths relativised or `<external-path>`), manifest, templates}`. Written with mode `0600` by the CLI/VS Code.
- **Template registry** (dev-tool specific): 4.1.

### 7. Known gaps and quirks

1. Dead or partial configuration: `components.groups.labels`, `components.thumbnails.fallbackIcon`, `brand.background`, `brand.font`, `features.search`, `features.groupFilters`, `features.darkMode`, `features.dependencyGraph`, `features.accessibility` are validated/stored but no template or code reads them (verified by search); the docs describe several as active. Only `lightbox`, `codeSnippets`, `readme`, `qualityScore` have an effect.
2. The editor JSON schema `src/schemas/component-library.schema.json` is out of sync with the loader: it has `additionalProperties:false` and omits `components.exclude`, `output.pageSuperType`, `output.assetRoot`, `catalog.usageCron/generatorCron/requirePublishedUsage/usageIndexName/serveOnPublish`, and the whole `taxonomy` section; it demands 6-digit colours and a package with at least two segments, while the loader accepts 3 to 8 digit colours and one segment.
3. Array replacement in the merge: overriding `components.groups.exclude` silently drops the default `.hidden`, exposing hidden components; same for leaf-name and supertype-token defaults.
4. The 40-groups UX threshold is actually 8 categories, keyed by `category` not `componentGroup`, and `features.groupFilters` does not disable it (3.5).
5. `output.pageResourceType` changes the page's `sling:resourceType` and the servlet binding but not where the page component is generated (always `apps/<A>/components/page/componentlibrary`); same for the clientlib folder name.
6. Detection accepts suffixed AMS module names (`x.core`, `x.content`) but generation, scanning and the structural gate need exact `core|bundle`, `ui.apps|content`, `ui.config`, `all`.
7. Doctor package checks use literal `ui.apps`: for an alt-named reactor (`content` module) `inspectPackageSeparation` reports `ui.apps workspace filter is missing` (and skips the packageType check for the missing `ui.apps/pom.xml`); `inspectAllEmbeds` searches literal `core`/`ui.apps` text. Doctor is not tested on the alt fixture. `write-targets` and `ensureOakIndexPackagingAllowed` also use literal names.
8. Preflight emits `remediationId: 'clear-stale-lock'` but no such remediation is registered: `aem-catalog remediate clear-stale-lock` fails with `Unknown remediation: clear-stale-lock`; the working command is `aem-catalog unlock`.
9. `create-config`, the support bundle (`project`) and `parseAemCloudProject`-based code are Cloud-only: on AMS `remediate create-config` throws and the bundle's `project` is null.
10. Panel Generate resets `output.servletPackage` to the detected package and all nine feature flags to what the form sent, and replaces `taxonomy.siteDomains` with the form rows (no rows means `[]`).
11. Version strings are stale: manifest `generatorVersion`, `templateSetVersion`, support bundle `extensionVersion`, SARIF `semanticVersion` and CLI `version` all say `2.0.0` while `package.json` is `2.3.0`.
12. Doc/code mismatch: `docs-site/docs/usage-manual/generation-safety-and-ci.md` says provisioning is entirely under `config.author` and the service user is restricted to components and clientlibs; the code writes the OSGi configs to `config/` (all run modes, deliberate per `generated-artifacts.md`) and RepoInit grants `jcr:read on /apps` (whole tree) and `jcr:read on /content`. It also says `.aem-catalog/` is git-ignored, but only the extension repo's own `.gitignore` does this.
13. Upgrade note vs behaviour: CHANGELOG says to deploy a `-custom-2` index and remove the old one "in a later release", but changing `catalog.usageIndexName` makes the old `_oak_index/<old>/.content.xml` an orphan that is deleted in the same regenerate (when unmodified).
14. Static JSON stale risk and zero-component skip (4.3 e); the generator's static JSON never carries thumbnail credit (max score 85) until the servlet overlay recomputes.
15. `removeEmptyParents` can remove an emptied `src/main/java/...` chain after Java orphans are deleted (stops at the first non-empty folder).
16. Field order in `dialogFields` depends on directory enumeration order across dialog files; the live Java uses JCR child order.
17. The manifest is not rewritten on an all-`unchanged` run, so a clone with identical files but no manifest stays unowned until something changes.
18. `components.root` is a single path; names/categories are relative to it, so two roots could collide on `name` (usage, duplicates and DAM image folders are keyed by `name`).
19. Scanner `groups` is not sorted and `ScanResult` has no `categories`; the sidebar labels group counts as "categories".

### 8. Port notes

- Replace project-file discovery by a live traversal of the paths chosen in the Setup console, keeping the exact filter order of 2.1(3) and the rules of 2.2/2.3/2.6. Prefer the Java resolution of dialogs (`/apps` then `/libs`, depth 6) over the TS `core/wcm/components/` shortcut, so inherited core dialogs show real fields.
- Define key identity before porting multiple roots (`/apps`, `/conf`, `/content`): the extension has one root; `name` (relative path), `categoryKey` (first segment) and `resourceType` (path minus `/apps/`) assume it. Decide how `/conf` and `/content` items map to those fields.
- Decide the merge rule for list-valued settings explicitly; recommend that the `.hidden` group (and the structural defaults) stay excluded unless the user removes them deliberately, avoiding quirk 3.
- Reproduce the stale-data guarantee as REPLACE semantics on the snapshot: write the whole JSON in one replace (the extension replaces `jcr:data`), record `generatedAt`, config hash and chosen paths inside it, do not skip the write when the scan is empty (surface an explicit empty/failed state instead of silently keeping the old data), and track every node the console created so a path change can remove or supersede the old ones; never rely on previously generated files being identical.
- Keep the "hand-edited is kept unless forced" idea only if the product still produces user-editable artifacts; for a JSON snapshot it reduces to "regenerate always overwrites".
- Port as validations of the Setup form: 3.3 (path prefixes and safe segments, cron whitelist, cacheSeconds 0..3600, pageSize 25..1000, name patterns, site-domain shapes, usage index naming only if an index is still shipped).
- Do not port: reactor/module detection, filter.xml and POM patching, Handlebars rendering, `.aem-catalog` state/lock/audit files, remediation of source files, VS Code panel, deploy command, SARIF, support bundle, template registry. Port the idea of a single-flight lock as a cluster-aware job guard.
- Do not carry over dead keys (list in quirk 1) unless the new UI uses them; if kept, wire them for real. The `features.groupFilters` toggle should either gate the filter bar or be dropped.
- Group filter UX for 40+ groups: copy the pill-plus-searchable-menu design of 3.5 (top N by count as pills, rest in a searchable scrollable menu, selected item shown on the trigger, Escape/outside-click closing, URL state); decide whether the Setup console needs the same control for choosing groups to exclude, since the extension had none (`unclear`).
- Java 8 bytecode target: the generated Java already avoids new Gson APIs (`new JsonParser().parse(...)`) and `Collections.singletonMap` payloads for old AEM 6.5 service packs (CHANGELOG 2.3.0, `generation.test.ts`); keep that constraint.
- Detection of 6.5 / 6.5 LTS was "AMS" by markers (`uber-jar`, `cq-quickstart-product-dependencies`, `com.adobe.aem`); on a live instance use run modes and available services instead (the Java already uses `SlingSettingsService` run modes).

### 9. Tests as specification

`test/project-scanner.test.ts`
- Cloud reactor accepted: platform `aemaacs`, `javaPackage` `com.example.core.servlets`, modules contain `ui.config`.
- Legacy reactor with `uber-jar` and no Cloud API rejected by the Cloud parser.
- AMS reactor (`uber-jar`, no dispatcher) accepted as `ams`.
- Scan of the fixture: 1 component, average quality 100, resourceType `sample-site/components/content/button`, owner `design-system`, status `active`, version `2.1.0`, modelClass `com.example.core.models.Sample`, exporter true, grade A, tags `['action','core']`, dialog field `./title` label `Title` required.
- Structural components (`container`, a component extending `core/wcm/components/container/v1/container`) hidden; `promo` kept.
- Split dialogs read in order `['./title','./subtitle']`; `./title@Delete` skipped; dialog inherited from a project parent and from a Core proxy (`hasDialog` true, `dialogInherited` true, no 25-point penalty); a bare component has none.
- Sling Model found through a constant resource type, several models per file, and `data-sly-use`.
- Usage counts pages not nodes (2), credits a proxy under another app, ignores widget types under `/apps`.
- A DAM thumbnail checked in as content counts (`hasThumbnail` true).
- Java package: common package of all classes, not the first file found.
- Reactor whose AEM API dependency sits only in a module POM is recognised; `javaVersion` read from the module POM (`17`).

`test/config.test.ts`
- `migrateConfig`: `schemaVersion` becomes 2, `projectType` removed, `features.groupFilter` renamed, `serviceUser.systemUser` copied to `name`.
- Unversioned file loads with defaults and validates clean.
- Rejects `/content/../escape` (`unsafe path`), `fontFallback` with `;` (`unsafe CSS`), `deploymentTarget` `publish` (`must be "author"`).
- Identity defaults derive from `appId` (`com.acme.widgets.core.servlets`, `acme-widgets.componentlibrary`, `/content/acme-widgets/component-library`, `/content/dam/acme-widgets/catalog`, `acme-widgets-componentlibrary-service`, `acme-widgets.core`, index `acm.componentUsage-custom-2`).
- No customer names (`pidilite`, `haisha`) anywhere in `src` `.ts/.tsx/.json`.

`test/generation.test.ts`
- Diff stays aligned after insert/remove/change; identical gives empty string; 400-line diff truncated to 203 lines ending `... diff truncated ...`.
- Writes are staged outside `jcr_root`: no `.tmp-` file anywhere, `.aem-catalog/tmp` empty after a run.
- Generated servlet overlays live data on the static catalog, never caches per-user catalogs, avoids `JsonParser.parseReader/parseString`, no INFO `[DIAG]` logging; generator emits `tags, updatedAt, createdAt, dialogFields, qualityGrade`.
- `-custom-1` index name keeps `analyzed="{Boolean}true"` and its path.
- Regeneration after config change: package move yields `remove` orphans for every old `.java`, `formatPlan` contains `REMOVE`, apply deletes them, next plan has no orphans and all `unchanged`, rollback restores them; a hand-edited orphan survives (`removed = n-1`, status `modified`) until `overwriteConflicts`.
- Transaction: 19 items all `create`; apply creates 19 and writes the manifest; second plan all `unchanged`; hand edit gives `conflict`; safe apply skips 1 and preserves the edit; forced apply updates 1; rollback restores the edit and returns the forced transaction id.
- Rendered content contract: RepoInit uses a principal ACL (never `set ACL for`), is under `config/` not `config.author`/`config.publish`, creates the DAM path, grants rep:write/versionManagement on the asset root and rep:write on `/content/<A>`, grants read on `/content`, never mentions `/oak:index`; Oak index lives in `ui.apps/.../_oak_index/sam.componentUsage-custom-2/.content.xml` with the expected attributes and `analyzed="{Boolean}false"`; usage service schedule/exact-match/run-mode/publication behaviours; servlet author gate, `ASSET_ROOT`, static-catalog loaders; generator cron `0 30 2 * * ?`, startup delay 10 minutes, fail-silent INFO logging; `REQUIRE_PUBLISHED_USAGE = false`, `SERVE_ON_PUBLISH = false`; page component extends `core/wcm/components/page/v3/page`; various front-end markers (`renderFacets`, `bindUsageModal`, sort control, etc.).
- Archetype `~<A>` OSGi files untouched and the catalog's `-componentlibrary` files created alongside (status `create`, not `conflict`).
- Alt-named AMS reactor (`bundle`/`content`) generates successfully.
- Dispatcher `.any` only when `serveOnPublish`; single root-level file; contains `/suffix "*"`, `/selectors "components"`, `/extension "json"`, content path, `/etc.clientlibs/<A>/clientlibs/*`, DAM path; every JSON rule pins the selector.
- `requirePublishedUsage=true` renders `REQUIRE_PUBLISHED_USAGE = true`, fails open (`usages.isEmpty() && usageService.hasUsageData()`), `hasUsageData()` exists.
- Narrowed `filter.xml` gains `<filter root="/apps/sample-site/clientlibs"/>` (direct child of the app, not deeper, no duplicate page rule).
- No XML prefix used without an `xmlns` declaration in any generated `.xml`.

`test/preflight.test.ts`
- Healthy Cloud project passes (`workspace-trust`, `components-present`, `generation-plan` pass); missing config plus untrusted workspace fails closed with `remediationId` `create-config`; bare component gives `governance-metadata` warn with `scaffold-governance-metadata`; AMS passes with `AEM AMS` in the title.
- `checkGenerationPrerequisites`: Cloud and AMS ok; missing `ui.config` fails; empty folder fails with `No supported AEM reactor` and `platform` null; alt-named AMS ok.
- Remediation seeds only missing governance properties, XML-escaped, once each; `remediationsForRule('component.require-owner')` includes `scaffold-governance-metadata`; `injectAttributes` returns null for non-components or already-present properties.
- Lock: acquire/release; a lock older than an hour is stale, a fresh one is not; a stale lock file is cleared by `clearStaleLock`.

`test/panelSelections.test.ts`
- Panel Generate preserves `requirePublishedUsage`, `usageIndexName`, `categoryLabels`, `governance.ownerProperty` while applying brand/title/features/`servletPackage`.
- No saved config falls back to defaults (`hero.titlePrefix` `Brand` for `brand-new-site`).
- `currentSelections` reads the same merged source; `siteDomains` round-trips; pre-seeds one row per known category; sanitises rows (unsafe/duplicate category dropped, malformed domain or `shortenPath` blanked).

`test/doctor.test.ts`
- Complete fixture passes (0 errors, average 100) and exports SARIF 2.1.0 with one run; `dispatcher` module name accepted (no Dispatcher check); strict policy with `minimumQualityScore` 90 turns missing owner into an error and adds `component.minimum-quality`; mutable `/content` root in `ui.apps` gives `aemaacs.package-separation` error; publish-scoped catalog RepoInit by exact filename gives `catalog.author-only` error, an unrelated publish-scoped `~<A>` file does not; AMS passes.

`test/path-policy.test.ts`: containment and `safeRelativePath`; escape throws `escapes`; invalid policy level throws `Invalid policy level`; a policy path outside the project throws `escapes`.

`test/cli-enterprise.test.ts`: preflight JSON exit 0 healthy, 1 when config missing (with `create-config`); `remediate` lists ids, dry-run exits 1 and writes nothing, `--yes` applies; `generate --yes` succeeds through the gates (exit 0), creates the manifest, releases the lock, and is idempotent. `test/cli-support.test.ts`: `init` without `--yes` exits 2, with `--yes` writes config (`schemaVersion 2`, detected package) and policy (`recommended-aemaacs`); `doctor --format sarif` and `scan --format csv` work; template registry digest deterministic, support bundle redacts the project root. `test/osgiConfigGenerator.test.ts`: no site-domain artifacts when `siteDomains` is empty; with entries exactly prod+stage files named `<servletPackage>.SiteDomainService.cfg.json`, never under `config.author`, content `campaign=https://example.com=/content/campaign`, `corporate==`, stage `campaign==/content/campaign`, `corporate=https://stage.corporate.example.com=`; Java annotation defaults blank (`"campaign="`); usage service gains the `SiteDomainService` reference. `test/security.test.ts` (VS Code specific): strict CSP, hashed project ids, untrusted-workspace capability `limited`, virtual workspaces off.

`test/catalog-dom.test.ts` (front end, owned elsewhere; the one test relevant here): 45 categories collapse to at most 8 pills plus a `.pcl-pill--more` button; menu hidden until clicked; its search filters (`group 4`); choosing an item closes the menu, activates the More button with the name, filters to 1 card; "All" restores 45.

`test/helpers/fixture.ts`: `createAemCloudFixture` (Cloud reactor with `aem-sdk-api`, modules `core, ui.apps, ui.config, ui.content, all, dispatcher.cloud`, one `button` component with dialog, README, SVG thumbnail, governance props, `@Model`+`@Exporter` class, filters, saved default config with `servletPackage` `com.example.core.servlets`), `createAmsFixture` (same with `uber-jar` 6.5.19, no dispatcher), `createAmsAlternateNamingFixture` (modules `bundle, content, ui.config, all`). `test/helpers/vscodeMock.ts` mocks the VS Code API for webview tests (not relevant to the port).

### Inventory

| Source file | Role |
|---|---|
| `src/scanner/projectDetector.ts` | Cloud/AMS reactor detection, Java package/version detection |
| `src/scanner/platformAdapter.ts` | Module-name candidate lists (component, model, usage roots, deploy allowlist), EDS stub |
| `src/scanner/componentScanner.ts` | Component discovery, filters, metadata model, usage index, thumbnails, quality |
| `src/scanner/dialogFields.ts` | Dialog document loading and field extraction |
| `src/audit/modelIndex.ts` | Sling Model index and HTL `data-sly-use` discovery used by the scanner |
| `src/config/schema.ts` | TypeScript shape of the configuration |
| `src/config/defaults.ts` | Default values and `oakIndexPrefix` |
| `src/config/loader.ts` | Load, migrate, deep-merge, validate, save configuration |
| `src/schemas/component-library.schema.json` | Editor JSON schema for the config (stale) |
| `src/schemas/aem-catalog-policy.schema.json` | Editor JSON schema for the policy file |
| `src/core/generation.ts` | Plan, classify, apply, orphan removal, transactions, rollback, diff |
| `src/core/artifact.ts` | `GeneratedArtifact` / `ArtifactKind` types |
| `src/core/filterCoverage.ts` | Additive `filter.xml` root patching |
| `src/core/oakIndexPackaging.ts` | Best-effort POM patching for `/oak:index` in the code package |
| `src/core/preflight.ts` | Structural gate and generation preflight checks |
| `src/core/doctor.ts` | Cloud Doctor rules and report |
| `src/core/policy.ts` | Policy presets, severity mapping, loading |
| `src/core/remediation.ts` | Detect-and-guide fixes (config, policy, governance, README) |
| `src/core/quality.ts` | Quality score and grade |
| `src/core/sarif.ts` | Doctor report to SARIF 2.1.0 |
| `src/core/supportBundle.ts` | Redacted diagnostic bundle |
| `src/core/templateRegistry.ts` | Template SHA-256 registry |
| `src/utils/aemPaths.ts` | Module and output path resolution with containment |
| `src/utils/manifest.ts` | Ownership manifest model, legacy migration, save |
| `src/utils/lock.ts` | Cooperative generation lock with staleness |
| `src/utils/pathSecurity.ts` | Path containment helpers |
| `src/utils/templateEngine.ts` | Handlebars rendering and helpers |
| `src/utils/fileOps.ts` | Content hashing (16 hex of SHA-256) |
| `src/utils/webviewHelpers.ts` | Project id hash, HTML escape (VS Code panel) |
| `src/generators/servletGenerator.ts` | Five Java artifacts and their template variables |
| `src/generators/pageComponentGenerator.ts` | Page component artifacts |
| `src/generators/clientlibGenerator.ts` | Clientlib artifacts |
| `src/generators/osgiConfigGenerator.ts` | Service-user mapping, RepoInit, SiteDomain OSGi configs, factory suffix |
| `src/generators/siteDomainServiceGenerator.ts` | Optional SiteDomainService Java |
| `src/generators/oakIndexGenerator.ts` | Oak index definition artifact |
| `src/generators/dispatcherGenerator.ts` | Optional dispatcher allow-rules file |
| `src/commands/generate.ts` | VS Code generate flow and prompts |
| `src/commands/projectSelection.ts` | Workspace project selection and trust check |
| `src/commands/scan.ts` | VS Code scan report |
| `src/commands/doctor.ts` | VS Code doctor and SARIF export |
| `src/commands/rollback.ts` | VS Code rollback |
| `src/commands/preview.ts` | VS Code plan preview |
| `src/commands/support.ts` | VS Code support bundle export |
| `src/commands/deploy.ts` | Local Maven deploy of allow-listed modules |
| `src/cli.ts` | Headless CLI (non-audit commands) |
| `src/extension.ts` | VS Code activation and command registration |
| `src/webview/panelSelections.ts` | Pure config to form translation and merge |
| `src/webview/catalogTabs/configureTab.ts` | Configure & Generate panel (VS Code UI, theme detection) |
| `src/templates/scripts.js.hbs` | Micro-site script, includes the 40+ groups filter (`renderListing`, `buildMoreMenu`) |
| `src/templates/CatalogGeneratorService.java.hbs`, `ComponentLibraryServlet.java.hbs` | Live-repo discovery and snapshot semantics (reference for the port, owned by another part) |
| `test/project-scanner.test.ts`, `test/config.test.ts`, `test/generation.test.ts`, `test/preflight.test.ts`, `test/panelSelections.test.ts`, `test/doctor.test.ts`, `test/path-policy.test.ts`, `test/cli-enterprise.test.ts`, `test/cli-support.test.ts`, `test/osgiConfigGenerator.test.ts`, `test/security.test.ts`, `test/catalog-dom.test.ts`, `test/helpers/fixture.ts`, `test/helpers/vscodeMock.ts` | Behaviour specification (section 9) |

---

## Part 3: Audit engine and analysis rules

- The audit (`aem-catalog audit`, VS Code "Audit" tab) inventories project components from checked-in FileVault source under `/apps`, and optionally analyses exported content packages (`/content`, `/conf`, `/apps/**/templates`) to derive pages, templates, Experience Fragments (XF), Content Fragments (CF) and component usage.
- Everything is computed from `.content.xml` files, not from a live repository; "usage" exists only when content packages were supplied (`ContentAnalysis.available`), otherwise component `usageStatus` is `unknown` and all page-level lists are empty.
- Component usage is exact-string matching of normalised `sling:resourceType` values (leading `/apps/` or `/libs/` stripped) against project component resource types; there is no `/apps`-then-`/libs` resolution and super types are only followed through project components ("indirect" usage).
- Unused detection exists for components, templates, XF and CF (always "not referenced in the supplied content"); duplicate detection exists only for components (file-hash similarity, default threshold 50).
- Dialog analysis is limited to: dialog exists, field count, tab count, classic-dialog flag, inherited-dialog flag; there is no dialog severity score. Findings are emitted as `AuditRecommendation` rows (category, impact high/medium/low).

### 1. Data model

Source: `src/audit/types.ts`, `src/audit/auditJson.ts`, plus internal shapes in `src/audit/dialogAnalyzer.ts#DialogInfo`, `src/scanner/dialogFields.ts#DialogField`, `src/audit/modelIndex.ts#ModelEntry`, `src/audit/fileVaultSource.ts#SourceReport`. All counts are integers (node counts unless stated). `similarity` is an integer percent 0-100. Date-like fields (`lastModified`) are raw strings copied from the JCR property after stripping a leading `{Type}` marker; no date parsing is done (comparisons are lexicographic string comparisons).

#### 1.1 `ComponentClassification`

String union: `'ootb' | 'proxied' | 'proxied-customized' | 'custom'` (rules in section 4).

#### 1.2 `AuditComponent` (one per `cq:Component` found in project source)

| Field | Type | Meaning / when absent |
|---|---|---|
| `name` | string | Path of the component folder relative to its enclosing `components` folder, `/`-joined (e.g. `teaser/v2`, `content/button`). |
| `title` | string | `jcr:title`; falls back to the folder name. |
| `description` | string | `jcr:description`, `''` if absent. |
| `group` | string | `componentGroup`, `''` if absent. |
| `resourceType` | string | `<app>/.../components/<name>`, i.e. path below `/apps`, no leading slash. Identity key of a component. |
| `superType` | string | Normalised `sling:resourceSuperType`, `''` if absent. |
| `superTypeChain` | string[] | Ancestors, closest first, normalised, built only from super types declared by project components; max 10 entries, stops on a cycle. |
| `path` | string | `'/apps/' + resourceType`. |
| `sourcePath` | string | Absolute local filesystem path of the component's `.content.xml` (local-checkout specific; used to locate sibling files). |
| `site` | string | First path segment below `/apps` (the app folder, e.g. `mysite`); `'unknown'` if empty. Not the `/content` site. |
| `classification` | ComponentClassification | See section 4. |
| `classificationDetail` | string | `'OOTB component'`, `'No OOTB ancestor in super type chain'`, `` `Pure proxy of ${ootbAncestor}` `` or `` `Extends ${ootbAncestor} with: ${customizations.join(', ')}` ``. |
| `ootbBase` | string | For `ootb`: the component's own resource type; for proxied/proxied-customized: the closest OOTB ancestor in the chain; else `''`. |
| `hasDialog` | boolean | Granite/Touch UI dialog exists (inline `cq:dialog` child or a `_cq_dialog` / `cq:dialog` folder). |
| `hasEditConfig` | boolean | Child `cq:editConfig` present (inline element or folder). |
| `hasDesignDialog` | boolean | Child `cq:design_dialog` present. |
| `hasReadme` | boolean | `README.md` file in the component folder. |
| `hasHtl` | boolean | Any file ending `.html` (not starting with `.`) directly in the component folder. |
| `hasJsp` | boolean | Any file ending `.jsp` directly in the component folder (`.jspf` does not count). |
| `hasSlingModel` | boolean | A Sling Model was bound to the component (section 2.4). |
| `coreModelOverride` | boolean | `classification` is `proxied` or `proxied-customized` AND `hasSlingModel`. |
| `hasClientLib` | boolean | A sub-folder named exactly `clientlibs` exists. |
| `dialogFieldCount` | number | Section 7. |
| `dialogTabCount` | number | Section 7. |
| `modelClass` | string | Fully qualified class name of the bound model, `''` if none. |
| `usageCount` | number | Number of nodes (instances) with this resource type across pages, XF variants and template structure/initial nodes (section 5). 0 when no usage record. |
| `usagePages` | string[] | Paths of pages (not XF, not templates) that render it, in package-traversal order; `[]` when `AuditOptions.includeUsagePages` is false or no usage. |
| `fileHashes` | Map<string,string> | Internal per-file 16-hex-char content hashes used for duplicates; removed from JSON. |
| `customizations` | string[] | Subset of `'custom dialog'`, `'custom HTL'`, `'custom clientlib'`, `'custom editConfig'`, `'custom design dialog'` (in that order) for proxied-customized; else `[]`. |
| `baseName` | string | `name` with trailing `v<digits>` segments removed, then last segment (`teaser/v2` -> `teaser`). |
| `usageKnown` | boolean | Equals `ContentAnalysis.available`. |
| `usageStatus` | `'used' \| 'indirect' \| 'unused' \| 'unknown'` | `unknown` when no content analysed; `used` when `usageCount > 0`; `indirect` when `usageCount == 0` and `indirectUsageCount > 0`; else `unused`. |
| `pageCount` | number | Number of distinct pages (not nodes) rendering it. |
| `templateUsageCount` | number | Number of distinct templates whose structure/initial contain it. |
| `xfUsageCount` | number | Number of distinct XF roots containing it. |
| `indirectUsageCount` | number | Sum of `usageCount` of every project component that has this resource type in its `superTypeChain`. |
| `dialogInherited` | boolean | `!hasDialog` and an ancestor provides a dialog (section 7). |
| `hasClassicDialog` | boolean | Classic UI dialog (`cq:Dialog` / `xtype`) exists. |
| `policyAllowed` | boolean | Resource type is listed, or its `componentGroup` matches a `group:` entry, in any template policy found (global, not per template). |
| `isOverlay` | boolean | `classification === 'ootb'` (component defined under `/apps` with an OOTB-style resource type). |
| `coreVersionHint` | string | Advisory text `` `Core ${name} v${current} → v${latest} available (advisory; verify against your Core Components release)` `` or `''`. |

#### 1.3 `DuplicateMatch`

| Field | Type | Meaning |
|---|---|---|
| `componentA`, `componentB` | string | Resource types; A is the lexicographically smaller (`<` string compare). |
| `siteA`, `siteB` | string | `site` of each. |
| `similarity` | number | Integer percent: `round(matchingFiles / union of file keys * 100)`; 100 if both have no files. |
| `matchingFiles` | string[] | File keys with equal hashes, sorted. |
| `differingFiles` | string[] | File keys present in only one component or with different hashes, sorted. |
| `recommendation` | `'merge' \| 'keep-separate' \| 'remove-duplicate'` | 100 -> `remove-duplicate`; >=80 -> `merge`; else `keep-separate`. |
| `kind` | `'exact' \| 'near'` (optional in type, always set) | `exact` iff `similarity === 100` (after rounding), else `near`. |
| `scope` | `'cross-site' \| 'same-site'` (always set) | `same-site` iff `siteA === siteB`. |
| `usageA`, `usageB` | number | `usageCount` of each (set by engine). |
| `canonical` | string | Resource type to keep: A if usage unknown or `usageA >= usageB`, else B. |
| `remediation` | string | Text, templates in section 6.4. |

#### 1.4 `UsageRecord` (one per distinct normalised resource type seen in content, including OOTB and unresolved ones)

`resourceType` (normalised), `count` (nodes), `pages` (page paths, once each, traversal order), `templates` (template root paths, once each), `experienceFragments` (XF root paths, once each).

#### 1.5 `PageRecord`

| Field | Meaning |
|---|---|
| `path` | Path of the node that owns a `jcr:content` descendant (section 2.3). |
| `title` | `jcr:content@jcr:title` or `''`. |
| `site` | First segment under `/content/`; `'unknown'` if empty. |
| `language` | First path segment (after `content`, so the site segment is included) matching `^[a-z]{2}([-_][a-zA-Z]{2})?$`, else `''`. |
| `template` | `jcr:content@cq:template` verbatim, `''` if absent. |
| `resourceType` | Normalised `jcr:content@sling:resourceType`. |
| `componentCount` | Total number of nodes with a `sling:resourceType` at or below `jcr:content` (includes the page node itself). |
| `components` | Sorted unique normalised resource types on the page. |
| `experienceFragments` | Sorted unique XF root paths referenced. |
| `contentFragments` | Sorted unique CF asset paths referenced. |
| `lastModified` | `jcr:content@cq:lastModified` or `''`. |
| `replicationAction` | `jcr:content@cq:lastReplicationAction` or `''`. |
| `unresolvedComponents` | Sorted resource types on the page whose kind is `unresolved` (`legacy` ones are excluded). |

#### 1.6 `TemplateRecord`

| Field | Meaning |
|---|---|
| `path` | Template root path. |
| `name` | Last path segment. |
| `title` | `jcr:content@jcr:title`, else template-root `jcr:title`, else name. |
| `kind` | `'editable'` (path under `/conf/**/settings/wcm/templates`) or `'static'` (path under `/apps/**/templates`). |
| `status` | `jcr:content@status` kept verbatim (the code only distinguishes `''`/`'enabled'` from any other value, which it reports as "draft or disabled"); `''` for editable without status; `'n/a'` for static without status. |
| `templateType` | `jcr:content@cq:templateType` or `''`. |
| `allowedPaths` | Multi-value of `jcr:content@allowedPaths`, else template-root `allowedPaths`, else template-root `cq:allowedPaths`; empties removed. |
| `structureComponents` | Sorted unique normalised resource types of nodes under `structure/`. |
| `initialComponents` | Same for `initial/`. |
| `policies` | Sorted unique values of `cq:policy` found on nodes under the template's `policies/` subtree. |
| `experienceFragments` | Sorted unique XF roots referenced from structure/initial nodes. |
| `usedByPages` | Sorted page paths whose `cq:template` equals `path` exactly. |
| `usedByPageCount` | `usedByPages.length` when content analysed, else `null` (unknown, not zero). |
| `origin` | `'project' \| 'content-package' \| 'both'`; `'both'` is unreachable (section 8.2). |

#### 1.7 Fragment and model records

- `ExperienceFragmentRecord`: `path` (XF root), `title`, `site` (first segment under `/content/experience-fragments/`), `variants` (sorted variant page paths), `components` (sorted unique resource types across all variants), `usedOnPages`, `usedInTemplates`, `usedInFragments` (XF roots of other XFs), `contentFragments` (CF paths referenced from the XF), `lastModified` (max `cq:lastModified` string among variants).
- `ContentFragmentRecord`: `path` (asset path), `title`, `site` (first segment under `/content/dam/`), `model` (`jcr:content/data@cq:model`, `''` if absent), `usedOnPages`, `usedInTemplates`, `usedInFragments` (XF roots), `lastModified` (`jcr:content@jcr:lastModified`).
- `ContentFragmentModelRecord`: `path`, `title` (model `jcr:content@jcr:title`, else last segment), `fragmentCount` (number of CF records whose `model` equals `path`).

#### 1.8 Unresolved, coverage, meta

- `UnresolvedResourceType`: `resourceType`, `count` (nodes, pages + XF variants), `pageCount` (distinct pages and XF roots), `pages` (sorted; XF roots are mixed in), `kind` `'unresolved' | 'legacy'`.
- `UnresolvedTemplate`: `path` (a `cq:template` value with no template record), `pageCount`, `pages` (traversal order).
- `ContentSourceReport`: `source`, `kind` `'zip' | 'folder' | 'nested-zip'`, `entries` (number of `.content.xml` entries read).
- `ContentAnalysis`: `available` (true only if at least one package node under `/content/`, `/conf/` or `/apps/<app>/**/templates/` was read), `sources`, `warnings`, `pages`, `templates`, `experienceFragments`, `contentFragments`, `contentFragmentModels`, `unresolvedResourceTypes`, `unresolvedTemplates`, `policyAllowedComponents` (sorted, normalised resource types from policy `components`), `policyAllowedGroups` (sorted group names, case preserved).
- `UsageCoverage`: `projectArtifactId`, `projectRoot`, `sites` (component `site` values of that project), `coveredSites` (sites whose name equals a `/content/<name>` that has at least one page), `uncoveredSites`, `totalPagesFound` (sum of page counts of covered sites), `hasCoverage` (`coveredSites.length > 0`), `isPartial` (covered and uncovered both non-empty).
- `ContentPackageMeta`: `sitePageCounts` (record `/content` first segment -> page count; XF pages excluded), `totalPages`.
- `CrossSiteEntry`: `leafName` (baseName), `sites`, `identical` (`similarity === 100`), `similarity`, `differences` (sorted file keys).
- `AuditRecommendation`: `category` `'consolidation' | 'cleanup' | 'migration' | 'governance' | 'performance' | 'content' | 'compatibility'`, `finding`, `impact` `'high' | 'medium' | 'low'`, `recommendation`, `affectedComponents` (resource types, template/XF/CF/page paths depending on the finding).
- `ProjectAuditInfo`: `root`, `artifactId`, `groupId`, `version`, `platform` (`'aemaacs' | 'ams'`), `javaVersion` (copied from project detection, outside this part).
- `AuditOptions`: `contentPackagePaths: string[]`, `includeUsagePages: boolean` (default true), `duplicateThreshold: number` (default 50; CLI accepts 0-100).

#### 1.9 `AuditSummary`

`totalComponents`, `totalSites` (distinct `site`), `byClassification` (record over the 4 classes), `byGroup` (record `componentGroup` -> count, `''` key for none), `bySite`, `duplicatePairs` (= `duplicates.length`), `unusedComponents` (`usageStatus === 'unused'`), `usedComponents` (`'used'`), `indirectlyUsedComponents` (`'indirect'`), `htlComponents` (`hasHtl`), `jspComponents` (`hasJsp && !hasHtl`), `withSlingModel`, `withCoreModelOverride`, `coreProxiesWithoutModelOverride` (proxied/proxied-customized and not `coreModelOverride`), `withDialog`, `withoutDialog` (`total - withDialog`; inherited and classic dialogs are not counted as having a dialog), `averageDialogFields` (round(sum of `dialogFieldCount` over comps with `hasDialog` / their number), 0 if none), `contentPackagesAnalyzed` (number of input paths supplied, not zips), `migrationReadiness` (`null` unless some project has platform `ams`; else `round((total - jspComponents) / max(total,1) * 100)`), `usageAnalysisAvailable` (= `content.available`), `totalPages`, `totalTemplates`, `unusedTemplates` (templates with `usedByPageCount === 0`; 0 if not available), `totalExperienceFragments`, `unusedExperienceFragments`, `totalContentFragments`, `unusedContentFragments` (a fragment is unused when `usedOnPages + usedInTemplates + usedInFragments` is empty), `unresolvedResourceTypes` (count of kind `unresolved` only), `classicDialogComponents`, `overlayComponents`, `dialogInheritedComponents`.

#### 1.10 `AuditResult` and JSON schema

`AuditResult` fields: `projects`, `components` (sorted by `site` then `name`, `localeCompare`), `duplicates`, `crossSiteReuse`, `usage` (Map keyed by normalised resource type), `usageCoverage`, `contentPackageMeta`, `content`, `summary`, `recommendations`, `generatedAt` (ISO-8601 UTC string).

JSON output (`src/audit/auditJson.ts#auditToJson`, written by `aem-catalog audit --format json`, pretty-printed with 2 spaces) has exactly these top-level keys, in this order: `generatedAt`, `projects`, `summary`, `components`, `duplicates`, `crossSiteReuse`, `usage`, `usageCoverage`, `content`, `recommendations`.
- `components[]` = `AuditComponent` without `fileHashes` (everything else including the absolute `sourcePath` is emitted).
- `usage` = array of `UsageRecord` in Map insertion order (not sorted); the Map key is dropped (each record carries `resourceType`).
- `contentPackageMeta` is NOT in the JSON (derivable from `content.pages` / `usageCoverage`).
- All other sections are the TypeScript shapes above verbatim.

### 2. Inputs

#### 2.1 Project source versus content packages

| Input | Read from | Used for |
|---|---|---|
| Component definitions, dialogs, scripts, clientlibs, README | Project checkout: `<componentRoot>/apps/**/components/**` where component roots are `ui.apps/src/main/content/jcr_root`, `content/src/main/content/jcr_root` and `<declaredModule>/src/main/content/jcr_root` (`src/audit/auditEngine.ts#findAppsRoots`, `src/scanner/platformAdapter.ts`). Never from content packages, never from `/libs`. | `AuditComponent` |
| Sling Models | Project `core/src/main/java`, `bundle/src/main/java`, `<module>/src/main/java` (`.java` source, regex based) | `hasSlingModel`, `modelClass`, `[sling-model]` hash |
| Templates (editable + static), policies, CF models | Content packages AND project `jcr_root` folders (project entries only if name matches `PROJECT_ENTRY_RE`); package wins per template root | `content.templates`, `policyAllowed*`, `contentFragmentModels` |
| Pages, XF, CF assets, component usage | Content packages ONLY. Project `/content` is deliberately ignored ("Local content must not be mistaken for the production page tree"; pinned by test) | usage, pages, XF, CF |

Package inputs (VS Code/Node specific, `src/audit/fileVaultSource.ts#scanPackageInputs`): a `.zip`; a folder (containing `jcr_root` and/or `.zip` files, non-recursive for zips, sorted by name); nested `.zip` entries whose entry path matches `/install[^/]*/` (max depth 2). Only entries named `jcr_root/**/.content.xml` are read (a single wrapping folder before `jcr_root/` is stripped). Limits: zip larger than 1.5 GiB skipped, entry larger than 25 MiB skipped, each with a warning.

FileVault encoding handled (irrelevant for live JCR): folder/file names `_ns_name` decode to `ns:name` only for namespaces `jcr, cq, sling, rep, oak, dam, granite, nt, mix, xmp, dc, cqdam, crx, sv, wcm, social, tiff, exif, photoshop, lr, omit, mf` (`src/audit/jcrPaths.ts#decodeSegment`); XML element names `_xHHHH_` are decoded; attribute values lose a leading `{Type}` marker; multi-values are `[a,b]` and are split on commas (`parseMultiValue`). The root `jcr:root` element of a `.content.xml` is the node at the directory path; nested elements are child nodes.

#### 2.2 Components and templates (paths, node types, properties)

Components (project `/apps`):
- Discovery: folders named `components` located 1 to 4 levels below `/apps` (not directly `/apps/components`); folders whose name starts with `.` or `_` or is `clientlibs`, `i18n`, `osgiconfig`, `install` are not entered during discovery. `site` = first segment below `/apps`. Within a `components` folder every sub-folder (excluding names starting `.`, `_cq_`, `cq:`, and `clientlibs`) is walked; a folder is a component when its `.content.xml` root has `jcr:primaryType = cq:Component` (malformed XML is silently skipped). Nested components (e.g. `teaser` and `teaser/v2`) are both reported.
- Properties read from the component node: `jcr:primaryType`, `jcr:title`, `jcr:description`, `componentGroup`, `sling:resourceSuperType`. Children checked for presence only: `cq:dialog`, `cq:editConfig`, `cq:design_dialog` (inline element or folder, FileVault names `_cq_dialog`, `_cq_editConfig`, `_cq_design_dialog`), `dialog` (classic), `clientlibs`, files `README.md`, `*.html`, `*.jsp`.
- Hashed files: every file under the component folder, recursively (including nested component folders), with extensions `.content.xml, .html, .jsp, .jspf, .js, .css, .less, .scss, .json` (section 6.2).

Editable templates: node `/conf/<...>/settings/wcm/templates/<name>`:
- `<name>` root props: `jcr:title` (fallback), `allowedPaths`, `cq:allowedPaths` (fallbacks).
- `<name>/jcr:content` props: `jcr:title`, `status`, `cq:templateType`, `allowedPaths`.
- `<name>/structure/**` and `<name>/initial/**` (every descendant, including `structure/jcr:content` and its children): `sling:resourceType` (each node with one adds one instance and records the type), plus every string property starting `/content/` (references).
- `<name>/policies/**`: property `cq:policy` of any node (value stored verbatim in `policies`).
- Child nodes of `<name>/jcr:content` and any other subtree are ignored. No `jcr:primaryType` check is done for editable templates; names starting `rep:` are dropped.

Static templates: node `/apps/<...>/templates/<name>` whose own `jcr:primaryType` is `cq:Template` (otherwise dropped); `jcr:content` props (`jcr:title`, `status`, `cq:templateType`, `allowedPaths`) and root props (`jcr:title`, `allowedPaths`, `cq:allowedPaths`) are read; `structure/`, `initial/` and `policies/` subtrees go through the same ingestion code as for editable templates. Static template `status` defaults to `'n/a'`.

Template-to-page link: only `page jcr:content@cq:template` exact string equality with the template root path.

Policies: any node at or below `/conf/<...>/settings/wcm/policies` (any node type): property `components`; each member beginning with `group:` adds `member.slice(6).trim()` to `policyAllowedGroups`, any other member is normalised and added to `policyAllowedComponents`. The mapping template -> policy is NOT resolved; the union of all policies is used.

CF models: `/conf/<...>/settings/dam/cfm/models/<name>` root; `<name>/jcr:content@jcr:title`.

#### 2.3 Pages, XF, CF (content packages only)

Paths are tested in this order for every package node (`src/audit/contentAnalyzer.ts#routeNode`): policy -> CF model -> template -> (package only) DAM -> `/content/` with `jcr:content`.
- DAM (`/content/dam/**`): only nodes at or below `<asset>/jcr:content` are used (`jcr:content` props; `jcr:content/data` props; `jcr:content/metadata` props, of which only `dc:title` is read; any deeper node under `data/` marks the data node as present). A DAM asset is a Content Fragment when `jcr:content@contentFragment = 'true'` or a `jcr:content/data` node exists.
- Other `/content/**` (outside DAM): the page path is the part of the node path before the first `/jcr:content` segment; any node with a `jcr:content` segment in its path makes its prefix a page (node type is not checked, so non-`cq:Page` nodes with `jcr:content` count). Nodes without a `jcr:content` segment (including the page node itself) are ignored. Under `/content/experience-fragments/` these go to the XF page set, otherwise to the page set.
- For every node at or below `jcr:content` (including `jcr:content` itself): property `sling:resourceType` (counted), and every property except `sling:resourceType` and `sling:resourceSuperType` whose string contains `/content/` is split via multi-value parsing and each member that starts with `/content/` becomes a reference (query `?...`, fragment `#...` and a trailing `.html` removed). The page's own props are those of the `jcr:content` node (`jcr:title`, `cq:template`, `sling:resourceType`, `cq:lastModified`, `cq:lastReplicationAction`).
- XF variant test (`isVariantPage`, on XF page `jcr:content` props): `cq:xfVariantType` or `cq:xfMasterVariation` present, OR `sling:resourceType` contains `experience-fragments/components/xfpage`, OR `cq:template` matches `xf-[a-z]+-variation|xf-web-variation`. XF root = parent path of the variant; must start with `/content/experience-fragments/` and be longer than it. XF `title` = root `jcr:content@jcr:title`, else the variant named `master` (or the first variant) `jcr:title`, else last segment.
- Reference resolution: XF ref -> walk the path upward until it equals a known XF root or a known variant (then the variant's root). CF ref -> walk upward until it equals a known CF asset path. A reference that resolves to nothing is dropped silently.

Not read at all: `/libs`, `/etc`, `/var`, tags, workflows, launches, ACLs, OSGi configs, dispatcher config, page `cq:allowedTemplates`, DAM binaries/renditions, Sling Mapping, policy-to-template mappings, replication state interpretation (the value is copied into `PageRecord.replicationAction` only).

#### 2.4 Sling Model index (`src/audit/modelIndex.ts`)

```
MODEL_RE    = /@Model\s*(?:\(([\s\S]*?)\))?\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:public\s+|final\s+|abstract\s+|static\s+)*(?:class|interface)\s+(\w+)/g
CONSTANT_RE = /\bstatic\s+final\s+String\s+(\w+)\s*=\s*"([^"]*)"/g
HTL use     = /data-sly-use(?:\.\w+)?\s*=\s*["']([\w.]+)["']/g
```
Rules: read every `.java` under the model roots; for each `@Model` class record FQCN (`package` + simple name). In the annotation body take the first `resourceType = ...` (a string literal, a `{...}` list, or a constant name resolved through same-file constants, then `Class.CONST` constants of any file, then the last two dotted segments, then the simple constant name); keep only values containing `/`; normalise each; index by resource type (later model overrides earlier for the same type). A component's model = (1) model indexed under its resource type, else (2) the first class named by `data-sly-use` in any `.html` directly in the component folder that is an indexed `@Model` class. The model's whole source file (not just the class) is hashed as pseudo-file `[sling-model]`, after removing the `package` line and `import` lines and replacing the simple class name by `__MODEL__`, and the site token by `__SITE__`.

### 3. Pipeline of `runAudit`

Source: `src/audit/auditEngine.ts#runAudit`. Single synchronous run; input is the list of detected projects (project detection is another part).

```
runAudit(projects, options):
  opts = defaults {contentPackagePaths: [], includeUsagePages: true, duplicateThreshold: 50} + options
  projectInfos = projects mapped to ProjectAuditInfo

  # 1. discover components (per project, all projects share one superTypeMap)
  superTypeMap = {}                                   # resourceType -> normalised super type
  for project in projects:
     modelIndex = buildModelIndex(modelRoots(project))
     for appsRoot in findAppsRoots(project):          # existing, de-duplicated
        for compDir in findComponentDirectories(appsRoot):
           walkComponentTree(...)                     # appends AuditComponent, fills superTypeMap

  byResourceType = map(resourceType -> component)     # last component wins on duplicates

  # 2. per component: chain, classification, derived flags
  for comp in all:
     comp.superTypeChain = buildSuperTypeChain(comp.resourceType, superTypeMap)    # max 10, cycle-safe
     r = resolveClassification(comp.resourceType, comp.superType, chain, dirname(comp.sourcePath))
     comp.classification, classificationDetail, ootbBase, customizations = r
     comp.coreModelOverride = classification in (proxied, proxied-customized) and hasSlingModel
     comp.isOverlay = (classification == ootb)
     comp.coreVersionHint = coreVersionHint(ootbBase)
  for comp in all: comp.dialogInherited = !comp.hasDialog and inheritsDialog(comp)

  # 3. content analysis (section 5)
  content = analyzeContent(packagePaths, projectJcrRoots(projects),
                           isKnown = rt -> byResourceType.has(rt) or isOotbResourceType(rt),
                           isLegacy = isLegacyResourceType)
  usage = content.usage;  available = content.analysis.available

  # 4. apply usage + policy flags
  applyUsage(all, usage, available, includeUsagePages)
  applyPolicyAllowance(all, content.analysis)

  # 5. coverage, duplicates, cross-site reuse, summary, recommendations
  usageCoverage   = buildUsageCoverage(...)
  duplicates      = detectDuplicates(all, threshold) ; annotateDuplicates(...)
  crossSiteReuse  = buildCrossSiteReuse(all)
  summary         = buildSummary(...)
  recommendations = generateRecommendations(...)       # stable-sorted high -> medium -> low
  sort all components by (site, name) with localeCompare
  generatedAt = now (ISO)
```

`projectJcrRoots(projects)` (used only to find templates/policies/CF models in source control): for each project, every existing directory among the platform adapter's `usageRoots` (`ui.content/...`, `ui.apps/...`, `content/...` under `src/main/content/jcr_root`) and `componentRoots`, plus `<module>/src/main/content/jcr_root` for each declared module.

`applyUsage`:
```
for comp in components:
   record = usage[comp.resourceType]
   comp.usageKnown = available
   if record: comp.usageCount = record.count; pageCount = len(record.pages);
              templateUsageCount = len(record.templates); xfUsageCount = len(record.experienceFragments)
              usagePages = includePages ? record.pages : []
   for ancestor in comp.superTypeChain: indirect[ancestor] += comp.usageCount
for comp in components:
   comp.indirectUsageCount = indirect[comp.resourceType] or 0
   usageStatus = !available ? 'unknown' : usageCount>0 ? 'used' : indirectUsageCount>0 ? 'indirect' : 'unused'
```
`applyPolicyAllowance`: `policyAllowed = resourceType in policyAllowedComponents  OR  (group != '' and lower(group) in lower(policyAllowedGroups))`.

`buildUsageCoverage`: each component is assigned to the most specific project root that is a path-prefix of its `sourcePath`; `sites` per project are the distinct component `site` values; a site is covered when content is available and `sitePageCounts` has a key equal to that site name (assumes `/apps/<name>` and `/content/<name>` share a name).

`buildCrossSiteReuse`:
```
group components by baseName
for each group with >= 2 distinct sites:
   files = union of fileHashes keys of the group
   match = count of files where every component has the file and all hashes equal
   similarity = files empty ? 100 : round(match/len(files)*100)
   entry = {leafName: baseName, sites, identical: similarity==100, similarity, differences: sorted non-matching files}
sort entries by sites.length desc, then leafName
```
Note this groups across all components with that base name, so `core`-overlay `text`, `mysite/text` and `other/text` are one group.

`buildSummary` and `generateRecommendations` are specified in sections 1.9 and 6.3.

### 4. Component classification

Source: `src/audit/componentClassifier.ts#resolveClassification`, `isOotbResourceType`, `isLegacyResourceType`, `buildSuperTypeChain`, `coreVersionHint`; `src/audit/jcrPaths.ts#normalizeResourceType`.

Normalisation: `trim`, remove a leading `/apps/` or `/libs/` (one or more leading slashes before it), then remove remaining leading slashes and trailing slashes. So `/apps/x/components/y`, `/libs/x/components/y`, `x/components/y` compare equal. No other path is rewritten.

OOTB prefixes (`OOTB_PREFIXES`; a normalised resource type is OOTB if it starts with any):
```
core/wcm/components/  core/cif/components/  core/email/components/  core/fd/components/
wcm/foundation/components/  foundation/components/  commerce/components/
cq/experience-fragments/  dam/cfm/  fd/af/  social/commons/components/
core/wcm/sandbox/  core/franklin/  cq/gui/components/  cq/wcm/  cq/Page
granite/ui/components/  wcm/msm/  wcm/core/components/  dam/components/  dam/gui/
cq/personalization/  cq/cloudserviceconfigs/
```
Note `cq/Page` has no trailing slash (also matches `cq/PageContent...`), and `commerce/components/` also matches a project's own `/apps/commerce/components/...`.

Legacy (deprecated foundation) test `isLegacyResourceType`: normalised type starts with `foundation/components/` (any), or starts with `wcm/foundation/components/` and its first following segment is one of:
```
text image textimage title download list flash table sitemap carousel reference logo search toolbar breadcrumb
profile form external embed iparsys colctrl mobile video slideshow chart accordion tagcloud teaser
```
Super type chain: start at the component's resource type, repeatedly look up its super type in `superTypeMap` (project components only), append the normalised value, stop on a missing entry, on a value already seen (cycle) or after 10 hops. The chain therefore cannot enter `/libs`: it ends at the first ancestor that is not a project component.

Classification algorithm:
```
rt = normalise(resourceType)
if isOotb(rt):                       -> 'ootb', detail 'OOTB component', ootbBase = rt, customizations []
ancestor = first element of chain (closest first) for which isOotb(element)
if none:                             -> 'custom', detail 'No OOTB ancestor in super type chain', ootbBase ''
customizations = detectCustomizations(componentFolder)       # in this order
   'custom dialog'        : file _cq_dialog/.content.xml or cq:dialog/.content.xml
   'custom HTL'           : any *.html directly in folder (not starting '.')
   'custom clientlib'     : sub-folder named 'clientlibs'
   'custom editConfig'    : file _cq_editConfig/.content.xml or cq:editConfig/.content.xml
   'custom design dialog' : file _cq_design_dialog/.content.xml or cq:design_dialog/.content.xml
if none:   -> 'proxied',            detail `Pure proxy of ${ancestor}`, ootbBase = ancestor
else:      -> 'proxied-customized', detail `Extends ${ancestor} with: ${customizations.join(', ')}`
```
Notes: the `superType` argument of `resolveClassification` is not used (only the chain); JSP files, Sling Models, README, thumbnails and an inline `cq:dialog` element do NOT count as customizations (a dialog is a customization only if the dialog folder has a `.content.xml` file); `componentGroup`, categories and naming play no role in classification. `componentGroup` is used only for `AuditSummary.byGroup`, the "no componentGroup" finding and `policyAllowed` matching. There are no thresholds.

`coreVersionHint(ootbBase)`: regex `^core\/wcm\/components\/([a-z]+)\/v(\d+)\/` on `ootbBase`; compare `v<current>` with this static advisory table and return the message when current is lower:
```
accordion 1, breadcrumb 3, button 2, carousel 1, container 2, download 2, embed 3, image 3,
languagenavigation 2, list 4, navigation 2, page 3, tabs 1, teaser 2, text 2, title 3
```
Message: `Core ${name} v${current} → v${latest} available (advisory; verify against your Core Components release)`. Applies to `ootb` overlays as well (their `ootbBase` is themselves). The table is hand-maintained and unverified against any release.

### 5. Usage computation

Source: `src/audit/contentAnalyzer.ts#analyzeContent`, `routeNode`, `ingestInstance`, `ingestTemplateNode`, `finalize`; `src/audit/auditEngine.ts#applyUsage`.

#### 5.1 What counts as an instance and how a page's usage is derived

- A page's usage = a flat walk of every node at or below the page's `jcr:content` (including `jcr:content` itself). Each node that has a `sling:resourceType` property contributes one instance of `normalise(sling:resourceType)`. There is no recursion through the resource type, no template merge, no super-type expansion and no `/apps` -> `/libs` lookup: `/apps/x`, `/libs/x` and `x` are the same string after normalisation, and a relative type is simply `x`.
- The page node's own `jcr:content` counts (so the page component, e.g. `mysite/components/page`, is a used component; `componentCount` includes it).
- Nodes without `sling:resourceType` contribute nothing to counts (they may still contribute references).
- Components in a template's `structure/` and `initial/` subtrees are NOT added to the pages that use the template. They are counted once, as instances belonging to the template (once per node in the template), into the same `usageCount` and `UsageRecord.templates`. Template structure is therefore counted once per template, not once per page; a component present only in a template structure is `used` with `pageCount = 0`.
- Components in XF variants are counted per node into `usageCount` and `UsageRecord.experienceFragments` (once per XF root); an XF is NOT expanded onto the pages that reference it (references are tracked separately as `usedOnPages`).
- Component policies (`components` lists) never count as usage; they only set `policyAllowed`.

Counting rules summary:
| Metric | Rule |
|---|---|
| `UsageRecord.count` / `AuditComponent.usageCount` | per node: pages + XF variants + template structure/initial nodes |
| `UsageRecord.pages` | once per page that has >= 1 instance (page tree only, XF excluded) |
| `UsageRecord.templates` | once per template (only templates that become records: static non-`cq:Template` roots and `rep:*` are skipped before counting) |
| `UsageRecord.experienceFragments` | once per XF root |
| `PageRecord.componentCount` | per node on that page |
| `UnresolvedResourceType.count` | per node, pages + XF variants (templates are not examined) |
| `UnresolvedResourceType.pageCount` | distinct page paths and XF root paths |
| XF/CF `usedOnPages` / `usedInTemplates` / `usedInFragments` | once per referencing page / template / XF root |
| `indirectUsageCount` | each ancestor in a component's `superTypeChain` receives that component's direct `usageCount` once per descendant |

#### 5.2 Super types and "indirect" usage

Direct usage matches only exact `resourceType` equality. A base component that is never rendered directly but is the ancestor (through project components' `sling:resourceSuperType`) of rendered components gets `indirectUsageCount > 0` and `usageStatus = 'indirect'` (UI label "Via proxies" is a presentation detail of the report). Proxies of core components credit the core ancestors in the chain, but only an overlay of that core component under `/apps` exists as an `AuditComponent` to receive it.

#### 5.3 Known, unresolved and legacy resource types

For every distinct resource type found on pages and in XF variants (not templates):
```
if isLegacyResourceType(rt):                       kind = 'legacy'
elif not (byResourceType.has(rt) or isOotb(rt)):   kind = 'unresolved'
else:                                              not reported
```
- `unresolved` = the string is neither a component defined in the audited projects nor starts with an OOTB prefix. Any other `sling:resourceType` value on any node (including non-component values and components shipped by other repositories) is reported as unresolved; there is no repository lookup.
- `legacy` takes precedence over `unresolved`; `wcm/foundation/components/*` and `foundation/components/*` types are OOTB-prefixed so they are never `unresolved`, only possibly `legacy`.
- `PageRecord.unresolvedComponents` lists only the `unresolved` ones of that page.
- Recommendation rows: `unresolved` -> category `content`, impact `high`; `legacy` -> category `compatibility`, impact `high` (verbatim in 6.3).

#### 5.4 Templates: "Template not provided" and related states

- `UnresolvedTemplate` / label `Template not provided` (column "Finding" of the Unresolved References sheet, `src/audit/excelReporter.ts#addUnresolvedSheet`): a non-empty `cq:template` value found on some page whose string does not equal the `path` of any template record. A template record exists only if the template root was seen in a package or in the project's checked-in `/conf` or `/apps/**/templates` tree. It is a statement about the supplied data, not about the live repository: a template that exists in the instance but was not exported (e.g. `/conf` missing from the package, or a template under `/libs`, which is never matched because the static regex only accepts `/apps`) is "not provided". Static template nodes whose primary type is not `cq:Template` are also "not provided".
- Sorted by `pageCount` descending (ties in page-traversal order). When at least one exists, the following warning is appended to `ContentAnalysis.warnings`, verbatim: `` `${n} template(s) used by ${pagesAffected} page(s) were not found, so their structure and policies are not analysed. Include the /conf/<site> content (templates, policies) in a package, then re-run. They are listed on the Unresolved References sheet.` ``
- Pages with empty `cq:template` are not "not provided"; they produce the recommendation `${n} page(s) have no template`.
- `TemplateRecord.usedByPageCount = null` (UI text `n/a`, "usage unknown (no content packages)") when no content was analysed; `0` (UI text `UNUSED`) when content was analysed and no page references it; else the count (UI `Used`).
- Template usage counts pages only. XF variant pages (under `/content/experience-fragments`) are not part of the page set, so templates used solely by XF variants (such as `xf-web-variation`) are reported with `usedByPageCount = 0`.

#### 5.5 Other missing / unknown states

| State | Meaning and how it is determined |
|---|---|
| `ContentAnalysis.available = false` | No package node under `/content/`, `/conf/` or `/apps/<app>/**/templates/` was read (`packageNodes == 0`). Effects: `usageStatus = 'unknown'`; `summary.usageAnalysisAvailable = false`; `pages`, `experienceFragments`, `contentFragments`, `contentFragmentModels` are `[]`; `unusedTemplates = 0`; `templates[].usedByPageCount = null`; all usage-based recommendations are skipped; usage map is cleared. If package paths were given but nothing was read, warning `Content packages were provided but no content nodes were found; page-level analysis is unavailable.` is added. |
| `available = true` with zero pages | Possible: any node under `/conf` or DAM counts. Every component then becomes `unused`. |
| `UsageCoverage.uncoveredSites` | A project's component `site` has no equally named `/content/<site>` with pages. |
| `usageStatus = 'indirect'` | See 5.2. |
| XF `title` empty source | Falls back to last path segment. |
| CF `model = ''` | `jcr:content/data@cq:model` absent. |
| Template `status = ''` | Editable template with no `status` on `jcr:content`. `'n/a'` for static. |
| `DuplicateMatch.canonical` when usage unknown | Always `componentA`. |

Warnings (all verbatim, appended to `ContentAnalysis.warnings`; none abort the audit): `Malformed XML skipped: ${name}`, `Content package path not found: ${input}`, `Ignored (not a .zip or folder): ${input}`, `Could not read ${zip}`, `No .zip files or jcr_root folder found in ${dir}`, `Skipped ${file} (${MB} MB): larger than the 1536 MB limit. Unzip it and pass the folder instead.`, `Could not open ${file} as a zip archive.`, `Could not list entries of ${label}`, `Skipped oversized entry ${name} in ${file}`, `Could not open embedded package ${name} in ${file}`, `${file} has no jcr_root/**/.content.xml entries, so it contributes nothing. Is it a FileVault content package (zip with META-INF and jcr_root)?`.

#### 5.6 `finalize` pseudocode (content analysis outputs)

```
# Experience fragments
for each XF page that isVariant(): root = parent(path); require root under /content/experience-fragments/ and longer
   group variants by root; variantToRoot[variantPath] = root
fragmentRoots[root] = {title, site, variants sorted, components = union of variants' resource types sorted,
                       lastModified = max string of variants' cq:lastModified}

# Content fragments
fragments[assetPath] for DAM assets with contentFragment=='true' or a data node

if available:
  for page in pages (set order = package traversal order):
     sitePageCounts[site]++
     for (rt,count) in page.instances: usage[rt].count += count; usage[rt].pages.push(page.path)
                                       noteUnresolved(rt,count,page.path)
     xfRefs = unique resolveFragmentRef(ref) over page.refs ; cfRefs likewise
     fragmentRoots[x].usedOnPages.push(page.path) for x in xfRefs ; fragments[c].usedOnPages.push(page.path)
     if page.cq:template != '': templateUsers[template].push(page.path)
     emit PageRecord
  for each XF root with variants:
     for variant instances: usage[rt].count += n; usage[rt].experienceFragments += root (unique); noteUnresolved(rt,n,root)
     for variant refs: nested XF != root -> nested.usedInFragments += root ; CF -> fragments[c].usedInFragments += root,
                                                                           record.contentFragments += c
# Templates
for each template aggregate (skip: static without primaryType cq:Template; name starting 'rep:')
   xfRefs from structure/initial references ; CF refs -> fragments[c].usedInTemplates += templateRoot (only if available)
   if available: fragmentRoots[x].usedInTemplates += templateRoot ;
                 for (rt,count) in template.instances: usage[rt].count += count; usage[rt].templates += templateRoot
   emit TemplateRecord (usedByPages = templateUsers[root] sorted)
templates sorted by path (localeCompare)
unresolvedTemplates = templateUsers keys not equal to any TemplateRecord.path, sorted by pageCount desc
CF models: model nodes + synthetic model records for model paths referenced by fragments but not defined
unresolvedResourceTypes sorted by count desc, then resourceType (localeCompare)
pages sorted by path; experienceFragments, contentFragments sorted by path
```
Template aggregation order: packages are scanned first and then project roots; for a template root already seen in a package, project nodes of that root are ignored entirely.

### 6. Unused detection and duplicate detection

#### 6.1 Support matrix (today)

| Asset | Unused analysis | Duplicate analysis |
|---|---|---|
| Components | YES: `usageStatus = 'unused'` (no direct usage in pages, XF variants, template structure/initial and no indirect usage via project descendants); only meaningful when content packages were supplied. | YES: file-hash similarity between components (section 6.2); also `crossSiteReuse` by base name. |
| Templates | YES: `usedByPageCount === 0` (no analysed page has `cq:template` equal to the template path). Counted in `summary.unusedTemplates`. | NO |
| Experience Fragments | YES: no page, template or other XF references the XF root (`usedOnPages + usedInTemplates + usedInFragments` empty). | NO |
| Content Fragments | YES: same rule as XF (references found by property scan only; headless consumption is invisible, the recommendation text says so). | NO |
| CF models | NO unused flag; only `fragmentCount` (0 = no analysed fragment uses it). | NO |

#### 6.2 Duplicate detection algorithm (`src/audit/duplicateDetector.ts`)

Per component, a map `fileKey -> hash`:
- Files: recursive over the whole component folder (nested component folders and clientlibs included) with names ending in one of `.content.xml .html .jsp .jspf .js .css .less .scss .json`.
- Key: path relative to the component folder, `/`-joined; for files directly in the folder whose base name (without extension) equals the folder name the key is `__NAME__<ext>` (so `hero/hero.html` and `banner/banner.html` compare script-to-script).
- Hash: SHA-256 hex, first 16 characters, of the normalised text. Normalisation: CRLF -> LF; for names ending `.content.xml`, parse the XML, drop attributes `jcr:title, jcr:description, componentGroup, sling:resourceSuperType, cq:icon, cq:lastModified, cq:lastModifiedBy, jcr:created, jcr:createdBy, jcr:lastModified, jcr:lastModifiedBy, jcr:mixinTypes` and every `xmlns*` attribute, sort object keys alphabetically, serialise to JSON (unparsable XML falls back to trimmed text); all other files use trimmed text. Then every occurrence of the component's `site` string is replaced by `__SITE__` (plain case-sensitive substring replace).
- Extra pseudo-file `[sling-model]` when a model is bound (section 2.4).

Candidate pairs (set of unordered resource-type pairs, ordered A<B by string compare):
```
G1: components grouped by baseName            -> every pair in each group of size >= 2 (no size cap)
G2: components grouped by (htl|jsp ':' hash) of each file key ending .html / .jsp
                                               -> every pair in groups of size 2..25 (larger groups ignored)
skip pair if one resourceType startsWith (other + '/')   # a component and its versioned child are one family
```
Compare pair:
```
files = union of keys ; matching = keys with equal hash in both ; differing = the rest (incl. one-sided keys)
similarity = files empty ? 100 : Math.round(len(matching)/len(files)*100)
recommendation = 100 -> 'remove-duplicate' ; >= 80 -> 'merge' ; else 'keep-separate'
kind = similarity == 100 ? 'exact' : 'near' ; scope = siteA == siteB ? 'same-site' : 'cross-site'
keep pair if similarity >= threshold (default 50, inclusive)
```
Sort: similarity descending, then `componentA`, then `componentB` (`localeCompare`). Renamed copies are found through G2; same-site `v1`/`v2` forks through G1.

#### 6.3 Tie-breaks, remediation text, recommendations

`annotateDuplicates`: `canonical` = A when usage unknown or `usageA >= usageB` (ties favour A, the alphabetically first), else B. `usageNote = usageKnown ? ' (<keepUsage> vs <otherUsage> instance(s))' : ''`. `remediation`:
- exact and cross-site: `Identical after ignoring site names. Keep ${keep}${usageNote}: repoint ${other} content to it and delete the copy, or move it to a shared component library.`
- exact and same-site: `Identical copy in the same site. Keep ${keep}${usageNote}, repoint ${other} content and delete the copy.`
- near: `Differs in: ${first 4 differingFiles joined by ', ' or 'no files'}${more than 4 ? ', …' : ''}. ` followed by (similarity >= 80) `Fold the differences into ${keep}${usageNote} using dialog options or policies, then retire ${other}.` or `Review manually; consolidation is only worthwhile if the differences are cosmetic.`

Recommendations (`generateRecommendations`; a row is emitted only if its `affectedComponents` is non-empty; final list stable-sorted high, medium, low). Format: category / impact / finding / recommendation / affected.

Usage-based rows (only when `usageAnalysisAvailable`):
1. cleanup / medium / `${n} custom component(s) are not used on any analysed page, template or fragment` / `Confirm with content owners, then remove. Components still allowed by a template policy need the policy updated first.` / resource types with `usageStatus 'unused'` AND `classification 'custom'`.
2. governance / low / `${n} unused component(s) are still allowed by template policies` / `Remove them from policy allowed-component lists so authors cannot add them by accident.` / unused AND `policyAllowed` AND classification not `ootb`.
3. content / high / `${n} resource type(s) are used in content but defined nowhere in the audited projects` / `Authored content points at components that do not exist here: they render empty or error. Restore the component, repoint the content, or confirm they ship from another repository.` / kind `unresolved`.
4. compatibility / high / `${n} deprecated foundation component(s) are used in content` / `Replace with the equivalent Core Components before moving to AEM as a Cloud Service.` / kind `legacy`.
5. cleanup / low / `${n} template(s) are not used by any analysed page` / `Disable or delete unused templates, and drop them from allowed-template lists.` / template paths with `usedByPageCount === 0`.
6. compatibility / high / `${n} static (legacy) template(s) are still in use` / `Convert to editable templates; static templates are not supported for new development on AEMaaCS.` / `kind 'static'` and used by >= 1 page.
7. content / medium / `${n} template(s) are referenced by pages but not found in the audited projects or packages` / `Pages reference templates that were not provided. Include /conf in the content package, or fix the cq:template references.` / unresolved template paths.
8. content / low / `${n} draft or disabled template(s) still have pages` / `Enable the template, or migrate its pages to a supported template.` / editable templates with `status` not `''` and not `'enabled'` and used by >= 1 page.
9. content / low / `${n} page(s) have no template` / `Pages without cq:template cannot be edited with template policies; review whether they are still needed.` / page paths with empty `template`.
10. cleanup / low / `${n} Experience Fragment(s) are not referenced by any analysed page, template or fragment` / `Remove unused fragments, or confirm they are referenced from content outside the provided packages.` / XF paths.
11. cleanup / low / `${n} Content Fragment(s) are not referenced by any analysed page, template or fragment` / `Fragments may still be consumed headlessly (GraphQL / API). Confirm with the consuming teams before removing.` / CF paths.

Always evaluated (no content needed):
12. consolidation / high / `${n} pair(s) of components are identical across sites` / `Extract into a shared component library and repoint content. Each duplicate row lists the component to keep.` / exact + cross-site pairs.
13. consolidation / high / `${n} pair(s) of identical components exist within the same site` / `Delete the redundant copy after repointing its content.` / exact + same-site.
14. consolidation / medium / `${n} pair(s) of near-duplicate components (>=80% similarity)` / `Evaluate merging, using dialog variations or policies for the differences listed per pair.` / near pairs with `similarity >= 80`.
15. consolidation / high / `${n} component(s) are identical across multiple sites` / `Consolidate into a shared component library for cross-site reuse.` / `CrossSiteEntry` with `identical` and >= 2 sites (affected = `leafName`).
16. migration / high / `${n} component(s) still use JSP rendering` / `Migrate JSP components to HTL; JSP is not a supported rendering path for AEM as a Cloud Service.` / `hasJsp && !hasHtl`.
17. compatibility / high / `${n} component(s) have a classic UI dialog` / `Convert to Touch UI (Granite) dialogs; classic UI authoring is not available on AEMaaCS. The AEM Modernization Tools can automate most of this.` / `hasClassicDialog`.
18. compatibility / high / `${n} overlay(s) of OOTB components under /apps` / `Overlays of /libs and Core Components break silently on upgrades and are restricted on AEMaaCS. Replace with a proxy component plus Sling Resource Merger customisations.` / `isOverlay`.
19. compatibility / high / `${n} component(s) inherit from deprecated foundation components` / `Re-parent onto the equivalent Core Component before migrating.` / any chain element `isLegacyResourceType`.
20. migration / low / `${n} proxy component(s) point at an older Core Component version` / `Review the newer version and upgrade the proxy if the markup change is acceptable. Advisory: verify against your Core Components release.` / non-empty `coreVersionHint`.
21. governance / low / `${n} custom component(s) have no authoring dialog` / `Add authoring dialogs to custom components for better author experience` / custom AND `!hasDialog && !dialogInherited && !hasClassicDialog`.
22. governance / medium / `${n} HTL component(s) have no Sling Model` / `Add Sling Models for testability and separation of concerns` / custom AND `hasHtl && !hasSlingModel`.
23. governance / low / `${n} component(s) have no componentGroup` / `Components without a group are not offered in the editor component browser; set componentGroup or mark them ".hidden".` / classification not `ootb` AND empty `group`.
24. performance / low / `${n} component(s) have a super type chain deeper than 3 levels` / `Consider flattening deep proxy chains to improve render performance and maintainability` / `superTypeChain.length > 3`.

Presentation-only: the report's `Heavy` (>=10), `Moderate` (>=3), `Light`, `Via proxies`, `UNUSED`, `n/a` labels are produced by `src/audit/excelReporter.ts#usageStatusLabel` and are covered in another part.

### 7. Dialog analysis

Source: `src/audit/dialogAnalyzer.ts#analyzeDialog`, `src/scanner/dialogFields.ts` (shared with the catalog scanner), `src/audit/auditEngine.ts#inheritsDialog`.

Data needed: the component node, its `cq:dialog` subtree (inline child and/or `_cq_dialog` / `cq:dialog` folder whose `.content.xml` files, at any depth, are merged), and for the classic check the component's `dialog` child. In a live repository this is the `cq:dialog` subtree plus a possible `dialog` child node.

Checks (there are no per-check scores; the only "severities" are those of the two recommendation rows below):
| Output | Rule |
|---|---|
| `hasDialog` | Inline `cq:dialog` child exists, or folder `_cq_dialog` or `cq:dialog` exists in the component folder. |
| `dialogFieldCount` | Visit every node of the merged dialog; a node counts when its `name` attribute starts with `./`, does not match `/@(Delete\|TypeHint\|DefaultValue\|ValueFrom\|MoveFrom\|CopyFrom\|IgnoreBlanks)$/`, and is not a hidden system field (`sling:resourceType` ends with `/hidden` and name matches `^\.\/(sling\|jcr):`). Unique by `name` across the whole dialog (multifield composites listed once). Node type is not checked. |
| `dialogTabCount` | Sum over every node whose `sling:resourceType` equals exactly `granite/ui/components/coral/foundation/tabs` of the number of child nodes of its `items` child (exact string; `/libs/...` spelling or a different tab component is not matched). |
| `hasClassicDialog` | Inline `dialog` child element exists (any content), OR a file `dialog/.content.xml` or `dialog.xml` exists in the component folder whose text matches `/cq:Dialog\|xtype=/`. |
| `dialogInherited` | `!hasDialog` and walking `superTypeChain` closest first: if the ancestor is a project component, return true when it has a dialog (otherwise keep walking); if the ancestor is not a project component, return true when its normalised type starts with `core/` (assumption: every core component has a dialog); other non-project ancestors are skipped. |

Recommendation rows driven by dialog data: classic dialog (compatibility/high, row 17) and "no authoring dialog" (governance/low, row 21; excludes inherited and classic). `summary.withoutDialog` counts only components with `hasDialog == false`, regardless of inheritance. `proxied` pure proxies have `hasDialog == false`.

Related but outside the audit: the catalog quality score weights `hasDialog` at 25 of 100 (`src/core/quality.ts#checks`); Cloud Doctor rule `component.require-dialog` (`src/core/doctor.ts`). `src/core/remediation.ts` does not relate to the audit (it plans Cloud Doctor config/governance/README fixes); the audit's `remediation` strings are unrelated to it.

### 8. Performance, limits, quirks, port notes

#### 8.1 Limits and performance characteristics

- Constants: component discovery depth `MAX_COMPONENT_DIR_DEPTH = 4`; skipped dirs `clientlibs, i18n, osgiconfig, install` (discovery only); chain depth 10; script-hash duplicate group cap 25; zip size cap 1.5 GiB; entry size cap 25 MiB; nested zip depth 2 (only inside `/install*/` folders).
- Everything is in memory and synchronous: every interesting package `.content.xml` is fully parsed and every page's instance map retained; no pagination, no cap on pages, lists are never truncated (the VS Code panel truncates `topUnused` to 20, `topUsed` to 10 and warnings to 10 in `src/webview/catalogTabs/auditTab.ts`, VS Code specific).
- Candidate duplicate pairs from the base-name group are O(n^2) with no cap; `pushUnique` uses linear `includes`.
- The runtime Java generated by the extension (outside this part: `src/templates/ComponentUsageService.java.hbs`, `ComponentDuplicateService.java.hbs`, `ComponentFingerprint.java.hbs`) has its own live-repository usage index and duplicate grouping with different rules (page-level usage from JCR-SQL2 batches of 40 resource types, published-only filter via `ReplicationStatus`; a comment there records that on AEMaaCS a query that cannot use an index is aborted after reading more than 100,000 nodes). Those rules are not the audit's rules and are not specified here: `unclear:` how the porter should reconcile them.

#### 8.2 Known gaps and quirks (do not copy blindly)

1. Exact-string usage matching: no search-path resolution, `/apps` overlay and `/libs` original collapse into one key; duplicate resource types across projects overwrite each other in `byResourceType` and share usage; two components with the same resource type in different projects produce a bogus 100% self-pair in duplicates.
2. Usage is "what is physically in the page": template structure/initial components are counted once per template, never per page; XF content is credited to the XF, not to referencing pages; policies are ignored.
3. Pages are not required to be `cq:Page`; any `/content/**` node with a `jcr:content` segment (excluding DAM and XF) counts; no replication-status filter and no published/unpublished split (`replicationAction` is only copied).
4. Templates used only by XF variant pages (e.g. `xf-web-variation`) are always "UNUSED"; template usage ignores `cq:allowedTemplates`, template inheritance and any non-page consumer.
5. `ContentAnalysis.available` only means "some node under `/content`, `/conf` or template folders was read"; it can be true with zero pages, turning every component into `unused`.
6. Unresolved resource types are string misses against project components plus OOTB prefixes; non-component `sling:resourceType` values and components from other repositories are reported as unresolved; template structure nodes are never checked.
7. `TemplateRecord.origin = 'both'` is unreachable (packages are scanned before project roots and the project copy of an already seen template root is skipped).
8. Similarity is rounded: 99.5% or more becomes 100 and `kind = 'exact'` / `remove-duplicate` even when one file differs; the `__SITE__` replacement is a plain substring replace, so a short site name (for example `core` or `a`) rewrites unrelated text and can create false equality; file keys recurse into nested component folders so a parent component's hashes include its versioned children.
9. `volatile` attributes (`sling:resourceSuperType`, title, group, icon, timestamps) are ignored for the XML hash, so two proxies of different core components can look identical.
10. `policyAllowed` is global: it unions every policy under every `/conf/**/settings/wcm/policies` and never resolves which template/container uses which policy; group matching is case-insensitive and member lists split on commas.
11. Customization detection requires dialog/editConfig/design-dialog `.content.xml` files in folders and ignores inline child nodes, JSP and Sling Models, whereas `hasDialog`, `hasEditConfig`, `hasDesignDialog` also accept inline nodes.
12. OOTB prefix list is a static string list (`commerce/components/` and `cq/Page` are broad); the Core Components latest-version table is static and advisory; the legacy foundation list is static.
13. `inheritsDialog` assumes any non-project ancestor starting with `core/` has a dialog; `dialogTabCount` matches only the exact tabs resource type.
14. `usageCoverage` assumes the `/apps/<name>` folder name equals the `/content/<name>` site name; `PageRecord.language` can match the site segment itself (a two-letter site name).
15. `usagePages`, `UsageRecord.pages`, `fragment.usedOnPages` and `unresolvedTemplates[].pages` are in traversal order (unspecified); sort in the port.
16. `contentPackagesAnalyzed` counts input paths, not packages or zips.
17. Reference detection treats any property whose value starts with `/content/` (single or multi-value member) as a reference, including any text property whose whole value starts with `/content/`, and only resolves refs equal to or below an XF/CF path; paths embedded inside longer text/HTML values are not seen, and CF-to-CF references and asset references are not analysed.
18. Project-level `sourcePath` is an absolute local path; it has no meaning in a repository port.

#### 8.3 Port notes (live JCR on Author, Java 8; recommendations, not behaviour of the TS code)

- Components: replace folder-name heuristics with a query for nodes of type `cq:Component` under `/apps` (and `/libs` if the OOTB base must be resolved by real data), e.g. via `ResourceResolver#findResources(query, Query.JCR_SQL2)` as the generated runtime already does. Resource type = path below the search root; keep both `/apps` and `/libs` origin instead of collapsing.
- Super-type chain: use Sling's own resolution (`ResourceResolver#getParentResourceType(String)` / `ResourceUtil.getResourceSuperType`), which follows `/apps` then `/libs`; this removes the "chain stops at first non-project ancestor" limitation and makes `isKnownResourceType` a real `getResource` lookup over `ResourceResolver#getSearchPath()`.
- Instance counting: read the `sling:resourceType` property via `ValueMap` (not `Resource#getResourceType()`, which falls back to the node type) while recursing `Resource#listChildren()` from each page's `jcr:content`. Properties are typed in the repository: `components`, `allowedPaths` are `String[]` (no bracket/comma parsing), dates are `Calendar` (format to ISO-8601 before comparing), so the FileVault `{Type}` stripping and multi-value parsing disappear.
- Pages: no equivalent of "any node with jcr:content"; decide between node type `cq:Page` (e.g. `PageManager`/`Page#listChildren`) and the TS behaviour; the replication filter used by the generated runtime is `com.day.cq.replication.ReplicationStatus#isActivated` on `jcr:content`.
- Template link: `jcr:content@cq:template` equality is exact string match in the TS; live data can be resolved with `ResourceResolver#getResource` and the "Template not provided" state becomes "template node not found / not readable by the service user" (distinguish missing from unreadable).
- Policies: the TS only collects `components` from policy nodes; the real mapping is template `policies/jcr:content/**@cq:policy` -> `/conf/<site>/settings/wcm/policies/<path>@components`; resolving it would allow per-template allowed lists (TS never did this).
- XF and CF: XF variant detection by `cq:xfVariantType`/`cq:xfMasterVariation`; CF by `dam:Asset` with `jcr:content@contentFragment = true` (or a `jcr:content/data` node) and model path `jcr:content/data@cq:model`; reference scanning in the TS is "any property value starting with /content/", which in a live repository needs either full traversal of `/content` or property-specific queries; whichever is chosen, bound it (AEMaaCS aborts unindexed queries after 100,000 traversed nodes, per the comment in `ComponentUsageService.java.hbs`).
- Dialogs: walk the `cq:dialog` descendants once; no merging of split files is needed. The classic-dialog flag becomes "child node `dialog` exists (and/or `jcr:primaryType = cq:Dialog` / `xtype` property)"; the TS treated any inline `dialog` child as classic.
- Sling Models: the TS scans Java source; there is no repository equivalent. `unclear:` which runtime data source should replace `hasSlingModel`, `modelClass`, `coreModelOverride` (the porter must choose one, for example OSGi service registrations of Sling Models adapter factories, and verify it on both AEMaaCS and 6.5).
- Duplicate fingerprint: the TS hashes files on disk; in the repository the equivalent inputs are the component's child nodes/properties and nt:file contents; the same normalisation rules (drop volatile properties, order independence, site-token replacement, CRLF normalisation) are the portable part. The generated runtime's `ComponentFingerprint` is a separate implementation (not analysed here).
- `jcr:lastModified`-style comparisons: compare epoch values, not strings.
- Platform: `migrationReadiness` and `platform` come from the Maven reactor; with two product branches (AEMaaCS, 6.5) the equivalent is a build-time/branch constant; `unclear:` whether `migrationReadiness` is wanted on the 6.5 branch only.

### 9. Tests as specification

#### 9.1 `test/audit.test.ts`

Fixtures (temp dirs): AEMaaCS reactor with components `mysite/components/button` (super `core/wcm/components/button/v2/button`, no dialog, no HTL), `hero` (no super, dialog with two fields `./title` required and `./text`, HTL `hero.html` using `data-sly-use.model="com.example.models.hero"`), `teaser` (super `core/wcm/components/teaser/v2/teaser`, dialog, HTL) and a `TeaserModel.java` with `@Model(... resourceType = "mysite/components/teaser")` in `core/src/main/java`; AMS reactor with `legacysite/components/carousel` (HTL).
- Project detection: AEMaaCS detected and not AMS; AMS detected and not AEMaaCS; mixed workspace folder yields 2 projects (belongs to project detection, listed for completeness).
- Classifier: OOTB check (`core/wcm/components/button/v2/button`, `core/cif/components/product/v1/product`, `wcm/foundation/components/text` true; `mysite/components/hero` false); chain `['core/wcm/components/button/v2/button','core/wcm/components/button/v1/button']`; pure proxy -> `proxied` with `ootbBase`; with `_cq_dialog/.content.xml` -> `proxied-customized` containing `'custom dialog'`; no ancestor -> `custom`.
- Duplicates (unit, with hand-built components and `hashComponentFiles`): identical files -> one pair, similarity 100, `remove-duplicate`; same `.content.xml` but different `teaser.html` -> similarity 50, `matchingFiles ['.content.xml']`, `differingFiles ['teaser.html']` (key is not `__NAME__` because the temp folder name differs).
- Content package parser: zip with page `jcr:content` having children `hero`, `teaser`, `teaser2` -> usage counts hero 1, teaser 2, page type `mysite/components/page/homepage` 1 (the `jcr:content` node counts), `meta.totalPages > 0`, `sitePageCounts.mysite > 0`; folder of zips -> `sitePageCounts.site === 1` and usage of `site/components/page` 1.
- Audit engine: AEMaaCS project -> 3 components; `button` proxied, `ootbBase` set, `coreModelOverride` false; `hero` custom; `teaser` `proxied-customized` with customizations `custom dialog` and `custom HTL`, `hasSlingModel` true, `coreModelOverride` true, `modelClass` `com.example.models.TeaserModel`; `summary.withCoreModelOverride = 1`, `coreProxiesWithoutModelOverride = 1`. AMS project -> 1 component, `platform` `ams`, `migrationReadiness` not null. Mixed workspace -> 4 components, 2 sites.
- Content integration: package with `hero` x1 and `button` x2 on a page -> `hero.usageCount 1`, `button.usageCount 2`, `teaser.usageCount 0`, `summary.unusedComponents >= 1`.
- Recommendations: AMS fixture plus a JSP-only component and a package that uses only the carousel -> recommendations include categories `cleanup` and `migration`.
- Excel generation only asserts the file exists and is > 1000 bytes.

#### 9.2 `test/audit-content.test.ts`

Fixture: project with components `hero`, `button`, `container`, `page`, `xf`, `cf`, `neverused`; one content package (zip) built by `contentPackage()`: home page `/content/mysite/en` (inline `jcr:content` with `cq:template=/conf/mysite/settings/wcm/templates/page-content`, `cq:lastReplicationAction=Activate`, children `hero`, `hero2` with `/apps/mysite/components/hero`, `header` xf component with `fragmentVariationPath=/content/experience-fragments/mysite/en/header/master`, `promo` cf component with `fragmentPath=/content/dam/mysite/frags/promo`, `old` `foundation/components/text`, `ghost` `othersite/components/ghost`), page `/content/mysite/en/about` written in real FileVault layout (`about/_jcr_content/.content.xml`, `_jcr_content/root/.content.xml`), XF `header` (root with title `Header XF`, `master` variant with `cq:xfVariantType=web` and a `button`), XF `footer` (variant only), CF `promo` and `orphan` (`contentFragment=true`, `data@cq:model`), templates `page-content` (structure with an XF component) and `landing` (`status=draft`), and a policy node with `components="[/apps/mysite/components/hero,group:MySite - Content]"`.
- jcr path helpers: `/content/site/_jcr_content/root` -> `/content/site/jcr:content/root`; `_cq_dialog` -> `cq:dialog`; unknown prefix `_custom_folder` unchanged; `normalizeResourceType` strips `/apps/` and `/libs/`; `componentBaseName`: `teaser/v2` and `teaser` -> `teaser`, `content/teaser/v10` -> `teaser`.
- Mapping test pins: `content.available` and `summary.usageAnalysisAvailable` true; pages are exactly `['/content/mysite/en','/content/mysite/en/about']`; home `template`, `language 'en'`, `experienceFragments ['/content/experience-fragments/mysite/en/header']`, `contentFragments ['/content/dam/mysite/frags/promo']`, `unresolvedComponents ['othersite/components/ghost']`; `hero.usageCount 3`, `pageCount 2`, `usagePages` in that order, `usageStatus used`, `policyAllowed true` (the `/apps/...`-prefixed `hero2` counts for the same component; group match case-insensitive); `button.usageCount 1`, `xfUsageCount 1`, `pageCount 0` (XF components are credited to the fragment); `neverused` is `unused`; template `page-content` `usedByPageCount 2`, `structureComponents` contains `mysite/components/xf`, `experienceFragments` `[header XF]`, `status 'enabled'`; `landing` `usedByPageCount 0`, `summary.unusedTemplates 1`; XF `header` title `Header XF`, `usedOnPages ['/content/mysite/en']`, `usedInTemplates ['/conf/mysite/settings/wcm/templates/page-content']`, components contain `mysite/components/button`; XF `footer` unused, `summary.unusedExperienceFragments 1`; CF `promo` `usedOnPages ['/content/mysite/en']`, `model '/conf/mysite/settings/dam/cfm/models/promo'`, `summary.unusedContentFragments 1`, the (undefined) model gets a synthetic record with `fragmentCount 2`; `unresolvedResourceTypes`: `othersite/components/ghost` kind `unresolved`, `foundation/components/text` kind `legacy`, `summary.unresolvedResourceTypes 1`.
- No packages: local project `/content` is ignored; `content.available false`, `pages []`, `usageAnalysisAvailable false`, `unusedComponents 0`, `usageStatus 'unknown'`, no recommendation matching `/zero usage|not used on any/`; the project's `/conf` template is still inventoried with `usedByPageCount null`, `origin 'project'`.
- Inputs: unzipped package folder, package nested as `jcr_root/apps/mysite-packages/install/content.zip` inside another zip, zip with one wrapping folder (`my-export-07-10/jcr_root/...`) all yield 2 pages; a zip with only `META-INF/vault/filter.xml` -> `available false` and warning matching `/empty\.zip has no jcr_root/`; an unreadable zip and a missing path -> warnings matching `/broken\.zip/` and `/not found/`, no exception.
- Component analysis: base `base/components/card` unused directly but a proxy `mysite/components/card` with super `/apps/base/components/card` is used once -> base `usageCount 0`, `indirectUsageCount 1`, `usageStatus 'indirect'`, proxy `superType` normalised; super `/libs/core/wcm/components/text/v2/text` -> `proxied`, `ootbBase core/wcm/components/text/v2/text`; split dialog (`_cq_dialog/.content.xml` plus `_cq_dialog/content/items/tabs/.content.xml`) -> `hasDialog`, `dialogFieldCount 2` (title and subtitle; `./title@Delete` and hidden `./sling:resourceType` ignored), `dialogTabCount 2`; child of a component with a dialog -> `dialogInherited`; `dialog/.content.xml` with `cq:Dialog` -> `hasClassicDialog`, a `compatibility` recommendation matching `/classic UI dialog/`, and the "no authoring dialog" row excludes the inherited and classic components; Sling Model discovery via a constant (`resourceType = ConstModel.RESOURCE_TYPE`), a multi-model file with `resourceType = {"mysite/components/second", "mysite/components/other"}` and `data-sly-use` of an `@Model` class without `resourceType`; overlay `/apps/core/wcm/components/text/v2/text` -> `isOverlay`, recommendations matching `/overlay/` and `/deprecated foundation/` (a component with super `foundation/components/text`).
- Duplicates: `teaser/v1` vs `card/v1` (only the version folder name in common, threshold 90) -> no pair; renamed copies in two sites (`siteone/banner`, `sitetwo/banner`, differing titles/groups/`data-sly-use` classes/text containing the site name) -> one pair, similarity 100, `kind exact`, `scope cross-site`, `canonical siteone/components/banner` because it has usage 2 versus 0, remediation matching `Keep siteone/components/banner`; `hero/v1` and `hero/v2` with equal HTML in one site -> one pair with `scope same-site`.
- Excel report (engine-relevant parts only): 12 pages x 30 components referencing an absent template produce the warning matching `/1 template\(s\) used by 12 page\(s\) were not found.*\/conf\/<site>/` and all 12 pages appear under the unresolved template; the workbook sheet names and layout are covered in the reporter part. The no-content case omits `Pages` and `Component-Page Map` and adds `Page-Level Analysis`.
- Audit CLI: `--format json` writes a JSON whose `summary.usageAnalysisAvailable` is true, `content.pages` length 2, `content.templates[].name` sorted `['landing','page-content']`, and `components[0].fileHashes` undefined; exit code 0; default format writes an `.xlsx` larger than 1000 bytes; unknown option `--nope` returns exit code 2.

#### 9.3 `test/webview/auditBrowse.test.ts` (VS Code webview, not portable)

Pins the audit tab UI only: the "browse packages" button posts `{ tab: 'audit', type: 'browsePackages' }`; button label `Add .zip file(s)`; guide text mentions `/content/<site>`, `/conf/<site>` and `Templates sheet`; a `packagesSelected` message updates the list; the picker allows files and not folders; `describePackagePath` (in `src/webview/catalogTabs/auditTab.ts`) returns `{ ok: false }` for a missing path, an empty folder and a non-zip file, `{ ok: true, note: '<dir>: 1 zip file(s)' }` for a folder with one zip, and a note containing `jcr_root` for an unzipped package. Its messages are `Enter a path to a .zip file or a folder.`, `Path not found: ${input}`, `${name}: package zip`, `${name} is not a .zip file.`, `Cannot read folder: ${input}`, `${name} has no .zip files or jcr_root folder. Pick the folder that contains them.`, `${name}: unzipped package (jcr_root)` / `${n} zip file(s)` joined by ` + `.

#### 9.4 `test/helpers/fixture.ts`

Catalog fixtures (AEMaaCS, AMS, AMS with `bundle`/`content` module names) containing one `sample-site/components/content/button` component with catalog metadata properties, a one-field dialog, `README.md`, a thumbnail and a `@Model` class; used by the webview test only to create a workspace. No audit assertions are made against it.

### 10. Inventory

| Source file | Role |
|---|---|
| `src/audit/auditEngine.ts` | Orchestrates the audit: component discovery, classification, usage application, duplicates, coverage, summary, recommendations. |
| `src/audit/componentClassifier.ts` | OOTB/legacy prefix lists, super-type chain, classification and customization detection, Core version hints. |
| `src/audit/contentAnalyzer.ts` | Turns FileVault nodes into pages, templates, XF, CF, models, policies, usage, unresolved references. |
| `src/audit/dialogAnalyzer.ts` | Dialog existence, field count, tab count, classic-dialog flag. |
| `src/scanner/dialogFields.ts` | Shared dialog document loading and field extraction (helper-field and hidden-field filters). |
| `src/audit/duplicateDetector.ts` | File hashing with normalisation, candidate pairing, similarity, duplicate matches. |
| `src/audit/modelIndex.ts` | Regex index of Sling Model classes and HTL `data-sly-use` classes from Java/HTL source. |
| `src/audit/jcrPaths.ts` | FileVault name decoding, resource type normalisation, multi-value parsing, base name and language helpers. |
| `src/audit/fileVaultSource.ts` | Reads zips, folders of zips, unzipped packages, nested zips and project `jcr_root` folders; size limits and warnings. |
| `src/audit/contentPackageParser.ts` | Thin wrapper over `analyzeContent` with every resource type treated as known (used by tests). |
| `src/audit/types.ts` | All audit data types. |
| `src/audit/auditJson.ts` | JSON-safe projection of `AuditResult`. |
| `src/scanner/platformAdapter.ts` | Candidate directories (component, model, usage roots) per platform. |
| `src/core/remediation.ts` | Not part of the audit (Cloud Doctor config/governance/README remediations). |
| `src/audit/excelReporter.ts` | Out of scope here (workbook rendering and UI labels). |
| `test/audit.test.ts` | Engine, classifier, duplicate and package-parser tests. |
| `test/audit-content.test.ts` | Page/template/XF/CF/usage/unresolved, dialog, model, overlay, duplicate and CLI tests. |
| `test/webview/auditBrowse.test.ts` | VS Code audit tab package browsing tests (not portable). |
| `test/helpers/fixture.ts` | Catalog fixtures used by the webview test. |

---

## Part 4: Generated runtime (micro-site)

The retired extension generated, into a customer's AEM project, one OSGi bundle slice (5 Java classes, plus a 6th only when site domains are configured), one page component, one clientlib, two OSGi configs, one Oak index and (optionally) a dispatcher filter file.
At runtime a servlet serves a JSON catalog (`<page>/_jcr_content.components.json`) that is assembled from a static snapshot JSON (written by a scheduled author-only job) overlaid with live in-memory usage and duplicate indexes plus DAM images; a vanilla-JS front end renders it.
Usage ("where used") is a nightly JCR-SQL2 crawl of `/content` run on BOTH tiers, kept in heap; duplicates are exact SHA-256 equality of a normalised serialisation of each component (no similarity threshold exists anywhere).
The generated code is Java 8 bytecode compatible and Gson 2.8.5 compatible (proved by tests compiling with `--release 8` against the AEM 6.5 uber-jar); the old design relies on live repository access at request time in several places that a Publish-safe snapshot design cannot keep (section 4.8).
Regeneration (file level) is transactional with orphan removal, but data-level freshness is weak: the snapshot is only rewritten by a scheduler job, is preserved on empty or failed scans, and is preferred over live data by the servlet (sections 4.4 and 4.8).

### 4.1 Overview

Source: `src/generators/*.ts` (file naming and variables only), `src/utils/aemPaths.ts#resolveAemPaths`, `src/core/generation.ts#buildGenerationPlan`, `test/generation.test.ts#transactional generation`.

#### Files generated into the project

Module names are `core` and `ui.apps` on Cloud Service; an AMS reactor may use `bundle` and `content` instead. `<pkg>` = `output.servletPackage` (default `com.<appId with "-" replaced by ".">.core.servlets`). `<app>` = `appId`. A default plan has 19 items (5 Java, 4 page-component files, 7 clientlib files, 2 OSGi configs, 1 Oak index); `SiteDomainService.java` plus two site-domain configs and the dispatcher file are added only conditionally.

| Path (relative to project root) | Condition | Role |
|---|---|---|
| `core/src/main/java/<pkg as dirs>/ComponentLibraryServlet.java` | always | HTTP JSON API plus cache plus change listener; also a Sling `ResourceChangeListener` |
| `core/.../CatalogGeneratorService.java` | always | Scheduled job: scans `/apps` components, writes the static catalog snapshot JSON |
| `core/.../ComponentUsageService.java` | always | Scheduled job: crawls `/content`, builds in-memory "where used" index |
| `core/.../ComponentDuplicateService.java` | always | Scheduled job: fingerprints all library components, builds in-memory duplicates index |
| `core/.../ComponentFingerprint.java` | always | Package-private helper: SHA-256 fingerprint of one component |
| `core/.../SiteDomainService.java` | `taxonomy.siteDomains` has at least one category | Maps a `/content/<root>` path to a public absolute URL; makes `ComponentUsageService` wire a mandatory `@Reference` to it |
| `ui.apps/src/main/content/jcr_root/apps/<app>/components/page/componentlibrary/.content.xml` | always | Page component `cq:Component`, `componentGroup=".hidden"`, super type `core/wcm/components/page/v3/page` |
| `.../componentlibrary/body.html` | always | HTL body: hero, toolbar, modals, empty `#pcl-main` that the script fills |
| `.../componentlibrary/customheaderlibs.html` | always | Includes the clientlib CSS (`clientLib.css @ categories='<app>.componentlibrary'`) |
| `.../componentlibrary/customfooterlibs.html` | always | Includes the clientlib JS (`clientLib.js @ categories='<app>.componentlibrary'`) |
| `ui.apps/.../apps/<app>/clientlibs/clientlib-componentlibrary/.content.xml` | always | `cq:ClientLibraryFolder`, `allowProxy="{Boolean}true"`, `categories="[<app>.componentlibrary]"` |
| `.../clientlib-componentlibrary/js.txt` | always | `#base=js` then `scripts.js` |
| `.../clientlib-componentlibrary/css.txt` | always | `#base=css` then `styles.css` |
| `.../clientlib-componentlibrary/js/.content.xml`, `css/.content.xml` | always | `nt:folder` definitions |
| `.../clientlib-componentlibrary/js/scripts.js`, `css/styles.css` | always | The front end |
| `ui.config/src/main/content/jcr_root/apps/<app>/osgiconfig/config/org.apache.sling.serviceusermapping.impl.ServiceUserMapperImpl.amended~<app>-componentlibrary.cfg.json` | always | Service-user mapping (all run modes) |
| `.../osgiconfig/config/org.apache.sling.jcr.repoinit.RepositoryInitializer~<app>-componentlibrary.cfg.json` | always | RepoInit: service user, ACL, folders, template, catalog page |
| `.../osgiconfig/config.prod/<pkg>.SiteDomainService.cfg.json` and `.../config.stage/<pkg>.SiteDomainService.cfg.json` | `taxonomy.siteDomains` non-empty | Per-environment domain mapping |
| `ui.apps/src/main/content/jcr_root/_oak_index/<usageIndexName>/.content.xml` | always | Lucene index on `sling:resourceType` (FileVault maps `oak:index` to `_oak_index`) |
| `component-catalog-dispatcher-filters.any` (project root, loose file) | `catalog.serveOnPublish` is true | Dispatcher allow rules; NOT deployed by the project |

Side effects of generation outside the generated files (file `src/core/filterCoverage.ts`, `src/core/oakIndexPackaging.ts`): adds `<filter root>` entries to `ui.apps` filter.xml for `/apps/<app>/components`, `/apps/<app>/clientlibs` and exactly `/oak:index/<usageIndexName>`, to `ui.config` filter.xml for `/apps/<app>/osgiconfig`; patches `ui.apps/pom.xml` and `ui.apps.structure/pom.xml` (filevault-package-maven-plugin: `allowIndexDefinitions=true`, `noIntermediateSaves=true`, `jackrabbit-packagetype` `immutableRootNodeNames` = `apps,libs,oak:index`; structure package filter root `/oak:index`). All best-effort and additive.

#### How the pieces fit together

```
  /apps/<app>/components/**   (library components: cq:Component, dialogs, README.md, HTL, clientlibs)
  /apps/*/components/**       (site proxies: only sling:resourceSuperType is read, by the usage job)
         |                                                    /content/**  (site pages; /content/dam excluded)
         | read by service user                                      | JCR-SQL2 on sling:resourceType (Oak lucene index)
         v                                                           v
 +--------------------------+   +--------------------------------------------+
 | CatalogGeneratorService  |   | ComponentUsageService  (both tiers)        |
 | author only, Runnable    |   | volatile Map<componentName, [{path,title,  |
 | +10 min after activate,  |   |   url?}]> + builtAt; +60 s after activate, |
 | cron 0 30 2 * * ?        |   |   cron 0 0 2 * * ?; retries 2 min x5       |
 +-----------+--------------+   +----------------------+---------------------+
             | writes JSON snapshot                     | pagesFor(), hasUsageData(), builtAt()
             v                                          |   +--------------------------------------+
  /content/dam/<app>/catalog/components-catalog.json    |   | ComponentDuplicateService (author)   |
  (nt:file; fallback property catalogJson on            |   | volatile Map<name,[{name,title,      |
   /content/<app>/catalog-data)                         |   |  category,path}]> + builtAt;         |
             | read (service user, else requester)      |   | +10 min, cron 0 15 3 * * ?, retry    |
             v                                          |   | 5 min x3; uses ComponentFingerprint  |
 +-------------------------------------------------------v-+ +-------------------+------------------+
 | ComponentLibraryServlet                                   <-------------------+ duplicatesFor(), builtAt()
 |  1 cached CatalogData (TTL cacheSeconds; dropped on usage/duplicate builtAt change and on resource events)
 |  overlay per build: usages, duplicates, DAM thumbnail/layouts, recomputed quality
 |  GET <page>/_jcr_content.components.json  [?offset&limit&sort | ?component=<name> | ?readme=<name>]
 +-------------------------------------------------------------+
             ^  fetch() same origin
             |
  page /content/<app>/component-library  (cq:Page created by RepoInit; jcr:content sling:resourceType = <app>/components/page/componentlibrary)
    page component: body.html + customheaderlibs/customfooterlibs
    clientlib <app>.componentlibrary: scripts.js (render, search, filters) + styles.css
    served at /etc.clientlibs/<app>/clientlibs/clientlib-componentlibrary.[min.]css|js
  DAM images (author-managed): /content/dam/<app>/catalog/<component-relative-path>/{thumbnail.*, desktop*.png, mobile*.png, ...}
```

#### Template variables and defaults that shape runtime behaviour

Source: `src/config/defaults.ts#getDefaults`, `src/config/loader.ts#validateConfig`, `src/generators/servletGenerator.ts#planServlet`.

| Config key | Default | Where it lands | Validation |
|---|---|---|---|
| `appId` | project specific | paths, resource types, localStorage key | n/a |
| `components.root` | `/apps/<app>/components` | `COMPONENTS_ROOT` in all 4 services, listener path | n/a |
| `output.assetRoot` | `/content/dam/<app>/catalog` | `ASSET_ROOT`, snapshot file location, ACL, dispatcher rule, listener path | n/a |
| `output.contentPath` | `/content/<app>/component-library` | catalog page, dispatcher rules | n/a |
| `output.pageResourceType` | `<app>/components/page/componentlibrary` | servlet resource type, page `sling:resourceType` | n/a |
| `output.pageSuperType` | `core/wcm/components/page/v3/page` | page component `sling:resourceSuperType` | n/a |
| `output.pageTitle` | `Component Catalog` | page component `jcr:title`, catalog page `jcr:title` | n/a |
| `output.clientlibCategory` | `<app>.componentlibrary` | clientlib category | n/a |
| `components.groups.exclude` | `[".hidden"]` | `EXCLUDED_GROUPS` (exact match on `componentGroup`) | n/a |
| `components.exclude.leafNames` | `container, responsivegrid, parsys, page, xfpage, structure, root` | `EXCLUDED_LEAF_NAMES` (compared with `name.toLowerCase()`) | n/a |
| `components.exclude.superTypeTokens` | `wcm/components/container`, `wcm/foundation/components/parsys`, `wcm/foundation/components/responsivegrid`, `wcm/components/page`, `wcm/foundation/components/page` | `EXCLUDED_SUPER_TOKENS` (substring of lower-cased super type; tokens are NOT lower-cased) | n/a |
| `components.thumbnails.fileNames` | `thumbnail.png, thumbnail.svg, thumbnail.jpg` | `THUMBNAIL_NAMES` | n/a |
| `components.layouts.folderName` / `.exclude` | `layouts` / `["thumbnail.*"]` | `LAYOUT_FOLDER`, `LAYOUT_EXCLUDES` (glob `*` only, case-insensitive) | n/a |
| `governance.ownerProperty/statusProperty/versionProperty/tagsProperty` | `catalogOwner`, `catalogStatus`, `catalogVersion`, `catalogTags` | read from the component node | n/a |
| `taxonomy.subCategoryProperty` | `catalogSubCategory` | read from the component node | n/a |
| `taxonomy.categoryLabels` | `{}` | `CATEGORY_LABELS` (key = first path segment under components root) | n/a |
| `catalog.cacheSeconds` | `60` | `CACHE_MILLIS`, `Cache-Control max-age` | integer 0..3600 |
| `catalog.pageSize` | `250` | servlet default `limit`; also baked into `scripts.js` as `limit=<pageSize>` | integer 25..1000 |
| `catalog.usageCron` | `0 0 2 * * ?` | `scheduler.expression` of usage service | chars `-0-9*?/,` and whitespace only |
| `catalog.generatorCron` | `0 30 2 * * ?` | `scheduler.expression` of generator | same |
| `catalog.requirePublishedUsage` | `false` | `REQUIRE_PUBLISHED_USAGE` | boolean |
| `catalog.serveOnPublish` | `false` | `SERVE_ON_PUBLISH`; also controls generation of the dispatcher file | boolean |
| `catalog.usageIndexName` | `<prefix>.componentUsage-custom-2`; prefix = first 3 alphanumerics of the first `-` segment of appId, lower-cased (e.g. `sam` for `sample-site`), padded to 2 | Oak index node name | regex `^[a-z0-9]{2,5}\.[A-Za-z0-9-]+-custom-\d+$` |
| `serviceUser.name` / `.subServiceName` / `.bundleSymbolicName` | `<app>-componentlibrary-service` / `component-library` / `<app>.core` | RepoInit, mapping, `SUBSERVICE_NAME` | n/a |
| `features.*` | `search, groupFilters, lightbox, codeSnippets, readme, dependencyGraph, accessibility = true`; `darkMode = false`; `qualityScore = false` | see 4.6: only `qualityScore`, `readme`, `lightbox`, `codeSnippets` change generated output | n/a |

### 4.2 Java classes

Common to all four services: Java 8 syntax, SLF4J logging, resolver obtained with `resolverFactory.getServiceResourceResolver(Collections.singletonMap(ResourceResolverFactory.SUBSERVICE, "component-library"))` inside try-with-resources, run mode from `SlingSettingsService.getRunModes()`. Eligibility of a component for the catalog and for duplicate detection is identical and is defined once here:

- node `jcr:primaryType` equals `cq:Component`;
- property `componentGroup` is non-null and not in `EXCLUDED_GROUPS` (exact string match);
- not "structural": leaf node name lower-cased is in `EXCLUDED_LEAF_NAMES`, or lower-cased `sling:resourceSuperType` contains any `EXCLUDED_SUPER_TOKENS` entry.

Component identity everywhere is the path relative to the components root (for example `content/hero`), called `name`. `resourceType` = absolute path with a leading `/apps/` removed.

#### 4.2.1 `CatalogGeneratorService`

Source: `src/templates/CatalogGeneratorService.java.hbs`.

- Responsibility: build the static catalog snapshot (everything `/apps` defines) and persist it so the servlet need not read `/apps` per request.
- Public/visible API: `public void run()` (Runnable), `protected void activate()` (`@Activate`). No other public method.
- OSGi registration (verbatim):
  ```java
  @Component(
          service = { CatalogGeneratorService.class, Runnable.class },
          immediate = true,
          property = {
                  "scheduler.expression=0 30 2 * * ?",
                  "scheduler.concurrent:Boolean=false",
                  "scheduler.runOn=SINGLE"
          }
  )
  ```
  (cron value is `catalog.generatorCron`). `@Reference`: `ResourceResolverFactory`, `SlingSettingsService`, `org.apache.sling.commons.scheduler.Scheduler`. No config metatype.
- Service user: sub-service `component-library` (default), user `<app>-componentlibrary-service`.
- Scheduling: `activate()` schedules one one-shot job `scheduler.AT(now + 10 min)` named `catalog-generator-startup`, `canRunConcurrently(false)` (constant `STARTUP_DELAY_MS = 10L * 60L * 1000L`); never builds on the activation thread. Plus the cron job. No retry logic (a failed run waits for the next cron).
- Gate: `run()` returns immediately (INFO "Not an author instance; skipping quietly") unless run modes contain `author`.
- JCR reads (all through the service resolver):
  - `COMPONENTS_ROOT` resource; `root.listChildren().hasNext()` (if root is missing or has no visible children the run is skipped with WARN and nothing is written; the code names a "principal-based ACL cascade issue" as the reason for the children check).
  - Full recursion: `collectComponents` calls `listChildren()` on EVERY descendant of the root (dialog nodes, HTL files, clientlib folders included), reading `getValueMap()` of each; a node is a component when `jcr:primaryType == "cq:Component"`.
  - Per component properties: `componentGroup`, `sling:resourceSuperType`, `jcr:title` (default node name), `jcr:description`, `cq:isContainer`, `jcr:created`, `jcr:lastModified` (fallback `cq:lastModified`, fallback `jcr:created`), `<ownerProperty>`, `<statusProperty>`, `<versionProperty>`, `<subCategoryProperty>`, `<tagsProperty>` (String[] or single String).
  - Per component child existence checks: `_cq_dialog` or `cq:dialog`; `_cq_editConfig` or `cq:editConfig`; `_cq_design_dialog` or `cq:design_dialog`; `README.md` (existence only, content not read). The `_cq_*` names are the FileVault/filesystem spelling; the real JCR names carry the `cq:` prefix, and the code accepts both.
  - Dialog resolution `findDialog(component, depth)`: own dialog, else follow `sling:resourceSuperType` up to 6 hops: absolute (`/...`) super type resolved as is, otherwise `/apps/<superType>` then `/libs/<superType>`.
  - Dialog field extraction `collectDialogFields`: depth-first over the entire dialog subtree (no depth or count cap). A node yields a field when its `name` property starts with `./`, does not match the regex `.*@(Delete|TypeHint|DefaultValue|ValueFrom|MoveFrom|CopyFrom|IgnoreBlanks)$`, is not a hidden system field (`sling:resourceType` ends with `/hidden` and name starts with `./sling:` or `./jcr:`), and its name has not been seen (dedupe by name, first wins). Field = `{name, label, resourceType, required}`; `label` = `fieldLabel`, else `jcr:title`, else name without `./`.
- JCR queries: none. Traversal only (the recursion above plus the dialog walk). Scale: bounded by the size of the component code tree; no limit logic. No Oak 100,000 read exposure beyond that of a very large `/apps` tree (each `listChildren` is a child-node read, not a query).
- Output processing: components sorted by `title` case-insensitively; `groups` = TreeMap (case-insensitive) group to count; `categories` = TreeMap (case-insensitive) category to count; average quality = `Math.round(totalScore / count)`.
- Quality score (snapshot): dialog (own or inherited) +25 else missing `"author dialog"`; README +20 else `"README documentation"`; `"thumbnail"` is ALWAYS added to `qualityMissing` and gives no points; owner +15 else `"owner"`; status +15 else `"lifecycle status"`; version +10 else `"version"`. Grade: `>=90 A`, `>=80 B`, `>=70 C`, `>=60 D`, else `F`. The servlet recomputes this (thumbnail +15 when a DAM image exists); see 4.2.2.
- Persistence: `writeJsonToDam` first, `writeJsonToContent` only if that returns false. Details and exact JCR shapes in 4.4.
- "Nothing to write" rules: if the scan yields 0 components, nothing is written ("skipping DAM write to preserve existing data").
- Error handling: `LoginException` and any `Exception` are caught and logged at WARN/INFO ("existing DAM JSON stays untouched"); a test asserts the class contains no `LOG.error` (fail-silent by design, to avoid false alerts on ACL problems). A failed save triggers `session.refresh(false)` when there are pending changes.
- Thread-safety: single-threaded job, `canRunConcurrently(false)`; a shared `SimpleDateFormat` is guarded with `synchronized`. No shared mutable state.

#### 4.2.2 `ComponentLibraryServlet`

Source: `src/templates/ComponentLibraryServlet.java.hbs`.

- Responsibility: the HTTP API, the catalog cache, the live overlay (usage, duplicates, DAM images, quality) over the static snapshot, per-requester filtering of usage pages, README serving, cache invalidation listener.
- Class: `final class ComponentLibraryServlet extends SlingSafeMethodsServlet implements ResourceChangeListener, ExternalResourceChangeListener`. Methods: `protected void doGet(SlingHttpServletRequest, SlingHttpServletResponse)`, `public void onChange(List<ResourceChange>)`.
- OSGi registration (verbatim):
  ```java
  @Component(
          service = { Servlet.class, ResourceChangeListener.class, ExternalResourceChangeListener.class },
          property = {
                  ResourceChangeListener.PATHS + "=/apps/<app>/components",
                  ResourceChangeListener.PATHS + "=/content/dam/<app>/catalog"
          }
  )
  @SlingServletResourceTypes(
          resourceTypes = "<app>/components/page/componentlibrary",
          selectors = "components",
          extensions = "json",
          methods = "GET"
  )
  ```
  (the two paths are `components.root` and `output.assetRoot`; resource type is `output.pageResourceType`). `@Reference`: `ResourceResolverFactory`, `SlingSettingsService`, `ComponentUsageService`, `ComponentDuplicateService` (all mandatory static, so the servlet is not active until both services are). No `resource.change.types` property is set: unclear which change types the Sling default delivers (not stated in code).
- Service user: sub-service `component-library`. Used for: static catalog load, live `/apps` scan, DAM folder reads, README read. The requester's own resolver (`request.getResourceResolver()`) is used only for (a) fallbacks when the service user cannot see data, (b) `visibleUsages`.
- Constants (verbatim names): `DEFAULT_PAGE_SIZE = <pageSize>`, `MAX_PAGE_SIZE = 1000`, `FAILURE_BACKOFF_MS = 30L * 1000L`, `MAX_README_BYTES = 256 * 1024`, `MAX_VISIBLE_USAGES = 1000`, `MAX_SUPER_TYPE_DEPTH = 6`, `CACHE_MILLIS = <cacheSeconds>L * 1000L`, `REQUIRE_PUBLISHED_USAGE`, `SERVE_ON_PUBLISH`.
- Run-mode gate (`isEnabledRunMode`): enabled when run modes contain `author`; on `publish` only when `SERVE_ON_PUBLISH`. Otherwise `response.sendError(404)` after the headers are set. The JSON field `author` is `runModes.contains("author")`.
- Catalog resolution `buildCatalog(requestResolver)` (one `getServiceResourceResolver` per build):
  1. `loadStaticCatalog(serviceResolver)`: DAM JSON, then `/content` fallback JSON (4.4).
  2. If none and a request resolver exists: `loadStaticCatalog(requestResolver)`; a hit is marked `userScoped`.
  3. If a static catalog exists: `overlayLiveData(...)` (below) and return.
  4. Else live scan of `/apps`: service user `getResource(COMPONENTS_ROOT)`; if the root is null or `listChildren()` is empty and a request resolver exists, switch to the requester's resolver (WARN: "The catalog service user cannot read ... building a per-user catalog ...") and mark `userScoped = true`; if the root is still null throw `IllegalStateException("Configured component root does not exist: <root>")`.
  5. Live scan: same full recursion and per-component reads as the generator, plus: `thumbnailPath`/`layouts` from the DAM folder first, and ONLY on author and only if the DAM has none, fall back to files shipped under the component in `/apps` (`findThumbnail`: `THUMBNAIL_NAMES` children, then images in the `layouts` folder that match the exclusion globs; `findLayouts`: images in the `layouts` folder not matching the exclusion globs); `usageService.pagesFor(relativeName)`; the `REQUIRE_PUBLISHED_USAGE` filter; `duplicateService.duplicatesFor`. Live sort order: usage desc, then title.
- `overlayLiveData(base, damResolver, userScoped)`: for each snapshot component, `usages = usageService.pagesFor(name)`; if `REQUIRE_PUBLISHED_USAGE && usages.isEmpty() && usageService.hasUsageData()` the component is dropped (fail-open: an empty index never hides everything); sets `usageCount = usages.size()`, replaces `usages` (only when non-empty), replaces `duplicates` (only when non-empty); looks up DAM folder `ASSET_ROOT + "/" + name` for `thumbnailPath` and `layouts`; converts `createdAt`/`updatedAt` back to `long` (Gson parses numbers as Double); recomputes `qualityScore`, `qualityGrade`, `qualityMissing` using the snapshot's `hasDialog`, presence of `readmePath`, DAM thumbnail presence, `owner`, `status`, `version`; recomputes `groups`, `categories`, average from the surviving components; keeps snapshot `generatedAt`. The overlay does NOT re-apply the exclusion constants, category labels or governance property names: those were baked into the snapshot when it was written. The overlay does NOT look at `/apps`-shipped thumbnails or layouts.
- DAM image rules: `isImage(name)` = regex `(?i).+\.(svg|png|jpe?g|webp)$`. `damThumbnail(folder)`: iterate children; first child whose name equals (case-insensitive) any `THUMBNAIL_NAMES` entry wins; else the first image child; returns its JCR path. `damImages(folder)`: every image child that is not a thumbnail name: `{name, path, type?}`, `type` = `desktop` when the base name is `desktop` or starts with `desktop-` or `desktop_`, `mobile` likewise, else omitted; sorted desktop first, then mobile, then others, ties by name case-insensitive. Folder children are listed with `getChildren()`; no limit.
- JCR queries: none. Tree reads: full `/apps` component recursion (live scan only), DAM folder child listing per component per build, README stream read, `requester.getResource(path)` per usage page in `visibleUsages` (loop stops when 1000 visible pages are collected; for a restricted user it can walk the whole list).
- Cache (`getCatalog`): one global `volatile CacheEntry cache` (not per user). Fresh while `now - createdAt <= CACHE_MILLIS` AND `entry.usageBuiltAt == usageService.builtAt()` AND `entry.duplicatesBuiltAt == duplicateService.builtAt()`. Double-checked locking with `synchronized (this)`. A catalog marked `userScoped` is never stored. Invalidation: `onChange` (any change or external change under the component root or asset root) sets `cache = null; lastFailure = null`.
- Failure back-off: after a failed rebuild (`LoginException` or `RuntimeException`) `lastFailure`/`lastFailureAt` are set; within `FAILURE_BACKOFF_MS` (30 s) the previous cache entry is served if one exists, else the failure is rethrown without touching the repository. A failed rebuild with an existing (even stale) entry serves that entry and logs WARN.
- Cache entry records `usageService.builtAt()` and `duplicateService.builtAt()` at the moment it is stored, not at the moment the build started.
- Thread-safety: volatile fields plus synchronized rebuild; cached maps are shared read-only (the code copies component maps before removing `usages`); `GSON` is a static shared instance.
- Error handling: `LoginException` to 503 `{"error":"Component catalog is unavailable."}`; `RuntimeException` to 500 `{"error":"Component catalog could not be generated."}`; details in 4.3.
- Gson usage: `new Gson()` default (HTML-escaping on, nulls omitted), `new JsonParser().parse(...)` (instance API for Gson 2.8.5), payloads built from `LinkedHashMap`/`ArrayList` (comment: older Gson cannot reflect into JDK `Collections.singletonMap` on Java 16+).

#### 4.2.3 `ComponentUsageService`

Source: `src/templates/ComponentUsageService.java.hbs`. Algorithm in 4.5.

- Responsibility: nightly crawl of `/content` producing an in-memory index componentName to list of published pages using it.
- Public API: `List<Map<String,String>> pagesFor(String componentName)` (empty list if none), `int countFor(String)`, `long builtAt()` (epoch millis, `0` before the first successful build), `boolean hasUsageData()` (`!usageByComponent.isEmpty()`), `void run()`; `protected void activate()`.
- OSGi registration (verbatim):
  ```java
  @Component(
          service = { ComponentUsageService.class, Runnable.class },
          immediate = true,
          property = {
                  "scheduler.expression=0 0 2 * * ?",
                  "scheduler.concurrent:Boolean=false",
                  "scheduler.runOn=SINGLE"
          }
  )
  ```
  `@Reference`: `ResourceResolverFactory`, `SlingSettingsService`, `Scheduler`, and (only when site domains are configured) `SiteDomainService`.
- Service user: sub-service `component-library`.
- Constants: `QUERY_BATCH_SIZE = 40`, `MAX_SUPER_TYPE_DEPTH = 6`, `FIRST_BUILD_DELAY_MS = 60L * 1000L`, `RETRY_DELAY_MS = 2L * 60L * 1000L`, `MAX_BUILD_ATTEMPTS = 5`, `CATALOG_CONTENT_ROOT = "/content/<app>"`.
- Runs on BOTH tiers (no run-mode guard in scheduling; the OSGi configs are in the all-run-modes `config` folder).
- Lifecycle: `activate()` only schedules `scheduler.AT(now + 60 s)` named `component-usage-startup`, never builds. `run()`: `rebuild()` true then `failedAttempts = 0`; false then `failedAttempts++`, if `< 5` schedule `component-usage-retry-<n>` at +2 min, else log ERROR "usage data stays empty until the next scheduled run". Verified by the harness: first failure schedules `component-usage-retry-1`.
- State: `volatile Map<String, List<Map<String,String>>> usageByComponent` (built fully in a local map, then swapped; the previous index stays visible during a build and after a failed build), `volatile long builtAt` (written after the map), `AtomicInteger failedAttempts`.
- JCR reads: see 4.5 (component names under `COMPONENTS_ROOT` by full recursion; super-type map from `/apps/*/components/**` by full recursion; query hits; per hit the resource's `sling:resourceType`, parent chain up to a `cq:Page`, the page's `jcr:content` child, `ReplicationStatus` adaptation or `cq:lastReplicationAction`, `jcr:title`).
- Queries: one JCR-SQL2 statement per batch of 40 resource types (4.5 has the statement text verbatim).
- Error handling: `LoginException` logs ERROR; `RuntimeException` logs ERROR "If the cause is a query that read too many nodes, confirm the generated Oak index is deployed and finished reindexing"; both return false (retry path). Empty component-name set also returns false (WARN "the service user may lack jcr:read on /apps").
- Thread-safety: immutable-after-publish maps, volatile swap; `scheduler.concurrent:Boolean=false` and `canRunConcurrently(false)`.

#### 4.2.4 `ComponentDuplicateService`

Source: `src/templates/ComponentDuplicateService.java.hbs`.

- Responsibility: group structurally identical library components.
- Public API: `List<Map<String,String>> duplicatesFor(String componentName)`, `long builtAt()`, `void run()`; `protected void activate()`.
- OSGi registration (verbatim; the cron is hard-coded, not configurable):
  ```java
  @Component(
          service = { ComponentDuplicateService.class, Runnable.class },
          immediate = true,
          property = {
                  "scheduler.expression=0 15 3 * * ?",
                  "scheduler.concurrent:Boolean=false",
                  "scheduler.runOn=SINGLE"
          }
  )
  ```
  `@Reference`: `ResourceResolverFactory`, `SlingSettingsService`, `Scheduler`.
- Service user: sub-service `component-library`.
- Author only: `activate()` does not schedule on non-author; `run()` returns early on non-author. On author `activate()` schedules `scheduler.AT(now + 10 min)` named `component-duplicate-detector-startup` (`STARTUP_DELAY_MS = 10L * 60L * 1000L`).
- Retries: `RETRY_DELAY_MS = 5L * 60L * 1000L`, `MAX_ATTEMPTS = 3`. `retryLater()` increments `emptyAttempts`; at 3 it logs "Giving up" and stops (so at most 1 initial run plus 2 retries), else schedules `component-duplicate-detector-retry-<n>`. Triggered by: root not visible, `LoginException`, `RuntimeException`. Success resets the counter to 0.
- Algorithm: recursion over `COMPONENTS_ROOT` via `listChildren()`; eligible components (see section intro) are fingerprinted (4.5); `HashMap<fingerprint, List<[name,title,category,path]>>`; every group with size >= 2 yields, for each member, the list of the OTHER members as `{name, title, category, path}`. Singletons get no entry. `category` is computed with the same label rule as the catalog.
- Ignored-property set includes the five configured governance/curation property names (`ownerProperty`, `statusProperty`, `versionProperty`, `tagsProperty`, `subCategoryProperty`).
- State: `volatile Map<String,List<Map<String,String>>> duplicatesByComponent`, `volatile long builtAt`; swapped as a whole after a successful scan (previous result stays on failure).
- JCR queries: none (tree traversal only). Reads are heavy relative to the other jobs: for each eligible component its property map, the full dialog, edit-config and template subtrees, and the text of every `.html/.less/.css/.js/.txt` file below it.
- Error handling: never throws from `run()`; logs at WARN/ERROR then `retryLater()`.

#### 4.2.5 `ComponentFingerprint`

Source: `src/templates/ComponentFingerprint.java.hbs`. Full algorithm in 4.5.

- `final class` (package-private), private constructor, one entry point `static String compute(Resource component, Set<String> curationProperties)` returning a 64-char lower-case hex SHA-256 string, or `"unfingerprinted:" + component.getPath()` if any `RuntimeException` occurs (guarantees a failed component never collides). No OSGi, no state, stateless and thread-safe. Reads the resource tree and file streams it is given; opens no resolver.

#### 4.2.6 `SiteDomainService`

Source: `src/templates/SiteDomainService.java.hbs`, `src/templates/siteDomainService.cfg.json.hbs`, `src/generators/siteDomainServiceGenerator.ts`, `src/generators/osgiConfigGenerator.ts#planSiteDomainOsgiConfigs`.

- Generated only when `taxonomy.siteDomains` contains at least one entry with a non-empty `category`.
- Responsibility: turn `/content/<root>/...` into `<domain><publicPath>.html`.
- OSGi: `@Component(service = SiteDomainService.class)` with `@Designate(ocd = SiteDomainService.Config.class)`; no `configurationPolicy`, so it activates with annotation defaults when no config exists. Single config attribute (verbatim):
  ```java
  @AttributeDefinition(name = "Site domains", description = "One entry per site, formatted <contentRootSegment>=<https://domain>[=<pathToStrip>], ...")
  String[] siteDomains() default { "<category>=" , ... };
  ```
  OCD name: `<app> - Site Domain Mapping`. Defaults are always blank placeholders `"<category>="`; real values live only in `config.stage` and `config.prod`.
- Config file name and shape: `<pkg>.SiteDomainService.cfg.json` in `config.prod` and `config.stage` (not `config.author`, not `config`), content:
  ```json
  {
      "siteDomains": [
          "<category>=<domain>=<shortenPath>"
      ]
  }
  ```
  `<domain>` is the `prodDomain` or `stageDomain` of the entry (empty string when unset); `<shortenPath>` is the same for both environments.
- `@Activate @Modified protected void activate(Config)`: parses each entry: split at first `=` into root and remainder; blank root skipped; remainder split at the next `=` into domain and optional shorten path; blank domain skipped; trailing `/` on the domain removed. Two `volatile Map<String,String>` (`domainsByRoot`, `shortenPathByRoot`) are replaced atomically. Logs `Site domain mapping loaded: {} configured root(s) of {} entries ({} with a path to strip)`.
- `public String resolveUrl(String contentPath)`: returns null unless the path starts with `/content/`; root = first segment after `/content/`; null when the root has no domain; if a shorten path is configured and the path starts with it, that prefix is removed (empty result becomes `/`); returns `domain + publicPath + ".html"`. Callers (only `ComponentUsageService.pageInfo`) add `url` only when non-null.
- No JCR access, no service user.

### 4.3 The servlet API

Source: `src/templates/ComponentLibraryServlet.java.hbs#doGet`, `#writeComponent`, `#writeReadme`, `#writeJson`, `#writeError`, `#secureHeaders`; `src/templates/scripts.js.hbs#getEndpoint`; `src/templates/dispatcherFilters.any.hbs`; `test/java-harness/src/test/java/com/example/core/servlets/GeneratedRuntimeTest.java`.

#### Routing

- Resource type: `output.pageResourceType` (default `<app>/components/page/componentlibrary`), selector `components`, extension `json`, method `GET` only (`SlingSafeMethodsServlet`).
- URL actually used by the front end: `<pagePath>/_jcr_content.components.json`, for example `/content/<app>/component-library/_jcr_content.components.json`. It matches because RepoInit sets `sling:resourceType` of the catalog page's `jcr:content` to the page component. A request on the page node itself (`<pagePath>.components.json`) does not resolve to this servlet; the comment at the top of `body.html` that says `<pagePath>.components.json` is inaccurate.
- Dispatcher rule for it (publish only, `serveOnPublish`): path `<contentPath>/_jcr_content`, selector `components`, extension `json`.

#### Parameters

| Parameter | Meaning | Rules |
|---|---|---|
| `offset` | zero-based start index | integer, clamped to `0..Integer.MAX_VALUE`, invalid or missing gives `0`; effective value is `min(offset, total)` |
| `limit` | page size | integer, clamped to `1..1000`; invalid or missing gives `catalog.pageSize` (default 250) |
| `sort` | server page ordering | `usage` (usageCount desc, then title case-insensitive) else anything including empty gives `updated` (updatedAt desc, then title). The UI's `name` sort exists only in the browser |
| `component` | detail for one component | exact `name`; takes precedence over `readme`; 404 if unknown |
| `readme` | README text for one component | exact catalogued `name` only; 404 if unknown (a path like `../../etc/passwd` is rejected because it is not a catalogued name) |

#### Authentication and authorisation

- The servlet performs no explicit authentication or privilege check. Access = whoever Sling lets resolve the catalog page's `jcr:content` (author login, or the dispatcher and CDN rules on publish). Everything in the response except `usages` is read with the service user, so any requester who can open the page receives the whole catalog metadata.
- Only one per-user rule: `?component=` returns `usages` filtered to pages for which `request.getResourceResolver().getResource(path) != null`, capped at 1000. Listing `usageCount`, `usageBuiltAt` and the `duplicates` paths are not filtered.
- The dispatcher file states that access control on publish is the customer's responsibility (dedicated sub-domain plus basic auth at CDN or edge).

#### Status codes

| Status | When | Body |
|---|---|---|
| 200 | success | JSON |
| 304 | `If-None-Match` equals the computed ETag | empty |
| 404 | run mode not enabled (`sendError`, container error page) | not JSON |
| 404 | unknown `component` | `{"error":"Component not found."}` |
| 404 | unknown `readme` name | `{"error":"Component not found."}` |
| 404 | README file missing or unreadable | `{"error":"No README for this component."}` |
| 503 | `LoginException` obtaining the service resolver (including during back-off) | `{"error":"Component catalog is unavailable."}` |
| 500 | `RuntimeException` building the catalog | `{"error":"Component catalog could not be generated."}` |

#### Response headers (set on every response, errors included, before the status is decided)

```
Content-Type: application/json
(character encoding UTF-8)
Cache-Control: private, max-age=<catalog.cacheSeconds>      (default 60)
Vary: Cookie
X-Content-Type-Options: nosniff
ETag: "<Integer.toHexString(body.hashCode())>-<body.length()>"   (only on 200/304 bodies written by writeJson)
```

`304` is returned when `If-None-Match` equals the ETag exactly (no weak-validator handling). Because `Cache-Control` is set before the outcome is known, 404/500/503 responses also carry `private, max-age=<n>`.

#### Response JSON: listing (`GET ...components.json[?offset=&limit=&sort=]`)

```json
{
  "total": 0,
  "groups": { "<componentGroup>": 0 },
  "categories": { "<category label>": 0 },
  "components": [ { "<component object, see below>": "..." } ],
  "offset": 0,
  "limit": 250,
  "hasMore": false,
  "averageQualityScore": 0,
  "usageBuiltAt": 0,
  "duplicatesBuiltAt": 0,
  "generatedAt": 0,
  "author": true
}
```

- `total`: size of the full filtered list. `groups`/`categories`: counts over the full list, keys sorted case-insensitively. `components`: the requested slice. `offset`: effective offset. `limit`: effective limit. `hasMore`: `to < total`. `averageQualityScore`: int (0..100). `usageBuiltAt`/`duplicatesBuiltAt`: epoch millis of the in-memory indexes, `0` if never built. `generatedAt`: epoch millis the static snapshot was written; `0` when the catalog was built live from `/apps`. `author`: run mode is author.
- The listing strips `usages` from every component.

Component object (all fields; key order is not significant):

```json
{
  "name": "content/hero",
  "title": "Hero",
  "description": "",
  "group": "Sample Site - Content",
  "category": "Content",
  "categoryKey": "content",
  "subCategory": "Sample Site - Content",
  "resourceType": "sample-site/components/content/hero",
  "superType": "",
  "isContainer": false,
  "path": "/apps/sample-site/components/content/hero",
  "hasDialog": true,
  "dialogInherited": false,
  "hasEditConfig": false,
  "hasDesignDialog": false,
  "dialogFields": [ { "name": "./title", "label": "Title", "resourceType": "granite/ui/components/coral/foundation/form/textfield", "required": false } ],
  "owner": "",
  "status": "",
  "version": "",
  "usageCount": 0,
  "usages": [ { "path": "/content/x/en", "title": "Home", "url": "https://www.example.com/en.html" } ],
  "duplicates": [ { "name": "brand/hero", "title": "Hero", "category": "Brand", "path": "/apps/brand/components/hero" } ],
  "createdAt": 0,
  "updatedAt": 0,
  "tags": [],
  "qualityScore": 0,
  "qualityGrade": "F",
  "qualityMissing": [ "author dialog", "README documentation", "thumbnail", "owner", "lifecycle status", "version" ],
  "readmePath": "/apps/sample-site/components/content/hero/README.md",
  "thumbnailPath": "/content/dam/sample-site/catalog/content/hero/thumbnail.png",
  "layouts": [ { "name": "desktop.png", "path": "/content/dam/sample-site/catalog/content/hero/desktop.png", "type": "desktop" } ]
}
```

Field semantics and presence:

| Field | Source and rule | Presence |
|---|---|---|
| `name` | path under components root | always |
| `title` | `jcr:title`, else node name | always |
| `description` | `jcr:description`, else `""` | always |
| `group` | `componentGroup` | always |
| `category` | `CATEGORY_LABELS[categoryKey]` else first letter upper-cased (`mysite` becomes `Mysite`); `"General"` when the component sits directly under the root | always |
| `categoryKey` | first path segment of `name`, `""` if none | always |
| `subCategory` | `<subCategoryProperty>` if non-empty else `group` | always |
| `resourceType` | component path without leading `/apps/` | always |
| `superType` | `sling:resourceSuperType` or `""` | always |
| `isContainer` | `cq:isContainer` or false | always |
| `path` | absolute `/apps/...` path | always |
| `hasDialog` | own or inherited dialog (max 6 super type hops, `/apps` then `/libs`) | always |
| `dialogInherited` | `hasDialog` and no own dialog | always |
| `hasEditConfig`, `hasDesignDialog` | own child exists (no inheritance) | always |
| `dialogFields` | see 4.2.1; may be `[]` | always |
| `owner`, `status`, `version` | governance properties, default `""` | always |
| `usageCount` | number of distinct published pages | always |
| `usages` | `[{path,title,url?}]` | only in `?component=` response and only if the index has any (after per-requester filtering the array can be empty) |
| `duplicates` | `[{name,title,category,path}]` | only when non-empty |
| `createdAt`, `updatedAt` | epoch millis; `updatedAt` = `jcr:lastModified`, else `cq:lastModified`, else `createdAt` | always |
| `tags` | array (single string wrapped) | always |
| `qualityScore`, `qualityGrade`, `qualityMissing` | see 4.2.1/4.2.2 | always |
| `readmePath` | path of `README.md` | only when README exists |
| `thumbnailPath` | DAM thumbnail path, or (live scan on author only) a path under `/apps` | only when found |
| `layouts` | `[{name,path,type?}]` | only when non-empty; `type` only `desktop` or `mobile` |

#### Response JSON: detail (`?component=<name>`)

```json
{ "component": { "<component object with usages filtered to the requester>": "..." } }
```

`usages` are the pages the requester can read, at most 1000. `usageCount` stays the unfiltered count.

#### Response JSON: README (`?readme=<name>`)

```json
{ "readme": "<UTF-8 markdown text>" }
```

Read from `<components root>/<name>/README.md` (adapted to `InputStream`, else the `jcr:content` child), by the service user. Reading stops after the chunk that takes the buffer to at least `MAX_README_BYTES = 256 * 1024` (a chunk is 4096 bytes, so up to about 4 KB over).

#### Response JSON: error

```json
{ "error": "<message>" }
```

#### Static snapshot JSON (stored, not served verbatim)

Written by `CatalogGeneratorService`; same top-level keys as the listing (`total`, `groups`, `categories`, `components`, `offset`=0, `limit`=size, `hasMore`=false, `averageQualityScore`, `generatedAt`), each component carrying the fields above except `usages`, `duplicates`, `thumbnailPath`, `layouts`, with `usageCount: 0`. Only `components`, `groups`, `categories`, `averageQualityScore`, `generatedAt` are read back by the servlet (`parseCatalogJson`).

### 4.4 Catalog generation, storage and replacement

Source: `src/templates/CatalogGeneratorService.java.hbs#writeJsonToDam`, `#writeJsonToContent`; `src/templates/ComponentLibraryServlet.java.hbs#loadFromDam`, `#loadFromContent`, `#onChange`; `src/templates/repoinit.cfg.json.hbs`; `src/core/generation.ts`; `test/generation.test.ts#regenerating after a configuration change`.

#### Where data lives

| Data | Location | JCR shape | Written by | Read by |
|---|---|---|---|---|
| Catalog snapshot (primary) | `/content/dam/<app>/catalog/components-catalog.json` (`assetRoot` + `/components-catalog.json`) | `nt:file` created by the job; child `jcr:content` of type `nt:resource` with `jcr:data` (Binary), `jcr:mimeType = application/json`, `jcr:lastModified` | `CatalogGeneratorService` | servlet (reads `.../jcr:content/renditions/original/jcr:content` first, else `.../jcr:content`) |
| Catalog snapshot (fallback) | `/content/<app>/catalog-data` | `nt:unstructured` with String property `catalogJson` and `jcr:lastModified` | `CatalogGeneratorService` only if the DAM write failed | servlet after the DAM lookup fails |
| Component previews | `/content/dam/<app>/catalog/<component-relative-path>/<image>` | author-uploaded images; the servlet only reads children by file name | authors in the DAM; never by generator or servlet | servlet overlay; browser fetches `thumbnailPath` / `layouts[].path` directly |
| Usage index | JVM heap of each instance | `Map<String,List<Map<String,String>>>` | `ComponentUsageService` | servlet |
| Duplicate index | JVM heap of the author instance | same shape | `ComponentDuplicateService` | servlet |
| Front end | `/apps/<app>/clientlibs/clientlib-componentlibrary/{js/scripts.js,css/styles.css}` and `/apps/<app>/components/page/componentlibrary/*` | code | deployment | browser |

Previews are not rendered, screenshotted or generated by the runtime. A "preview" is an image an author puts in the DAM folder that mirrors the component's relative path. Card image: `thumbnailPath`. Detail carousel: `layouts`.

#### How the snapshot is produced

1. Trigger: one-shot 10 minutes after the bundle activates (every deployment restarts the bundle on Cloud Service), plus cron `catalog.generatorCron` (default `0 30 2 * * ?`). No on-demand trigger exists in the runtime.
2. Gate and skips: not author, service user cannot see the root, root has no visible children, or zero components found: nothing is written.
3. Scan and serialise as in 4.2.1 and 4.3.
4. `writeJsonToDam`: needs the parent folder (`/content/dam/<app>/catalog`) to exist (created by RepoInit) else returns false; reuses the existing `nt:file` and `jcr:content` nodes or creates them; sets `jcr:data` to a new Binary, `jcr:mimeType`, `jcr:lastModified`; `session.save()`. On exception it refreshes the session and returns false. The file is therefore replaced in place, not versioned, deleted, or written through a temp file.
5. `writeJsonToContent` (only on DAM failure): needs the parent `/content/<app>` to exist (with the default `output.contentPath` RepoInit creates it as a `cq:Page`; with another content path nothing in the code creates it); creates `catalog-data` as `nt:unstructured` if missing; sets `catalogJson` and `jcr:lastModified`; `session.save()`.
6. The written node is a bare `nt:file`, not a `dam:Asset`, so the DAM does not process it (no renditions or metadata nodes are created by this code). The servlet's `renditions/original` lookup path only matches if a real asset was uploaded at that path by hand.

#### How the servlet picks and refreshes data

- Order: DAM JSON, `/content` JSON, then (if neither exists) live `/apps` scan. If both snapshots exist the DAM one wins.
- A snapshot is used even when the live scan would produce different results: static data always wins over live data when present.
- Cache lifetime and invalidation: see 4.2.2. The resource listener covers `components.root` and `assetRoot`, so rewriting the DAM JSON (which sits under `assetRoot`) clears the cache on every cluster node; the `/content/<app>/catalog-data` fallback is not under a listened path.
- Snapshot age warning is client-side: `generatedAt` older than 7 days shows a banner (4.6).

#### What a regeneration replaces (file level, `src/core/generation.ts`)

- Generated files are tracked in a manifest (`.aem-catalog-manifest.json`). A plan item is `create`, `update`, `unchanged` or `conflict` (hand-edited file); conflicts are skipped unless forced; apply is transactional with rollback.
- Orphans: files the previous manifest tracked that the new configuration no longer produces (renamed servlet package, removed site domains, new index name, ...) are `remove` (deleted, empty parent folders pruned up to `jcr_root`), `modified` (kept unless forced), or `missing`. The test `regenerating after a configuration change` pins this and that rollback restores them.
- Oak index naming: the name `catalog.usageIndexName` is a version. `-custom-1` regenerates the legacy analysed definition, `-custom-2+` the corrected one; changing the name generates the new node and orphans the old file. What happens to the old index node already in a repository is unclear: not in code.

#### What a regeneration does NOT replace (data level), relevant to "nothing stale"

- The snapshot in the repository is only rewritten by the scheduled job. After redeploying with changed settings (excluded groups or leaf names or super type tokens, category labels, governance property names, sub category property) the old snapshot keeps being served until the job next succeeds (up to 10 minutes after the bundle restart, otherwise the next 02:30 run). The overlay does not re-apply exclusions, labels or property names.
- A scan that finds zero components, a missing or unreadable root, or any exception leaves the previous snapshot untouched (explicit design: "stale data is better than no data").
- Nothing deletes: the DAM folders of components that no longer exist, the fallback `/content/<app>/catalog-data` after the DAM write starts working again, the old snapshot if `assetRoot` or `appId` changes, or the repository-resident old Oak index.
- Rewriting a snapshot drops the servlet cache; the usage and duplicate indexes are separate in-memory data with their own schedules.

### 4.5 Usage service, duplicate service, fingerprint

Source: `src/templates/ComponentUsageService.java.hbs`, `src/templates/ComponentDuplicateService.java.hbs`, `src/templates/ComponentFingerprint.java.hbs`; `test/java-harness/.../GeneratedRuntimeTest.java#usageServiceResolvesMultiLevelProxiesAndBuildsEqualityQueries`.

#### Usage computation, step by step (`ComponentUsageService.rebuild`)

1. Resolver: service user (sub-service `component-library`).
2. `collectComponentNames`: recursively `getChildren()` under `COMPONENTS_ROOT`; every child with `jcr:primaryType == "cq:Component"` contributes its path relative to the root (for example `content/hero`). No eligibility filter (groups/structural exclusions are NOT applied here; the servlet only looks up names it knows). Empty result: WARN and the build fails (retry path).
3. `resolveLibraryTypes`: for each direct child `app` of `/apps` that has a child `components`, recursively collect every `cq:Component` below it into `superTypes: Map<type, superType>` where `type` is the path relative to `/apps/` (for example `site/components/hero`) and `superType` is `normalizeType(sling:resourceSuperType)` (`/apps/` prefix or a leading `/` stripped; empty string if none). For each collected `type`, `followToLibrary` walks at most `MAX_SUPER_TYPE_DEPTH` (6) super type hops (check at depth 0..6): at each step if `/apps/<current>` starts with `COMPONENTS_ROOT + "/"` and the relative remainder is in the set from step 2 that is the library component; else `current = superTypes.get(current)`. Result `libraryRelByType: Map<appsRelativeType, libraryComponentName>`. It contains the library components themselves (depth 0) and every proxy, however deep, that reaches one. Components in `/libs` are not in the map (so `libs/...` super types end a chain).
4. Queries in batches of 40 types (loop `for from += 40`), each executed with `resolver.findResources(statement, Query.JCR_SQL2)` and iterated to the end (no limit, no offset, no order by). Statement text, verbatim template (for each type `T`, two equalities, all joined with ` OR `):
   ```
   SELECT n.[jcr:path] FROM [nt:base] AS n WHERE ISDESCENDANTNODE(n, '/content') AND NOT ISDESCENDANTNODE(n, '/content/dam') AND (n.[sling:resourceType] = 'T' OR n.[sling:resourceType] = '/apps/T' OR n.[sling:resourceType] = 'T2' OR n.[sling:resourceType] = '/apps/T2' ...)
   ```
   Single quotes in `T` are doubled. `/content` and `/content/dam` are hard-coded. The harness test asserts: both spellings present, `'it''s'` escaping, `NOT ISDESCENDANTNODE(n, '/content/dam')` present, no `LIKE`.
5. For each hit (`collectHit`): read `sling:resourceType`; normalise (`/apps/` or leading `/` removed) and look up in `libraryRelByType`; no match: ignore. Then `pageOf(resource)`: climb `getParent()` from the hit node (inclusive) to the first node whose `jcr:primaryType` is `cq:Page`; none: ignore.
6. Exclusions: page path equal to `/content/<app>` or starting with `/content/<app>/` or `/content/dam/`.
7. Liveness `isPublished(page)`: page must have a `jcr:content` child, else not published. Then by tier: if run modes do NOT contain `author` (Publish): true (presence in the repository means published; replication properties are not trusted there). On author: adapt `jcr:content` to `com.day.cq.replication.ReplicationStatus` and return `status.isActivated()`; if the adapter is unavailable use `"Activate".equals(content.cq:lastReplicationAction)`. Unpublished pages are counted only in a log counter.
8. Accumulate per library component name a `LinkedHashMap<pagePath, pageInfo>` with `putIfAbsent`, so a page counts once per library component no matter how many nodes on it use the component or how many proxies map to it. `pageInfo` = `{path, title}` (title = `jcr:title` of the page's `jcr:content`, else the page node name) plus `url` when `SiteDomainService` is wired and `resolveUrl(path)` is non-null.
9. Finish: convert each map to an `ArrayList` of values (insertion order = query order, not sorted), swap `usageByComponent`, set `builtAt`. Log counters: query hits, matched library, filtered unpublished.

What is counted: distinct published pages per library component, including usage through site proxies and via either spelling of the resource type. Not counted: component instances per page, content outside `/content` (for example `/conf` templates and policies), content under `/content/dam`, pages under `/content/<app>` (the catalog's own subtree), nodes outside any `cq:Page`, unpublished pages.

Author versus Publish:

| Aspect | Author | Publish |
|---|---|---|
| Job runs | yes | yes (same OSGi config is deployed to all run modes; the old design had no tier guard) |
| "Live" test | replication status of the page `jcr:content` (activated) | page exists in this repository |
| `hasUsageData()` | true once at least one component has a page | same, per instance |
| Servlet | always serves | only if `serveOnPublish` |

`requirePublishedUsage` (default false): when true and `hasUsageData()` is true, components with zero usages are omitted from the listing. Fail-open when the index is entirely empty (cold start, failed crawl, nothing live).

Limits and scale:

- Memory: the whole usage index is held in heap on each instance, one small map per (component, page). Only the response is capped (`?component=` returns at most 1000 visible pages; the listing returns just `usageCount`).
- Queries: statement count = ceil(types / 40); each statement is a full result iteration with no limit. If a statement is not served by the Oak index it falls back to traversal and, on Cloud Service, aborts after 100,000 nodes read (the code comment), which lands in the `RuntimeException` handler and the retry path. Even with an index a single batch that matches more than that many nodes would hit the same limit: unclear whether the index path counts index hits as reads; not stated in code.
- Per hit extra reads: `getValueMap()` on the hit, then one parent-chain climb with a `getValueMap()` per ancestor until a page is found.
- Tree traversals per build: full recursion of `COMPONENTS_ROOT` and of every `/apps/<x>/components` subtree.
- Failure: the previous index remains served; retry every 2 minutes up to 5 attempts in total, then nothing until the cron.
- Staleness: updated once per night (and 60 s after activation); page titles are as of the crawl.

#### Fingerprint (`ComponentFingerprint.compute`)

Not a similarity measure: no tokens, no shingles, no thresholds. Two components are duplicates only if the SHA-256 of their serialised form is identical.

Serialised string, built in this order:

1. Component node properties, sorted by key (`TreeMap`): `key=value;` per property. Skipped: keys in the ignore set; any `Calendar` value; `InputStream` values are replaced by the literal `(binary)`. Arrays: element strings sorted then joined with `,`; other values via `String.valueOf`.
2. `|DIALOG|` then the tree of child `_cq_dialog` (else `cq:dialog`), or the literal `(none)`.
3. `|EDITCONFIG|` then the tree of `_cq_editConfig` (else `cq:editConfig`) or `(none)`.
4. `|TEMPLATE|` then the tree of `_cq_template` (else `cq:template`) or `(none)`.
5. `|CONTENT|` then, for every content file found, `<fileName>=<normalised text>;`.

Tree serialisation (`appendResourceTree`): the node's properties (same rule as 1), then for each child in repository order `[<childName>:` + recursion + `]`. Child ORDER is part of the fingerprint (the harness pins that reversing two dialog fields changes the hash).

Ignore set (`METADATA_PROPERTIES` plus the configured curation names): `jcr:title`, `jcr:description`, `jcr:created`, `jcr:createdBy`, `jcr:lastModified`, `jcr:lastModifiedBy`, `cq:lastModified`, `cq:lastModifiedBy`, `jcr:primaryType`, `jcr:mixinTypes`, `jcr:uuid`, `catalogOwner`, `catalogStatus`, `catalogVersion`, `catalogSubCategory`, `catalogTags`, `fieldLabel`, `fieldDescription`, `emptyText`, `helpPath`, `trackingFeature`, plus the five configured governance property names. Not ignored, therefore part of the hash: `sling:resourceSuperType`, `componentGroup`, `cq:isContainer`, every other property, dialog field `name`, `sling:resourceType` and so on. (So two components in different `componentGroup`s never match.)

Content files (`collectContentFiles`): recursive over the component's children; skip any child whose lower-cased name is one of `_cq_dialog`, `cq:dialog`, `_cq_editconfig`, `cq:editconfig`, `_cq_design_dialog`, `cq:design_dialog`, `_cq_template`, `cq:template`, `layouts`, `readme.md`; a child whose lower-cased name ends with `.html`, `.less`, `.css`, `.js` or `.txt` is a content file; otherwise descend only when `jcr:primaryType` lower-cased is one of `nt:folder`, `sling:folder`, `sling:orderedfolder`, `cq:clientlibraryfolder`. Files sorted by full path. Text read as UTF-8 from the resource's `InputStream` or its `jcr:content` child; unreadable file: skipped silently. Normalisation: remove HTL comments matching `<!--/\*.*?\*/-->` (dotall), collapse every whitespace run to one space, trim. Only the file NAME (not its folder) goes into the string.

Hash: SHA-256 over the UTF-8 bytes, lower-case hex (64 chars). Failure of any step (`RuntimeException`): `"unfingerprinted:" + component.getPath()`.

Grouping and output are in 4.2.4. Comment in the code: "precision-first (zero false positives), not recall-first".

### 4.6 Front end

Source: `src/templates/body.html.hbs`, `src/templates/scripts.js.hbs`, `src/templates/styles.css.hbs`, `src/templates/customheaderlibs.html.hbs`, `src/templates/customfooterlibs.html.hbs`, `test/catalog-dom.test.ts`, `test/catalog-script.test.ts`. CSS/JS class prefix is `pcl-`.

#### Page shell (`body.html`)

- HTL: sets `pagePath` from `currentPage.path`; root `<div class="pcl-library" data-page-path="${pagePath}">`. The core page component's header/footer hooks include the clientlib CSS (header) and JS (footer).
- Static structure, in order: sticky top bar `#pcl-topbar` (`<hero.titlePrefix> <hero.titleHighlight>`, fades in after scrolling 200 px), hero (`badge` with an SVG icon, `h1`, description, stat tiles), toolbar `#pcl-toolbar` (hidden until the listing renders), results bar `#pcl-results-bar` (`role="status" aria-live="polite"`), main `#pcl-main` (initial text `Discovering components…`), lightbox (only when `features.lightbox`), usage modal, shortcuts modal, toast `#pcl-toast` (`role="status" aria-live="polite"`), footer (`hero.footerText`).
- Hero stat tiles: `Components` (`#pcl-total-count`, filled with `data.total`), `Categories` (`#pcl-category-count`, number of keys in `data.categories`), then one tile per configured `hero.stats` entry (default `Version` / `v1.0`).
- The quality-metrics container `#pcl-metrics` exists only when `features.qualityScore` is true.

#### Labels (verbatim), listing

- Search: `aria-label="Search components"`, `placeholder="Search components… (press / to focus)"`. Scope select `aria-label="Search scope"`: `All` (value `all`), `Authoring options` (value `fields`). Sort: label `Sort`, `aria-label="Sort components"`, options `Latest updated` (`updated`), `Most used` (`usage`, selected by default), `Name (A–Z)` (`name`).
- Pills: `All <count>`, `★ Favorites`, one per category `<category> <count>`, overflow button `<n> more ▾`.
- Overflow menu: input `placeholder="Filter <n> groups…"` `aria-label="Filter groups"`, empty text `No matching groups`.
- Results bar: `Showing <n> of <total> components` (only while a search, non-`all` scope, favourites or category filter is active; facet selections alone do not show it).
- Facets (only when `features.qualityScore`): `Status`, `Owner` (select options `All` plus unique values), `Quality` (options `Any`, `Ready (≥70)` value `high`, `Needs work (<70)` value `low`), button `Reset`. Metric chips: `Avg quality` (`<n>/100`), `Documented` (% with `readmePath`), `Governed` (% with owner, status and version), `Authorable` (% with `hasDialog`).
- Card: title, badge (sub-category label with `<App Id> - ` prefix stripped), description (authored, else derived: `Part of the <folders> component set in <category>.` or `A <group> component for <category>.`), `<category> › <sub category>`, `<n> page` / `<n> pages` or `Unused`, `Also in <n> categories` (leaf name defined in more than one category), `<n> example` / `<n> examples` (layouts). Card classes: `pcl-card--unused` when usageCount is 0.
- Empty: `No components found` / `Try adjusting your search or filter criteria.` Load error: `Unable to load components` plus the message; HTML instead of JSON gives `The catalog endpoint did not return JSON. You may need to sign in again.`; non-OK gives `Servlet returned <status>`.
- Stale banner: `Component definitions in this catalog were last generated <n> days ago. Newly deployed components may be missing until the next run.` (shown when `generatedAt` is non-zero and at least 7 days old).
- Toasts: `Added to favorites`, `Removed from favorites`, `Copy is blocked here - select the code and press Ctrl+C`.
- Shortcuts dialog `Keyboard Shortcuts`: `/` Focus search; `Esc` Clear search / close modal; `↑ ↓` Navigate cards; `Enter` Open focused card; `f` Toggle favorites filter; `?` Show this help.

#### Labels (verbatim), detail

- Breadcrumb `Component Library` then the title; header badge `<category> › <sub category>`; description fallback `A shared component from the <group> group.`
- Banner (when `comp.deprecated` or `status` equals `deprecated` case-insensitively): `Deprecated` / `<deprecationNote>` or `This component is deprecated and should not be used in new pages.` (the servlet never sends `deprecated` or `deprecationNote`; only the `status` route can trigger it).
- Carousel `Preview` with counter `<i> / <n>`, prev/next `aria-label="Previous"` / `"Next"`, dots `aria-label="Image <n>"`, caption with a `Desktop` or `Mobile` badge.
- Audience groups: `For Business & Designers` (`What this component is, and where it’s live today.`), `For Authors` (`Configuration available when adding this component to a page.`), `For Tech` (`Implementation details — relationships, inheritance, and code snippets.`).
- Info card `Overview` rows: `Category`, `Sub category`, `Used on` (`<n> page(s)`), `Authoring options` (count), `Example images` (count), `Resource type`, then when present `Owner`, `Status`, `Version`, `Tags`, `Quality` (`<grade> (<score>/100) — missing: <list>`), `Last updated`, `Created`.
- Usage card `Where it’s used <count>`, button `View all pages`, hint `Instantiated on <n> page(s) across the sites. Open the list to browse and jump to any page.` or `Not currently used on any page.`; modal title `Where it’s used — <component title>`, `aria-label="Pages using this component"`, filter `Filter pages…`, empty `No pages match your filter.`, count badge `<shown>` or `<shown> / <total>`.
- Authoring options card: list of `label` (or `name`) with a `required` tag; empty text `No configurable options — this component renders as-is.`
- Tech: `Duplicate Components` / `Structurally identical to` (entries not present in the loaded catalog render as plain text, not links); `Relationships` with `Built on the same core component` (same `superType`) and `Variants in other categories` (same leaf name), max 24 each then `… and <n> more`; `Inheritance Chain` (walks `superType` through the loaded catalog, stripping `/apps/` or `/libs/`, max 8 steps, last node highlighted); `HTL Usage` and `Content XML` code blocks (only when `features.codeSnippets`) with `Copy` / `Copied!` (2 s).
- README section: `Loading documentation…`, then rendered markdown, or `Documentation not available.`

#### Behaviours

- Data loading (`fetchAll`): `GET <pagePath>/_jcr_content.components.json?offset=<n>&limit=<catalog.pageSize>`, repeated while `hasMore` and the received page is non-empty; all pages are concatenated into `catalogData` before anything renders. `sort` is not sent. Content-Type must contain `json`.
- Routing: a URL suffix after `.html/` (`<pagePath>.html/<component-relative-name>`) selects the detail view; each segment is `encodeURIComponent`-ed but slashes are preserved (the dispatcher and Jetty reject encoded `%2F`); legacy `%2F` suffixes still decode and work. A suffix that is not in the loaded catalog renders `Component not found` (`No component named <name> is in the catalog. It may have been renamed, removed, or hidden.` and a link `Back to the Component Library`). No suffix renders the listing.
- Detail extra calls: `?component=<name>` only when `usageCount > 0` (to get `usages`; failure is ignored); `?readme=<name>` only when `readmePath` is present and `features.readme` (same-origin credentials).
- Listing layout: components grouped Category (h2 with count) then Sub category (h3 with count) then card grid. Category and sub-category order: by summed usage desc when sort is `usage`, else alphabetical. Cards inside: `usage` = usage desc then title; `updated` = `updatedAt` desc then title; `name` = title via `localeCompare`.
- Search: debounce 120 ms; tokens split on whitespace, EVERY token must match; per-token score on the lower-cased haystack: equal 100, starts-with 90, substring 80, word-prefix 75, typo tolerance for tokens of at least 3 chars via Levenshtein distance `<= floor(len * 0.4)` against a word 60, or against a word prefix of the same length 55; total = rounded mean; empty query = 100. Haystack for scope `all`: title, description, group, category, sub category, dialog field labels and names, tags, owner; for scope `fields`: only the field text (cards with no fields are hidden). While a query is active, cards in each grid are re-ordered by score desc (ties keep rendered order); clearing restores the order. Matches of the whole query (when at least 2 chars) are highlighted in the title with `<mark class="pcl-highlight">`.
- Category filter ("group filter"): the pills filter on `category` (the website folder), not on `componentGroup`; UI strings call them groups. Up to `MAX_PILLS = 8` categories get individual pills; with more, the 6 largest by count (ties alphabetical) get pills (displayed alphabetically) and the rest go to a fixed-position, scrollable, searchable `More` menu (`.pcl-more`). Choosing an overflow entry makes the `More` button show that name and become active; `All` or any pill resets it. Escape inside the menu closes it and returns focus to the button; outside click, resize close it; scroll repositions it. Pinned by the test with 45 categories. `componentGroup` itself is shown as badge/sub-category only and has no filter.
- Favourites: star button (top of card, outside the link); persisted in `localStorage` key `pcl-favorites:<appId>` as a JSON array of component `name`; `aria-pressed` and labels `Add to favorites` / `Remove from favorites`; `★ Favorites` pill and `f` key toggle the filter. Storage errors are swallowed.
- Deep links: `history.replaceState` keeps `search`, `category`, `sort`, `favorites=1`, `scope` in the query string; values `""`, `all` and false are removed. On load: unknown `category` is dropped from the URL; `sort` applied only if it equals an option value.
- Keyboard: `/` focuses search (not while typing in a field, listing visible only); `?` toggles the shortcuts dialog; `f` toggles favourites; Escape clears the search only when pressed in the search box (not from a select), closes the shortcuts dialog, and open dialogs handle their own Escape; ArrowUp/ArrowDown while the search box is focused move a `pcl-card--focused` ring over visible cards; Enter opens the focused card. Tab is trapped inside an open lightbox, usage modal or shortcuts dialog; focus returns to the opener on close (`rememberFocus`/`restoreFocus`).
- Accessibility: `role="dialog" aria-modal="true"` with `aria-hidden` kept in step with visibility; live regions on results bar and toast; `aria-pressed` on pills and stars; carousel focusable with left/right arrow keys; images act as buttons (`role="button" tabindex="0"`, Enter or Space opens the lightbox) when `features.lightbox`; `:focus-visible` rings; `prefers-reduced-motion` support in CSS.
- Previews and code: card image = `thumbnailPath` as `<img src>` (400x225 attributes, `loading="lazy"`, CSS `object-fit: cover`, 16/9) or a placeholder icon; detail carousel shows `layouts` one at a time with dots; lightbox (`aria-label="Layout preview"`, close/prev/next, Escape and arrow keys) reuses the same images. Code samples are generated client-side, not from the repository:
  - HTL: `<sly data-sly-resource="${'<leafName>' @ resourceType='<resourceType>'}"/>`
  - Content XML: `<leafName jcr:primaryType="nt:unstructured" sling:resourceType="<resourceType>"/>` (line-broken with 4-space indent)
  Copy uses `navigator.clipboard` with a `textarea` + `execCommand` fallback.
- README rendering (`md2html`, when `features.readme`; also exposed as `window.PCL.md2html`): everything is HTML-escaped first; supports fenced code with language class, headings 1-6, rules, blockquotes (recursive), nested ordered/unordered lists, tables, paragraphs, inline code, bold, italics, links limited to `http(s)://`, `mailto:`, `/`, `#`, `./`, `../` (external links get `target="_blank" rel="noopener noreferrer"`; other URLs degrade to the label text; images are not rendered).
- "Where it's used" links: `usage.url` when the server supplied one; else `/editor.html<path>.html` on author (`catalogData.author` true) or `<path>.html` otherwise, path segments URL-encoded; opened in a new tab.
- Escaping: `esc` escapes `& < > " '`; hostile titles or owners cannot add attributes (pinned by tests).
- Colours for groups other than `content`, `common`, `commerce`, `form`, `structure` (matched after stripping the `<AppId> - ` prefix): hue derived from a 31-multiplier hash of the slug, `hsl(h,70%,92%)` background and `hsl(h,50%,26%)` text, class `pcl-card__badge--custom`.
- Flags: only `qualityScore` (facets and metrics), `readme`, `lightbox`, `codeSnippets` alter the generated front end. `search`, `groupFilters`, `darkMode`, `dependencyGraph`, `accessibility` and `brand.font` are not referenced by any template (search, the overflow menu, the inheritance chain and the accessibility behaviours are always present).
- Test seam: when `window.__PCL_TEST__ === true` the script exposes helpers (`esc, detailHref, cardCompare, formatDate, getSuffix, superTypeChainOf, fuzzyScore, usageHref, badgeStyle, badgeClass, renderCard, staleNotice, md2html, setCatalog`).

#### Styles (`styles.css`) summary

- Single light theme; no `prefers-color-scheme`/dark mode. All colours are CSS custom properties on `:root`, prefix `--pcl-`.
- Brand tokens come from config: `--pcl-primary`, `--pcl-primary-light`, `--pcl-primary-dark`, `--pcl-primary-deeper`, `--pcl-accent`, `--pcl-accent-hover`, `--pcl-gold`, `--pcl-sky`, `--pcl-font` (= `brand.fontFallback`), and `--pcl-badge-content-text` (= `brand.primary`). Defaults: `#03438E`, `#024997`, `#002D62`, `#001B3D`, `#4CADE9`, `#3A9AD6`, `#FFD700`, `#00ABE8`, font `Roboto, sans-serif`.
- Fixed tokens: surfaces (`--pcl-surface #ffffff`, `-alt #F4F7FB`, `-hover #EBF0F7`, `-warm #FFFDF5`), borders (`#D6DEE8`, `#E8EDF4`), text (`#1E1E1E`, `#4A5568`, `#8A94A6`), four shadows, radii `10px / 6px / 14px`, `--pcl-transition: .3s ease-out`, `--pcl-font-mono`, `--pcl-max-width: 1200px`, badge palette for content/common/commerce/form/structure.
- Layout: hero gradient with gold bottom border; fixed 52 px top bar; sticky toolbar at `top: 52px`; content width 1200 px with 40 px padding; card grid `repeat(auto-fill, minmax(320px, 1fr))`; detail audience groups in two columns (`1fr 1fr`); usage and lightbox modals are fixed overlays; thumbnails 16/9.
- Breakpoints: `max-width: 768px` (hero and top bar shrink to 46 px, toolbar stacks with a horizontally scrolling pill strip, single-column grid and detail, smaller carousel) and `max-width: 640px` (modals become full-screen, favourite star always visible). `prefers-reduced-motion: reduce` disables animations and transitions. Unused cards get a left border and an amber `Unused` label.

### 4.7 Configuration artefacts

Source: `src/templates/oakIndex.content.xml.hbs`, `dispatcherFilters.any.hbs`, `repoinit.cfg.json.hbs`, `serviceUserMapper.cfg.json.hbs`, `siteDomainService.cfg.json.hbs`, `customheaderlibs.html.hbs`, `customfooterlibs.html.hbs`, `componentDef.content.xml.hbs`; `src/generators/osgiConfigGenerator.ts`, `oakIndexGenerator.ts`, `dispatcherGenerator.ts`, `clientlibGenerator.ts`.

#### Oak index (`_oak_index/<usageIndexName>/.content.xml`)

```xml
<jcr:root xmlns:jcr="http://www.jcp.org/jcr/1.0" xmlns:nt="http://www.jcp.org/jcr/nt/1.0" xmlns:oak="http://jackrabbit.apache.org/oak/ns/1.0"
    jcr:primaryType="oak:QueryIndexDefinition"
    type="lucene"
    async="[async]"
    compatVersion="{Long}2"
    evaluatePathRestrictions="{Boolean}true"
    includedPaths="[/content]"
    reindex="{Boolean}false">
    <indexRules jcr:primaryType="nt:unstructured">
        <nt:base jcr:primaryType="nt:unstructured">
            <properties jcr:primaryType="nt:unstructured">
                <slingResourceType
                    jcr:primaryType="nt:unstructured"
                    name="sling:resourceType"
                    propertyIndex="{Boolean}true"
                    analyzed="{Boolean}false"/>
            </properties>
        </nt:base>
    </indexRules>
</jcr:root>
```

Why each setting. Stated in the template comments: the index backs the usage crawl, which looks pages up by exact `sling:resourceType` (equality, scoped to `/content`); without it Oak falls back to a full unindexed traversal on every rebuild and AEMaaCS aborts traversals that read more than 100,000 nodes. Per attribute:

- Index rule on `nt:base`, property `sling:resourceType`, `propertyIndex="{Boolean}true"`: the equality lookup the crawl performs (stated).
- `analyzed="{Boolean}false"` (index names `-custom-2` and higher): "Oak can serve exact-match lookups from the property index" (stated). `-custom-1` is generated with `analyzed="{Boolean}true"` (legacy: tokenised, "does not serve equality lookups reliably"), kept unchanged because a deployed index must never be edited in place (stated).
- `includedPaths="[/content]"`: matches the crawl's `/content` scope (stated as "scoped to /content"). `evaluatePathRestrictions="{Boolean}true"`: unclear, not explained in the template (the query does carry `ISDESCENDANTNODE` path restrictions).
- `type="lucene"`, `compatVersion="{Long}2"`, `async="[async]"`, `reindex="{Boolean}false"`: unclear, no rationale in the template or generator; `reindex` is not discussed anywhere except that, on Cloud Service, Cloud Manager installs and reindexes code-package index definitions before the blue-green switch.
- Packaging (stated): must ship in the code package `ui.apps` (not `ui.content`, not RepoInit); node name must follow `<prefix>.<indexName>-custom-<version>`; never edit in place, add a node with an incremented version.

#### RepoInit (`org.apache.sling.jcr.repoinit.RepositoryInitializer~<app>-componentlibrary.cfg.json`, folder `config`, all run modes)

```json
{
    "scripts": [
        "create service user <app>-componentlibrary-service with forced path system/cq:services/<app>",
        "create path (sling:OrderedFolder) /content",
        "create path (sling:OrderedFolder) /content/dam/<app>/catalog",
        "set principal ACL for <app>-componentlibrary-service\n    allow jcr:read on /apps\n    allow jcr:read,rep:write,jcr:versionManagement on /content/dam/<app>/catalog\n    allow jcr:read,rep:write on /content/<app>\n    allow jcr:read on /content\nend",
        "create path (sling:Folder) /conf",
        "create path (sling:Folder) /conf/<app>",
        "create path (nt:unstructured) /conf/<app>/settings",
        "create path (nt:unstructured) /conf/<app>/settings/wcm",
        "create path (nt:unstructured) /conf/<app>/settings/wcm/templates",
        "create path (cq:Template) /conf/<app>/settings/wcm/templates/component-library-page",
        "create path (cq:PageContent) /conf/<app>/settings/wcm/templates/component-library-page/jcr:content",
        "set properties on /conf/<app>/settings/wcm/templates/component-library-page/jcr:content\n    set jcr:title{String} to \"Component Library Page\"\n    set jcr:description{String} to \"Internal component catalog\"\n    set status{String} to enabled\nend",
        "create path (cq:Page) /content/<app>",
        "create path (cq:PageContent) /content/<app>/jcr:content",
        "create path (cq:Page) /content/<app>/component-library",
        "create path (cq:PageContent) /content/<app>/component-library/jcr:content",
        "set properties on /content/<app>/component-library/jcr:content\n    set sling:resourceType{String} to <app>/components/page/componentlibrary\n    set jcr:title{String} to \"Component Catalog\"\n    set cq:template{String} to /conf/<app>/settings/wcm/templates/component-library-page\nend"
    ]
}
```

(The `cq:Page` pairs are produced for every segment of `output.contentPath` below `/content`; only the last carries the properties. Shown for the default contentPath.) Facts pinned by tests: a PRINCIPAL ACL (`set principal ACL for`), never a resource ACL (a resource ACL would write `rep:policy` under immutable `/apps`, and RepoInit runs twice on Cloud Service including with read-only `/apps`); no `/oak:index` in RepoInit; file lives under `config`, not `config.author`/`config.publish`; file suffix `-componentlibrary` so it never collides with the archetype's `~<app>` files.

Effective privileges: service user reads all of `/apps` (library components and site proxies) and all of `/content` (including `/content/dam`), can write under the DAM catalog folder and `/content/<app>`. The DAM folder (and any missing intermediate node) is created by the script as `sling:OrderedFolder`.

#### Service-user mapping (`org.apache.sling.serviceusermapping.impl.ServiceUserMapperImpl.amended~<app>-componentlibrary.cfg.json`)

```json
{
    "user.mapping": [
        "<bundleSymbolicName>:component-library=<app>-componentlibrary-service"
    ]
}
```

`bundleSymbolicName` default `<app>.core`; test fixture uses `sample-site.core`. Service user and sub-service name are shared by all four services.

#### Site-domain config

See 4.2.6 (`config.prod` and `config.stage`, key `siteDomains`, entry `<category>=<domain>=<shortenPath>`).

#### Dispatcher filters (`component-catalog-dispatcher-filters.any`, only when `serveOnPublish`)

Header comments (summarised): default Cloud filter set denies everything; without these rules the page renders but its data endpoint is blocked; the file is not deployed by the project, copy into `src/conf.dispatcher.d/filters/` of the repository that owns the dispatcher config and `$include "./component-catalog-filters.any"` after the default filters; the rules make the catalog reachable, they are not authentication (catalog exposes component names, dialog fields and every page path); do not include them on a farm that serves public sites. Rules (verbatim):

```
/0500 { /type "allow" /method "GET" /path "<contentPath>" /extension "html" }
/0501 { /type "allow" /method "GET" /path "<contentPath>" /extension "html" /suffix "*" }
/0502 { /type "allow" /method "GET" /path "<contentPath>/_jcr_content" /selectors "components" /extension "json" }
/0503 { /type "allow" /method "GET" /path "/etc.clientlibs/<app>/clientlibs/*" /extension '(css|js|map|woff|woff2|ttf|eot|svg|png|jpg|jpeg|gif)' }
/0504 { /type "allow" /method "GET" /path "<assetRoot>/*" /extension '(png|jpg|jpeg|gif|svg|webp)' }
```

(The real file lays each rule out over several lines, one directive per line.) Roles: 0500 the page; 0501 detail routes (`<page>.html/<component-name>` use a suffix); 0502 data endpoint with the selector pinned (a test asserts every rule allowing `json` pins `/selectors "components"`); 0503 proxied clientlib; 0504 DAM imagery. Nothing is allowed for `/content/dam/.../components-catalog.json` or for `/apps`; README and usages go through the servlet instead.

#### Page component and header/footer libs

- `.content.xml`: `jcr:primaryType="cq:Component" jcr:title="<pageTitle>" sling:resourceSuperType="<pageSuperType>" componentGroup=".hidden"` (namespaces `cq`, `jcr`, `sling` declared).
- `customheaderlibs.html`: `<sly data-sly-use.clientLib="${'/libs/granite/sightly/templates/clientlib.html'}"/>` then `<sly data-sly-call="${clientLib.css @ categories='<app>.componentlibrary'}"/>`.
- `customfooterlibs.html`: same with `clientLib.js`.
- Clientlib: `allowProxy="{Boolean}true"`, `categories="[<app>.componentlibrary]"`; `js.txt` = `#base=js` + `scripts.js`; `css.txt` = `#base=css` + `styles.css`.

### 4.8 Known gaps, quirks, Publish-safety, port notes

#### Known gaps and quirks (facts from the code)

1. Snapshot lag after configuration change: see 4.4. Static data always beats live data; the overlay never re-applies exclusions, labels or governance property names.
2. Snapshot is preserved on zero components, unreadable root or any error: removed or fully hidden components cannot clear it.
3. Snapshot is a bare `nt:file` under `/content/dam`, not a `dam:Asset`; the servlet's `renditions/original` path only exists if an asset was uploaded by hand.
4. Overlay ignores thumbnails and layouts shipped under `/apps` (the live-scan path on author uses them): the same component can show an image in live mode but not in snapshot mode.
5. Quality score differs between snapshot (thumbnail never scored) and served value (thumbnail scored when a DAM image exists); `qualityMissing` ordering is fixed.
6. Listing `usageCount` and `duplicates[].path` are not permission-filtered; detail `usages` is filtered and capped at 1000, so `usageCount` can exceed `usages.length`, and the UI shows both numbers.
7. `Cache-Control: private, max-age=<n>` is also sent on 404/500/503 responses; a 404 for a disabled run mode is a container error page, not JSON.
8. The cache entry stores `builtAt` values read after the build, so a usage rebuild that completes during a catalog build can mark stale data as fresh until the TTL.
9. `?sort=` accepts only `usage`; everything else, including `name`, means `updated`. The UI never sends it.
10. Several feature flags and config keys have no effect in generated output: `features.search`, `groupFilters`, `darkMode`, `dependencyGraph`, `accessibility`, `brand.font`, `components.groups.labels`, `components.thumbnails.fallbackIcon` (`groups.labels` and `fallbackIcon` are not read by any template or generator; the extension's config panel `src/webview/panelSelections.ts` still advertises `groupFilters` as "Category filters", `dependencyGraph` as "Relationships" and `darkMode` as "Dark theme toggle in the site", but the generated output has no dark theme and always renders relationships, category pills and search).
11. `ComponentDuplicateService` cron `0 15 3 * * ?` is hard-coded and independent of the config; duplicates exist only on author.
12. `/content/<app>` is both the catalog home (RepoInit creates it as a `cq:Page`) and the excluded subtree of the usage crawl: a real site whose content root equals `appId` would show zero usage.
13. `SiteDomainService.resolveUrl` returns `<domain>/.html` when the path equals the strip prefix (publicPath `/` plus `.html`); prefix matching has no segment-boundary check.
14. The `/editor.html` prefix for author links is hard-coded in `scripts.js`.
15. Stale or inaccurate comments: `body.html` says the endpoint is `<pagePath>.components.json`; the config schema comment says the usage crawl uses a `LIKE` query (the code uses equality).
16. `isImage` accepts `svg|png|jpg|jpeg|webp`; the dispatcher allows `gif` too.
17. The fingerprint excludes a folder literally named `layouts`, not the configured `layouts.folderName`; `componentGroup` is part of the hash.
18. The usage job scans every `/apps/<x>/components` subtree, not only the library root, to resolve proxies.
19. Unit of "usage" is distinct pages per library component, resolved through proxies up to 6 super type hops; a proxy chain through `/libs` is not followed.
20. Browser state: only favourites persist (localStorage); search, filter and sort live in the URL.
21. Unclear: whether `scheduler.runOn=SINGLE` governs the one-shot `scheduler.AT(...)` jobs (options set only `name` and `canRunConcurrently(false)`); whether jobs with different names for the same service (cron, startup, retry) can overlap.
22. Unclear: default change types of the `ResourceChangeListener` registration (no `resource.change.types` property is set).
23. Unclear: effect of `reindex="{Boolean}false"` on AEM 6.5 where there is no Cloud Manager managed reindex; not covered by any test. Unclear: removal of an old `-custom-N` index node after a version bump.

#### Things that cannot work in a snapshot-based, Publish-safe design (notes only)

- Any live query on Publish: the old usage crawl runs JCR-SQL2 on `/content` on both tiers; "published pages only" on Publish was inferred by presence in the repository. A Publish tier with no queries cannot compute usage itself; Author's replication status is the only per-page published signal in the code.
- Per-requester filtering of usages (`visibleUsages` calls `getResource` as the requester) and the per-user catalog fallback depend on live repository access and ACL evaluation at request time; a snapshot cannot carry ACLs.
- README, DAM image discovery, `ResourceChangeListener` invalidation and the live `/apps` fallback scan all read the repository on request or on change. `/apps` README files are only readable through the service user (the dispatcher does not expose `/apps`).
- Page titles and `url` values in a usage snapshot are frozen at crawl time; `url` is resolved with the domain config of the instance that ran the crawl (`config.stage` / `config.prod` run-mode folders).
- Replication-status-based "live" detection on Author does not say which Publish instances actually hold the page.
- The in-heap duplicate index requires reading component HTL/clientlib text from `/apps` (heavy; author only).

#### Port notes (Java 8 and AEM 6.5 versus Cloud Service)

- Java level: generated code uses only Java 8 language and APIs (lambdas, try-with-resources, `Map.getOrDefault/merge/computeIfAbsent`, `String.join`, explicit-typed `Collections.<String,Object>singletonMap`); tests compile it with `--release 11` against the Cloud SDK jar and with `--release 8` against the AEM 6.5 uber-jar (`com.adobe.aem:uber-jar`, classifier `apis-with-deprecations`).
- Gson: only the pre-2.8.6 instance API `new JsonParser().parse(...)` is used (a test forbids `JsonParser.parseReader` and `parseString`); the harness pins Gson 2.8.5 as "the oldest Gson that older AEM 6.5 service packs ship".
- Dependencies needed at compile time beyond the AEM API jar: `org.osgi.service.component.annotations`, `org.osgi.service.metatype.annotations`, `org.apache.sling.servlets.annotations` (`@SlingServletResourceTypes`); the harness uses 1.5.1, 1.4.1, 1.2.6.
- Namespace and APIs in use: `javax.servlet.Servlet`, `SlingSafeMethodsServlet`, `ResourceChangeListener` + `ExternalResourceChangeListener`, `Scheduler.AT(Date)` / `ScheduleOptions`, `ResourceResolverFactory.getServiceResourceResolver` with `SUBSERVICE`, `com.day.cq.replication.ReplicationStatus`, `SlingSettingsService`.
- Cloud Service-specific rationale baked into the artefacts: `/apps` and `/oak:index` are immutable at runtime and deployed as code; Oak index naming `<prefix>.<name>-custom-<version>`; PRINCIPAL ACL in RepoInit (RepoInit runs twice including with read-only `/apps`); Cloud Manager installs and reindexes code-package indexes; dispatcher config is not deployable from this project; per-run-mode config folders `config.stage` / `config.prod`; bundle restart on every deployment is assumed for the startup one-shot jobs. The duplicate-service comment says that on 6.5 a package can be installed without a restart, which is why it also has a daily cron.
- AMS reactors may name modules `bundle` / `content` instead of `core` / `ui.apps`.
- Run-mode checks use the literal strings `author` and `publish`.
- Service-user mapping uses the `ServiceUserMapperImpl.amended` factory config and a bundle symbolic name `<app>.core`: a port with a different bundle name must change the mapping key.

### 4.9 Tests as specification

Source: `test/java-harness/**`, `test/java-compile.test.ts`, `test/java-harness.emit.test.ts`, `test/catalog-script.test.ts`, `test/catalog-dom.test.ts`, `test/generation.test.ts`.

#### Java harness (`GeneratedRuntimeTest`, JUnit 5, AemContext mock, Mockito, Gson 2.8.5, run via `npm run test:java`; Java sources are emitted by `java-harness.emit.test.ts` from the default plan into the git-ignored `src/main/java`)

| Test | Pins |
|---|---|
| `liveCatalogOmitsUsagesFromListingAndFiltersThemPerRequester` | listing omits `usages`; `usageCount` is the full count (2); detail `usages` only pages the requester can read (1); `author` true; helper (`./title@Delete`) and hidden system (`./sling:resourceType`) dialog fields are not options (1 field); a proxy inherits its dialog from `/libs` (`dialogInherited` true, `required` true); unknown `component` gives 404 |
| `staticCatalogIsABaseThatGetsLiveDataOverlaid` | snapshot from the `/content/<app>/catalog-data` `catalogJson` fallback; epoch millis stay integers (`1700000000000`, not `1.7E12`); `usageCount` from the live index; `thumbnailPath` from the DAM folder; quality recomputed from 85 to 100 with grade `A` and empty `qualityMissing`; `generatedAt` preserved; `averageQualityScore` 100 |
| `failedRebuildBacksOffInsteadOfHammeringTheRepository` | `LoginException` gives 503 twice but `getServiceResourceResolver` is called once (30 s back-off) |
| `cacheIsRebuiltWhenTheUsageIndexChanges` | two requests, one build; changing `usageService.builtAt()` forces a rebuild |
| `aCatalogBuiltFromTheRequestersPermissionsIsNeverCached` | service user cannot read: falls back to the requester, still 200, two requests build twice |
| `readmeIsServedThroughTheServletAndEtagsGive304` | `?readme=content/hero` returns 200 with the text, an ETag; `If-None-Match` gives 304; `../../etc/passwd` gives 404 |
| `usageServiceResolvesMultiLevelProxiesAndBuildsEqualityQueries` | site to brand to library chain resolves (relative and `/apps/...` super types), unrelated proxy does not; statement contains both equality spellings, doubled-quote escaping, DAM exclusion, no `LIKE` |
| `usageServiceNeverBuildsOnActivationAndRetriesAFailedBuild` | `activate` schedules job `component-usage-startup` and touches no resolver; a failed `run()` schedules `component-usage-retry-1` |
| `fingerprintHonoursConfiguredCurationPropertiesAndDialogOrder` | configured curation property differences do not matter; without declaring it they do; dialog field order matters |

Not exercised by the harness: `CatalogGeneratorService.run`, `ComponentDuplicateService.run`, `SiteDomainService`, actual query execution, `isPublished`/`ReplicationStatus`, the Oak index, scheduling cron behaviour, dispatcher.

#### Compilation tests (`java-compile.test.ts`)

Skipped without a JDK and AEM SDK jar. Compile all generated Java: against the Cloud SDK API (release 11); again with site domains configured (`SiteDomainService` generated; usage service wired to it); against the 6.5 uber-jar (release 11); against the 6.5 uber-jar with `--release 8`.

#### Generation tests (`generation.test.ts`, runtime-relevant string-level assertions)

- Servlet: contains `overlayLiveData(staticCatalog`, `usageService.pagesFor(name)`, `duplicateService.duplicatesFor(name)`, `if (!built.userScoped)`, `ASSET_ROOT = "/content/dam/sample-site/catalog"`, `loadStaticCatalog`, `loadFromDam`, `loadFromContent`, `parseCatalogJson`, `ResourceChangeListener`, `isStructural`, `EXCLUDED_LEAF_NAMES.add("container")`, `REQUIRE_PUBLISHED_USAGE = false`, `SERVE_ON_PUBLISH = false`, `private boolean isEnabledRunMode()`; no `JsonParser.parseReader/parseString`; no `LOG.info("[DIAG]`.
- Generator: contains `scheduler.expression=0 30 2 * * ?`, `STARTUP_DELAY_MS = 10L * 60L * 1000L`, `writeJsonToDam`, `writeJsonToContent`, the DAM and content paths, `scheduler.AT(fireAt)`, `component.put("tags"|"updatedAt"|"createdAt"|"dialogFields"|"qualityGrade")`; no `LOG.error`; uses `LOG.info("[CatalogGenerator]`.
- Usage service: `scheduler.expression=0 0 2 * * ?`, `implements Runnable`, `MAX_SUPER_TYPE_DEPTH`, no `LIKE '%`, DAM exclusion in query, `scheduleBuild(FIRST_BUILD_DELAY_MS`, `isPublished`, `ReplicationStatus` import, `if (!slingSettings.getRunModes().contains("author"))`, `status.isActivated()`, `hasUsageData()` returns `!usageByComponent.isEmpty()`.
- `requirePublishedUsage = true` yields `REQUIRE_PUBLISHED_USAGE = true` and the fail-open condition `if (REQUIRE_PUBLISHED_USAGE && usages.isEmpty() && usageService.hasUsageData())`.
- RepoInit: forced path `system/cq:services/<app>`, principal ACL only, `allow jcr:read on /apps`, DAM folder creation, write ACLs on DAM catalog and `/content/<app>`, `allow jcr:read on /content`, no `/oak:index`, config in `config` folder.
- Oak index: path `ui.apps/.../_oak_index/sam.componentUsage-custom-2/.content.xml`, `oak:QueryIndexDefinition`, `type="lucene"`, `includedPaths="[/content]"`, `name="sling:resourceType"`, `analyzed="{Boolean}false"` (and `true` for `-custom-1`).
- Dispatcher: file only when `serveOnPublish`; single root file `component-catalog-dispatcher-filters.any` containing `THIS FILE IS NOT DEPLOYED BY THIS PROJECT`, `/suffix "*"`, `/selectors "components"`, `/extension "json"`, contentPath, `/etc.clientlibs/sample-site/clientlibs/*`, `/content/dam/sample-site/catalog/*`; every JSON rule pins the selector.
- Page component `.content.xml` contains `sling:resourceSuperType="core/wcm/components/page/v3/page"`.
- XML files never use an undeclared namespace prefix; filter.xml gains `<filter root="/apps/sample-site/clientlibs"/>` when missing.
- Regeneration: 19 items on first plan, idempotent second plan, conflicts preserved unless forced, rollback restores, orphans removed and rolled back, hand-edited orphans kept unless forced (4.4).

#### Front-end script tests (`catalog-script.test.ts`, run in a VM with a stub DOM through `__PCL_TEST__`)

Pin: attribute-safe escaping; `detailHref` keeps slashes and encodes other characters; `getSuffix` incl. legacy `%2F` and malformed `%`; `cardCompare('updated')` and `('usage')` ordering; `superTypeChainOf` through the catalog and stop at unresolved; `formatDate`; `md2html` (code kept as code, quote, CRLF, hostile input, links restricted, nested and ordered lists, tables, paragraph joining); `fuzzyScore` (all words must match, typo tolerance, empty is 100, short non-matching tokens score 0); `usageHref` (`/editor.html...` on author, explicit `url` kept, relative otherwise); `badgeClass`/`badgeStyle` (built-in `content` no inline style; custom groups get a stable hsl); `renderCard` (favourite button outside the link, hostile values escaped); `staleNotice` (silent under 7 days, `12 days ago` text).

#### DOM tests (`catalog-dom.test.ts`, jsdom with `fetch` mocked)

Pin: cards are `div`s with a link not containing the button; hostile data cannot add attributes; search requires every word, ranks best match first and restores the order when cleared; sort and category from the URL (unknown category ignored); 45 categories collapse to at most 8 non-favourites/non-more pills plus a searchable `more` menu with selection, reset by `All` and 45 cards restored; Escape clears the search only from the search box; `?` opens the shortcuts dialog with `aria-hidden` in step and Escape closes it; favourites stored under `pcl-favorites:sample-site` with `aria-pressed`; stale banner shown for 20-day-old snapshot; HTML response shows `did not return JSON`; detail route by slash suffix fetches `?component=brand%2Fhero` and requests the listing exactly once (`offset=`), shows Owner, team and `B (80/100)`; usage dialog moves focus to the filter, links `/editor.html/content/site/en.html` and `/editor.html/content/site/en/about%20us.html`, traps Tab, Escape restores focus to the opener; README fetched via `?readme=brand%2Fhero` and rendered safely; missing component shows `Component not found`; legacy `%2F` link still works.

### 4.10 Inventory

| Source file | Role |
|---|---|
| `src/templates/CatalogGeneratorService.java.hbs` | Scheduled author job writing the static catalog snapshot JSON (DAM, fallback `/content`) |
| `src/templates/ComponentLibraryServlet.java.hbs` | JSON API, cache, snapshot overlay, README and per-requester usage serving, change listener |
| `src/templates/ComponentUsageService.java.hbs` | Nightly JCR-SQL2 crawl building the in-memory "where used" index (both tiers) |
| `src/templates/ComponentDuplicateService.java.hbs` | Nightly author job grouping components with identical fingerprints |
| `src/templates/ComponentFingerprint.java.hbs` | SHA-256 fingerprint of a component's properties, dialog, edit config, template and source files |
| `src/templates/SiteDomainService.java.hbs` | Optional OSGi config-backed mapper from content path to public URL |
| `src/templates/body.html.hbs` | HTL page shell for the catalog page component |
| `src/templates/scripts.js.hbs` | Front end: fetch, render, search, filters, detail, modals, favourites, shortcuts |
| `src/templates/styles.css.hbs` | Design tokens, layout and responsive styles for the catalog |
| `src/templates/oakIndex.content.xml.hbs` | Lucene index on `sling:resourceType` under `/content` (analysed only for legacy `-custom-1`) |
| `src/templates/componentDef.content.xml.hbs` | Page component definition (hidden group, core page super type) |
| `src/templates/customheaderlibs.html.hbs` | Includes clientlib CSS in the page head |
| `src/templates/customfooterlibs.html.hbs` | Includes clientlib JS in the page footer |
| `src/templates/dispatcherFilters.any.hbs` | Dispatcher allow rules 0500-0504 for serving the catalog on publish |
| `src/templates/repoinit.cfg.json.hbs` | RepoInit: service user, principal ACL, folders, template, catalog page |
| `src/templates/serviceUserMapper.cfg.json.hbs` | Service-user mapping `bundle:component-library=user` |
| `src/templates/siteDomainService.cfg.json.hbs` | Per-environment `siteDomains` config |
| `src/generators/servletGenerator.ts` | Fills the five Java templates; maps config to constants; snapshot and fallback paths |
| `src/generators/siteDomainServiceGenerator.ts` | Generates `SiteDomainService.java` only when site domains exist |
| `src/generators/osgiConfigGenerator.ts` | Service-user mapping and RepoInit files (`~<app>-componentlibrary`), site-domain configs for `config.prod` / `config.stage` |
| `src/generators/oakIndexGenerator.ts` | Oak index file; legacy analysed flag for `-custom-1` |
| `src/generators/clientlibGenerator.ts` | Clientlib folder, `js.txt`, `css.txt`, `scripts.js`, `styles.css` |
| `src/generators/pageComponentGenerator.ts` | Page component, `body.html`, header and footer libs |
| `src/generators/dispatcherGenerator.ts` | Dispatcher filter file, only when `serveOnPublish` |
| `src/utils/aemPaths.ts` | Target paths in `core`/`bundle`, `ui.apps`/`content`, `ui.config`, `_oak_index` |
| `src/config/defaults.ts` | Default values for every runtime variable |
| `src/core/generation.ts` | Plan, apply, orphan removal, manifest, rollback |
| `src/core/filterCoverage.ts`, `src/core/oakIndexPackaging.ts` | Keep filter.xml and POMs valid for the generated paths and the code-package Oak index |
| `test/java-harness/src/test/java/com/example/core/servlets/GeneratedRuntimeTest.java` | Executable behaviour spec of servlet, usage service and fingerprint |
| `test/java-harness/pom.xml`, `test/java-harness/README.md` | Harness build (Gson 2.8.5, AEM mocks 5.5.4, aem-sdk-api) and usage |
| `test/java-harness.emit.test.ts` | Emits generated Java into the harness |
| `test/java-compile.test.ts` | Compiles generated Java against Cloud SDK and 6.5 uber-jar (Java 8 and 11) |
| `test/catalog-script.test.ts` | Unit-level spec of front-end helpers |
| `test/catalog-dom.test.ts` | jsdom behavioural spec of listing, filters, shortcuts, detail, dialogs |
| `test/generation.test.ts` | String-level spec of generated artefacts and regeneration behaviour |

---

## Part 5: Excel report and audit options UI

- The audit produces one `.xlsx` (ExcelJS 4.4.0, whole workbook built in memory, written once with `writeFile`): 8 fixed sheets, plus 6 content sheets when content packages were analysed, or a `Page-Level Analysis` "how to enable" sheet (and `Templates` only if templates exist) when not; grouped sheets continue on `<name> (2)` after 1,000,000 data rows.
- Core rule: no cell is ever truncated; every list is one item per row in its own cell and the entity's scalar cells are merged vertically over the entity's row span; there are no formulas, hyperlinks, number formats, conditional formatting or data validation (static values and static fills only).
- Everything is branded "DEPT", monochrome (black/white/greys, Calibri 10); strings such as `Confidential — Prepared by DEPT` are hardcoded in the reporter and the webview.
- Audit options are a VS Code webview tab (project check-list, "Analyze content packages" toggle + `.zip` picker, duplicate-threshold slider 30-100 step 5 default 50, Run, Export) and the CLI `aem-catalog audit` (`--project --packages --threshold 0-100 --format xlsx|json --output`); progress is cosmetic because the audit runs synchronously.
- Layout facts were read from `src/audit/excelReporter.ts` and confirmed by executing the snapshot reporter on a synthetic result (exceljs 4.4.0, scratch only, not part of the repo); anything not verifiable is marked `unclear:`.

### 1. Workbook overview

#### 1.1 Entry points and file name patterns

| Entry point | Default file name | Notes | Source |
| --- | --- | --- | --- |
| VS Code Audit tab, "Export Excel Report" | `dept-aem-audit-YYYYMMDD.xlsx` (local date, no dashes), default folder = first workspace folder | Save dialog title `Save DEPT Audit Report`, filter `Excel Workbook` (`xlsx`). Report is built from the last audit run kept in memory. | `src/webview/catalogTabs/auditTab.ts#handleExportExcel`, `src/utils/webviewHelpers.ts#dateStamp` |
| CLI `aem-catalog audit` | `aem-component-audit-YYYY-MM-DD.xlsx` (UTC date from `toISOString`, with dashes), resolved against the current directory | Parent folders are created. Prints `Audit report written to <absolute path>`. | `src/cli.ts#auditMain` |
| CLI `--format json` | none (stdout) or `--output` | JSON view of the result, not a workbook (see 6.6). | `src/cli.ts#auditMain`, `src/audit/auditJson.ts#auditToJson` |
| `auditCommand` QuickPick flow | `aem-component-audit-YYYYMMDD.xlsx` in the project root | Not wired to any command (extension opens the Audit tab instead). See 6.8. | `src/commands/audit.ts#auditCommand`, `src/extension.ts` |

All paths call the single writer `generateExcelReport(result, outputPath)` in `src/audit/excelReporter.ts`.

#### 1.2 Workbook properties

- Creator `DEPT — AEM Component Audit`, company `DEPT`, created and modified = time of export (`src/audit/excelReporter.ts#generateExcelReport`).
- No defined names, no document protection, no hyperlinks, no formulas, no images.

#### 1.3 Sheets, in workbook order

Sheets are added in this order by `generateExcelReport`. A continuation sheet `<name> (N)` is inserted directly after its parent.

| # | Sheet name (verbatim) | Present when | Purpose (Cover "Report Contents" text where one exists) | Builder |
| --- | --- | --- | --- | --- |
| 1 | `Cover` | always | Title page, metadata, project list, table of contents, warnings | `addCoverSheet` |
| 2 | `Executive Summary` | always | `KPI metrics, classification breakdown, technical analysis` | `addExecutiveSummary` |
| 3 | `Component Inventory` | always | `Full component matrix: dialogs, models, rendering, usage, compatibility flags` | `addComponentInventory` |
| 4 | `Classification Detail` | always | `Proxy chain resolution and OOTB mapping` | `addClassificationSheet` |
| 5 | `Duplicate Analysis` | always | `Normalised similarity detection with the component to keep and how to fix it` | `addDuplicateSheet` |
| 6 | `Usage Analysis` | always (values `n/a` without content) | `Per-component instances, pages, templates and fragments (needs content packages)` | `addUsageSheet` |
| 7 | `Component-Page Map` | content analysed | `Every page, template and fragment each component is used in` | `addComponentPageMap` |
| 8 | `Pages` | content analysed | `Page inventory: template, components, fragments, unresolved components` | `addPagesSheet` |
| 9 | `Templates` | content analysed, OR no content but at least one template was found in the project | `Editable and static templates, their components and policies, used and unused` | `addTemplatesSheet` |
| 10 | `Experience Fragments` | content analysed | `Fragments, variants, where they are used, unused fragments` | `addExperienceFragmentsSheet` |
| 11 | `Content Fragments` | content analysed | `Fragments by model, where they are referenced, unreferenced fragments` | `addContentFragmentsSheet` |
| 12 | `Unresolved References` | content analysed | `Resource types and templates used by content but not defined, legacy components` | `addUnresolvedSheet` |
| alt | `Page-Level Analysis` | NO content analysed (replaces 7, 8, 10, 11, 12; `Templates` follows it only if templates exist) | "What is missing / How to enable" table (not listed on the Cover) | `addContentSheets` |
| 13 | `Cross-Site Reuse` | always | `Cross-site component overlap analysis` | `addCrossSiteSheet` |
| 14 | `Recommendations` | always | `Prioritized action items by impact level` | `addRecommendationsSheet` |

"Content analysed" means `result.content.available === true`, which is true only if the packages produced at least one JCR node (`src/audit/contentAnalyzer.ts#analyzeContent`). Packages supplied but empty or unreadable gives `available = false`.

Resulting sheet counts: with content 14; without content 9 (10 if project templates exist), before any `(N)` continuation sheets.

#### 1.4 Who reads it

unclear: no audience is named in the code. Stated in the workbook: Cover subtitle `Enterprise Component Analysis & Recommendations Report`, Cover footer `Confidential — Prepared by DEPT for internal use only`. README frames it as a tech audit for migration readiness and consolidation (`README.md` "Component audit"). Inference from content, not from code: summary-level sheets (`Cover`, `Executive Summary`, `Recommendations`, `Cross-Site Reuse`, `Duplicate Analysis`) suit architects/leads; row-level sheets (`Component Inventory`, `Usage Analysis`, `Pages`, `Templates`, fragments, `Unresolved References`) suit developers doing migration and clean-up.

#### 1.5 Data consumed

`AuditResult` (`src/audit/types.ts#AuditResult`): `projects`, `components`, `duplicates`, `crossSiteReuse`, `usage` (Map resourceType to `UsageRecord`), `usageCoverage`, `contentPackageMeta`, `content` (`ContentAnalysis`), `summary`, `recommendations`, `generatedAt`. The reporter only formats; it computes a few derived labels (usage status labels, reconciliation note, template name lookup) but no analysis.

### 2. Sheet by sheet

#### 2.0 Shared rules (referenced by every sheet below)

**Banner (all sheets except `Cover`)** (`addSheetBanner`): row 1 black bar (height 4, black fill across all columns); row 2 title (bold 14, black, height 24, merged `A:<last col>`); row 3 subtitle (size 10, grey `888888`, merged `A:<last col>`). On `Executive Summary` the title is `Executive Summary` and the subtitle is `AEM Component Tech Audit`. On `Component Inventory` the subtitle is `<N> components across <totalSites> site(s)`.

**Footer (all sheets except `Cover`)** (`addSheetFooter`): one blank row, then a merged row `A:<last col>` with `Confidential — Prepared by DEPT` (italic 8, grey), plus print footer `&L&8Confidential — DEPT&C&8Page &P of &N&R&8AEM Component Tech Audit`.

**Grouped table sheet** (`addGroupedTableSheet`, used by 10 sheets): row order is banner (rows 1-3), optional note row (merged `A:last`, bold 10 on light-grey `EEEEEE` fill) + one blank row, header row, data, blank row, footer row. Frozen panes: `ySplit` = header row number (so the banner and note rows are frozen too: 4 frozen rows normally, 6 with a note). Auto filter ref = the header row only (`A<h>:<lastcol><h>`). Run-verified: `Pages` header row 4, data from row 5, filter `A4:O4`; `Templates` with note header row 6, filter `A6:N6`.

**Row grain and span.** One block per entity. A column marked list takes a `string[]`. `span = max(1, longest list length among the entity's list columns)`. The block writes `span` consecutive rows:
- Scalar column: value on the first row, empty string on the rest, then rows `first..last` of that column are merged vertically when `span > 1`. Merge key = the entity block (one merged range per scalar column per entity, never overlapping).
- List column: item `r` goes in row `r`. A list shorter than the span leaves empty unmerged cells below its last item. An EMPTY list writes `—` (U+2014) in the first row of the block, empty below.
- Lists in different columns are independent: item N of column X is not related to item N of column Y, EXCEPT in `Usage Analysis` where the three list columns are index-aligned by construction.
- Merged scalar columns are the ones to the left of / around the list columns (spans listed per sheet below).
- Empty-string cells are real cells with value `""` (run-verified); for POI leave them blank.

**Styling of entity blocks.** Zebra fill per entity (index 0, 2, 4... `F7F7F7`; 1, 3, 5... `FFFFFF`), all rows of one entity share the fill. Every row has a thin bottom border `DDDDDD`. Body font Calibri 10 colour `222222`. Every cell: vertical top, wrap text on; centred horizontally if the column is marked centre. Extra styling is applied to the first row cell only (merged master): highlight and classification fills (see section 3).

**Sheet splitting.** Before writing an entity: if `dataRows > 0 && dataRows + span > 1,000,000`, close the current sheet (blank row + footer + print setup) and open `<name> (2)` (then `(3)`...). The new sheet gets title text `<name> (N)`, subtitle `<subtitle> (continued)`, the same note row, header, frozen pane and filter. An entity is never split across sheets. `dataRows` counts only data rows, not banner, header or footer. (`MAX_SHEET_ROWS = 1_000_000`.)

**Empty entity list.** If there are no entities, one muted-italic row with the sheet's `emptyMessage` is written directly under the header (text in the first cell, not merged).

**Template lookup** (`templateLookup`):
- `forTemplate(path)`: if path non-empty then name = `title || name` of the matching template record, else last path segment, else the path; path = the path. If path empty then name `(none)` and path `(none)`.
- `forPage(pagePath)`: if the page is in `content.pages` then `forTemplate(page.template)`, else name `—` and path `—`.

**Label maps** (`classificationLabel`): `ootb` is `Pure OOTB`; `proxied` is `Proxied (Pure)`; `proxied-customized` is `Proxied + Customized`; `custom` is `Pure Custom`; unknown keys pass through. `boolIcon`: true is `✓` (U+2713), false is `—` (U+2014). `usageStatusLabel`: status `used` then `Heavy` if instances >= 10, `Moderate` if >= 3, else `Light`; `indirect` then `Via proxies`; `unused` then `UNUSED`; anything else (`unknown`) then `n/a`. `formatRecommendation`: `merge` is `Merge into shared library`; `keep-separate` is `Keep separate (reviewed)`; `remove-duplicate` is `Remove duplicate`.

**Empty-value markers.** `—` (empty list, empty optional scalar such as Lang, Last Modified, Replication, Model, Page Component, Status, Template Type, and boolean false); `(none)` (page with no template, in Template Name and Template Path); `n/a` (usage figures when no content was analysed, and `Pages`/`Usage` of a template with unknown usage); `(not defined in project)` (Component-Page Map component title); `(ungrouped)` (Executive Summary group with empty name); blank (`""`) for empty raw strings in `Component Inventory`, `Classification Detail`, `Usage Analysis` scalar columns (Super Type, OOTB Base, Model Class, Description, Version Hint, Title, Group) and for `Keep`/`How To Fix` without value.

**Dates** are not Excel dates: `Last Modified` is the raw JCR property string (type prefix such as `{Date}` removed by `src/audit/jcrPaths.ts#stripTypePrefix`), and `Report Date` / `Generated At` on the Cover are text.

**Numbers vs text.** Counts are numeric cells. Percentages in `Executive Summary` are TEXT (`"50%"`); `Similarity %` on `Duplicate Analysis` and `Cross-Site Reuse` is a NUMBER (e.g. `100`). `Migration Readiness Score` is text (`"100%"`). Cover metadata counts are text.

**Row order of every sheet** is stated per sheet; sorting uses JavaScript `localeCompare` with the runtime default locale (culture-aware, not code-point order) and default `Array.sort()` (UTF-16 code unit order) where noted.

#### 2.1 `Cover`

Columns: widths A 5, B 55, C 30, D 20, E 5. No banner, no footer row from `addSheetFooter`, no frozen panes, no filter, no merges, no print footer. Print setup portrait, fit to 1 page wide.

Row sequence (run-verified):

| Rows | Content |
| --- | --- |
| 1-3 | blank, black fill A:E |
| 4 | black fill A:E; B4 `DEPT` (bold 28, white, vertically middle) |
| 5 | black fill A:E; B5 `Technology & Digital Transformation` (size 12 italic, grey `888888`) |
| 6-7 | blank, black fill A:E |
| 8 | blank |
| 9 | B9 `AEM Component Tech Audit` (bold 24, black) |
| 10 | B10 `Enterprise Component Analysis & Recommendations Report` (size 13, grey) |
| 11-12 | blank |
| 13-18 | metadata, label in B (bold 10 grey), value in C (10, `222222`), all values are TEXT cells |
| 19 | blank |
| 20 | B `Projects Included` (bold 12) |
| 21... | one row per project: B `<artifactId>` (bold 10), C `<AEMaaCS or AEM AMS> — <groupId>:<version>` (muted 9 grey) |
| then 2 blanks | |
| then | B `Report Contents` (bold 12), then 13 rows (B bold name, C muted description) listing the 13 sheets of the "with content" set in this order: Executive Summary, Component Inventory, Classification Detail, Duplicate Analysis, Usage Analysis, Component-Page Map, Pages, Templates, Experience Fragments, Content Fragments, Unresolved References, Cross-Site Reuse, Recommendations (descriptions as in 1.3) |
| then, only if warnings exist | blank, B `Analysis Warnings` (bold 12), one row per warning in B (muted, NOT truncated, not merged, not wrapped) |
| last | blank, then B `Confidential — Prepared by DEPT for internal use only` (size 9 italic grey) |

Metadata rows (label / value, source):
- `Report Date`: today, formatted en-US long (e.g. `November 19, 2026`) at export time, not audit time (`new Date().toLocaleDateString('en-US', {year:'numeric', month:'long', day:'numeric'})`).
- `Generated At`: `result.generatedAt` (ISO 8601 UTC string from the audit run).
- `Projects Analyzed`: `projects.length`.
- `Total Components`: `summary.totalComponents`.
- `Platforms`: distinct of `AEMaaCS` (platform `aemaacs`) or `AEM AMS` (anything else), in project order, joined `, `.
- `Content Analysis`: if available `<pages> page(s), <templates> template(s), <XF> XF, <CF> CF`, else `Not performed — no content packages provided (component analysis only)`.

Quirk: the Report Contents list is static, so in no-content mode it still lists the six content sheets and omits `Page-Level Analysis`; continuation sheets are never listed.

#### 2.2 `Executive Summary`

Widths A 38, B 18, C 14, D 28, E 22. Banner over A:E, frozen `ySplit` 3 (banner only), no autofilter. Section headers (`addSectionHeader`) are merged A:E, bold 12, height 22, fill `EEEEEE`. Sub-headers (`applySubHeaderRow`): dark-grey `333333` fill, white bold 10, centred, height 22, only on cells that have a value. Data rows: zebra (index reset per table), thin bottom border, body font. Each table is followed by one blank row. Footer (`addSheetFooter`) at the end; portrait, fit to 1 page wide.

Sections in order:

1. `Project Details` (one block per project; label in A bold grey, value in B, thin bottom border, blank row after each block): `Project` (artifactId); `Platform` (`AEM as a Cloud Service` or `AEM AMS (Managed Services)`); `Group ID`; `Version`; `Java Version`.
2. `Key Performance Indicators`: sub-header `Total Components`, `Total Sites`, `Duplicate Pairs`, `Unused Components`, `Recommendations`; one value row (bold 18, black, centred, height 32, zebra index 0): `summary.totalComponents`, `summary.totalSites`, `summary.duplicatePairs`, `summary.unusedComponents` or the text `n/a` when usage analysis was not available, `recommendations.length`.
3. `Classification Breakdown`: sub-header `Classification`, `Count`, `%`, `Assessment` (4 cells). One row per key of `summary.byClassification` in key order (ootb, proxied, proxied-customized, custom): label via `classificationLabel`, count, `<round(count/total*100)>%` text (0 if total is 0; rounded per row so the column may not sum to 100), assessment text below. Cell A takes the classification fill/font (3.2).
   - ootb: `High OOTB utilization — good reuse` if pct > 20 else `Low OOTB usage`
   - proxied: `Proper proxy pattern in use`
   - proxied-customized: `Heavy customization layer — review needed` if pct > 40 else `Moderate customization`
   - custom: `High custom ratio — evaluate consolidation` if pct > 50 else `Acceptable custom component count`
4. `Technical Metrics`: sub-header `Metric`, `Value`, `Notes`. Rows in this order (value column bold):

| Metric | Value | Notes |
| --- | --- | --- |
| `Components with HTL` | `htlComponents` | `Modern rendering (required for AEMaaCS)` |
| `Components with JSP (Legacy)` | `jspComponents` (JSP and no HTL) | `Requires migration for AEMaaCS` if > 0 else `Clean — no legacy JSP` |
| `Components with Sling Model` | `withSlingModel` | `Proper MVC separation` |
| `Core Component Model Overrides` | `withCoreModelOverride` | `Custom Sling Models extending Core` |
| `Core Proxies Using OOTB Model` | `coreProxiesWithoutModelOverride` | `Leveraging out-of-the-box models` |
| `Components with Dialog` | `withDialog` | `Author-configurable components` |
| `Components without Dialog` | `withoutDialog` | `Static or server-side only` |
| `Average Dialog Fields` | `averageDialogFields` | `Dialog complexity indicator` |
| `Duplicate Pairs Found` | `duplicatePairs` | `Consolidation opportunity` if > 0 else `No duplicates detected` |

   Then, if `usageAnalysisAvailable`:

| Metric | Value | Notes |
| --- | --- | --- |
| `Unused Components` | `unusedComponents` | `Cleanup candidates` if > 0 else `All components in use` |
| `Used Components` | `usedComponents` | `Rendered directly in content` |
| `Used Only Through Proxies` | `indirectlyUsedComponents` | `Base components inherited by used components` |
| `Pages Analysed` | `totalPages` | `From content packages` |
| `Templates` | `totalTemplates` | `<unusedTemplates> unused` |
| `Experience Fragments` | `totalExperienceFragments` | `<unusedExperienceFragments> unreferenced` |
| `Content Fragments` | `totalContentFragments` | `<unusedContentFragments> unreferenced` |
| `Unresolved Resource Types` | `unresolvedResourceTypes` (kind `unresolved` only, legacy excluded) | `Content points at undefined components` if > 0 else `None` |

   else one row: `Usage Analysis` / `Not performed` / `Provide content packages for usage, page, template, XF and CF analysis`.
   Then always: `Classic UI Dialogs` / `classicDialogComponents` / `Not supported on AEMaaCS` if > 0 else `None`; `OOTB Overlays under /apps` / `overlayComponents` / `Upgrade and AEMaaCS risk` if > 0 else `None`; `Dialogs Inherited From Super Type` / `dialogInheritedComponents` / `Not flagged as missing a dialog`.
   Then conditionally: `Content Packages Analyzed` / `contentPackagesAnalyzed` / `Source for usage data` (only if > 0; this is the number of package PATHS supplied, not packages read); `Migration Readiness Score` / `<n>%` text / `Excellent` (>= 90), `Good — some work needed` (>= 70), else `Significant migration effort required` (only if non-null, i.e. at least one AMS project; `summary.migrationReadiness` = share of components that are not JSP-only).
5. `Components by Site`: sub-header `Site`, `Components`, `% of Total`; rows from `summary.bySite` sorted by count descending (ties keep object order); percent text rounded.
6. `Components by Group`: sub-header `Component Group`, `Count`, `% of Total`; from `summary.byGroup`, count descending; empty group name shown `(ungrouped)`.
7. `Usage Coverage Summary` (only if `usageCoverage` non-empty): if usage analysis was not available, first a muted italic note row `No content packages provided — page, template, fragment and usage analysis was skipped.` and a blank row (note is in column A, not merged). Sub-header `Project`, `Sites`, `Coverage Status`, `Covered Sites / Pages`, `Missing Sites`. One row per project:
   - `Project` = artifactId (bold); `Sites` = project's sites joined `, `.
   - `Coverage Status`: `No Packages` if usage analysis not available; else `Missing` (no covered site), `Partial` (some covered, some not), `Full`. `Missing`/`No Packages` cell = black fill, white bold; `Partial` = `555555` fill, white bold; `Full` = bold on zebra fill; always centred.
   - `Covered Sites / Pages` = covered sites joined `, ` then ` (<totalPagesFound> pages)`, or `—`.
   - `Missing Sites` = uncovered sites joined `, `, or `—`.
   Here a multi-valued field IS a comma-joined single cell (not one item per row).

Sources: `src/audit/excelReporter.ts#addExecutiveSummary`, `src/audit/auditEngine.ts#buildSummary`, `#buildUsageCoverage`.

#### 2.3 `Component Inventory`

Not a grouped sheet: one row per component, no merges, no list columns, no wrap/alignment set on data cells. Banner A:AE (31 columns), header row 4 (black), data from row 5, frozen `ySplit` 4, filter `A4:AE4`. Row order = `result.components` order: site ascending then name ascending (`src/audit/auditEngine.ts#runAudit`, `localeCompare`). Zebra by row, body font. No empty-state row when there are no components (header, blank row, footer). Print landscape.

Styling exceptions: column 5 (`Classification`) gets the classification fill (3.2); column 20 (`Usage Count`) is bold black if `usageKnown && usageCount === 0`; column 14 (`JSP`) is bold black if `hasJsp && !hasHtl`.

Columns (header verbatim, width, value):

| # | Header | Width | Value |
| --- | --- | --- | --- |
| 1 | `Resource Type` | 42 | `resourceType` |
| 2 | `Title` | 22 | `title` |
| 3 | `Site` | 14 | `site` |
| 4 | `Group` | 22 | `group` |
| 5 | `Classification` | 20 | `classificationLabel(classification)` |
| 6 | `Super Type` | 38 | `superType` |
| 7 | `OOTB Base` | 32 | `ootbBase` |
| 8 | `Dialog` | 8 | `✓` / `—` from `hasDialog` |
| 9 | `Dialog Fields` | 11 | `dialogFieldCount` (number) |
| 10 | `Dialog Tabs` | 10 | `dialogTabCount` (number) |
| 11 | `Edit Config` | 10 | `✓` / `—` from `hasEditConfig` |
| 12 | `Design Dialog` | 12 | `hasDesignDialog` |
| 13 | `HTL` | 7 | `hasHtl` |
| 14 | `JSP` | 7 | `hasJsp` |
| 15 | `Sling Model` | 10 | `hasSlingModel` |
| 16 | `Core Model Override` | 16 | `coreModelOverride` |
| 17 | `Model Class` | 38 | `modelClass` |
| 18 | `Client Lib` | 10 | `hasClientLib` |
| 19 | `README` | 8 | `hasReadme` |
| 20 | `Usage Count` | 11 | `usageCount` if `usageKnown` else `n/a` |
| 21 | `Description` | 38 | `description` (full text) |
| 22 | `Usage Status` | 13 | `usageStatusLabel` |
| 23 | `Pages` | 8 | `pageCount` or `n/a` |
| 24 | `Templates` | 10 | `templateUsageCount` or `n/a` |
| 25 | `Fragments` | 10 | `xfUsageCount` or `n/a` |
| 26 | `Via Proxies` | 11 | `indirectUsageCount` or `n/a` |
| 27 | `Dialog Inherited` | 14 | `dialogInherited` |
| 28 | `Classic Dialog` | 12 | `hasClassicDialog` |
| 29 | `Policy Allowed` | 13 | `policyAllowed` |
| 30 | `OOTB Overlay` | 12 | `isOverlay` |
| 31 | `Version Hint` | 46 | `coreVersionHint` |

Note the column order is odd (`Usage Count` before `Description`); keep it verbatim.

#### 2.4 `Classification Detail`

Grouped sheet. Entity = one component (`result.components`, same order as 2.3). Tab colour `777777`. Subtitle: `Component proxy chain resolution and OOTB mapping (one customization / super type per row, in order)`. Empty message `No components found.` No note row.

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Resource Type` | 42 | no | | `resourceType` |
| 2 | `Title` | 22 | no | | `title` |
| 3 | `Site` | 14 | no | | `site` |
| 4 | `Classification` | 22 | no | | `classificationLabel` (first-row cell takes the classification fill) |
| 5 | `OOTB Base` | 36 | no | | `ootbBase` |
| 6 | `Detail` | 48 | no | | `classificationDetail` |
| 7 | `Customizations` | 38 | yes | | `customizations` (engine order) |
| 8 | `Super Type Chain` | 56 | yes | | `superTypeChain` (nearest super type first) |

Merges: columns A-F over the block span; G and H are independent lists. The classification style is looked up by `(resourceType, site)` of the first matching component, so two components with the same pair would get the first one's colour.

#### 2.5 `Duplicate Analysis`

Grouped sheet. Entity = one duplicate pair. Tab `999999`. Subtitle `<N> pair(s). Site names, titles and group are ignored when comparing, so renamed copies of the same code score 100%.` Empty message `No duplicate components detected with the configured threshold.` Row order = engine order: similarity descending, then `componentA`, then `componentB` (`src/audit/duplicateDetector.ts#detectDuplicates`).

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Component A` | 42 | no | | `componentA` (resource type) |
| 2 | `Site A` | 14 | no | | `siteA` |
| 3 | `Component B` | 42 | no | | `componentB` |
| 4 | `Site B` | 14 | no | | `siteB` |
| 5 | `Similarity %` | 14 | no | centre | `similarity` (number 0-100) |
| 6 | `Recommendation` | 22 | no | | `formatRecommendation` (bold) |
| 7 | `Scope` | 12 | no | | `Same site` if `scope === 'same-site'` else `Cross-site` |
| 8 | `Kind` | 8 | no | | `Exact` if `kind === 'exact'` else `Near` |
| 9 | `Usage A` | 9 | no | centre | `usageA ?? 0`, or `n/a` if no usage analysis |
| 10 | `Usage B` | 9 | no | centre | `usageB ?? 0`, or `n/a` |
| 11 | `Keep` | 42 | no | | `canonical` or blank |
| 12 | `How To Fix` | 70 | no | | `remediation` or blank |
| 13 | `Matching Files` | 38 | yes | | `matchingFiles` (alphabetical) |
| 14 | `Differing Files` | 38 | yes | | `differingFiles` (alphabetical) |

Merges A-L. Similarity cell: `100` = black fill, white bold 11; `>= 80` = `DDDDDD` fill, dark bold 11; below 80 = dark bold 11 on zebra.

Quirk: for near duplicates the engine writes `How To Fix` as `Differs in: <first 4 differing files>[, …]. ...`, so this one cell lists at most 4 files plus `…`; nothing is lost because `Differing Files` carries every file (`src/audit/auditEngine.ts#annotateDuplicates`).

#### 2.6 `Usage Analysis`

Grouped sheet. Entity = one component, all components. Tab `AAAAAA`. Subtitle: with content `<usedComponents> used, <indirectlyUsedComponents> used via proxies, <unusedComponents> unused component(s)`, then appended ` | <n> project(s) missing content packages` if any project has no covered site and ` | <n> project(s) with partial coverage` if any is partial; without content `Usage analysis not performed: no content packages were provided`.

Note row (merged A:M, bold on `EEEEEE`, followed by a blank row): without content `Provide AEM content packages (zip, folder of zips, or unzipped jcr_root) to see which pages, templates and fragments use each component.`; with content and missing projects `Note: content not found for sites of: <artifactIds joined ", ">. Usage for these projects may be incomplete.`; otherwise no note row (header then at row 4).

Row order: `usageCount` descending, then `resourceType` ascending (`localeCompare`). Empty message `No components found.`

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Resource Type` | 42 | no | | `resourceType` |
| 2 | `Title` | 22 | no | | `title` |
| 3 | `Site` | 14 | no | | `site` |
| 4 | `Classification` | 20 | no | | `classificationLabel` |
| 5 | `Instances` | 11 | no | centre | `usageCount`, `n/a` without content (bold) |
| 6 | `Pages` | 8 | no | centre | `pageCount` or `n/a` |
| 7 | `Templates` | 10 | no | centre | `templateUsageCount` or `n/a` |
| 8 | `Fragments` | 10 | no | centre | `xfUsageCount` or `n/a` |
| 9 | `Via Proxies` | 11 | no | centre | `indirectUsageCount` or `n/a` |
| 10 | `Status` | 14 | no | centre | `usageStatusLabel`; `UNUSED` gets black fill, white bold |
| 11 | `Used On Pages` | 64 | yes | | `usagePages` (scan order, not sorted) |
| 12 | `Page Template Name` | 30 | yes | | per page: `templateLookup.forPage(page).name` |
| 13 | `Page Template Path` | 56 | yes | | per page: `forPage(page).path` |

Merges A-J. Columns K, L, M are parallel lists with the same length (row N of each describes the same page). An unused component writes `—` in all three on its single row.

If the engine option `includeUsagePages` were false, `usagePages` would be empty and K-M would show `—` for every component; no UI or CLI switch exposes it (always true).

#### 2.7 `Component-Page Map`

Only with content. Grouped sheet but with NO list columns, so every row has span 1 and nothing is merged: the Resource Type, Component and Classification are repeated on every row. Tab `AAAAAA`. Subtitle `<rows> usage location(s). Filter by resource type to see every page that renders a component, and the template each page uses.` Empty message `No component usage found in the supplied content.`

Entities: every `UsageRecord` in `result.usage`, sorted by `resourceType` ascending (`localeCompare`), including core/OOTB and unresolved resource types. For each record, rows in this order: its pages (in scan order), then its templates, then its Experience Fragments.

| # | Header | Width | Value |
| --- | --- | --- | --- |
| 1 | `Resource Type` | 46 | `record.resourceType` |
| 2 | `Component` | 26 | project component `title`, or `(not defined in project)` |
| 3 | `Classification` | 20 | `classificationLabel`, or `—` if not a project component |
| 4 | `Used In` | 20 | `Page`, `Template` or `Experience Fragment` |
| 5 | `Path` | 80 | the page / template / XF path |
| 6 | `Template Name` | 30 | for `Page` rows `forPage(path).name`; for `Template` rows `forTemplate(path).name` (the template itself); for XF rows `—` |
| 7 | `Template Path` | 62 | same, path |

Splits onto `Component-Page Map (2)` ... at 1,000,000 data rows (this sheet is the one that overflows first on large content; CHANGELOG notes a previous 200,000-row cap was removed).

#### 2.8 `Pages`

Only with content. Entity = one page (`content.pages`, sorted by page path with `localeCompare`; XF variant pages and DAM assets are not pages). Tab `2F2F2F`. Subtitle `<pages> page(s) across <number of keys in contentPackageMeta.sitePageCounts> site root(s)`. Empty message `No pages found in the supplied content.`

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Page` | 56 | no | | `path` |
| 2 | `Title` | 28 | no | | `title` (jcr:title, may be blank) |
| 3 | `Site` | 16 | no | | `site` (first segment under `/content/`) |
| 4 | `Lang` | 8 | no | centre | `language` or `—` (first path segment that looks like a locale) |
| 5 | `Template Name` | 30 | no | | `forTemplate(page.template).name` (template title, else last path segment, else `(none)`) |
| 6 | `Template Path` | 56 | no | | `page.template` (the `cq:template` value) or `(none)` |
| 7 | `Page Component` | 44 | no | | `resourceType` (normalised) or `—` |
| 8 | `Instances` | 11 | no | centre | `componentCount` (number of component nodes on the page) |
| 9 | `Unique Components` | 12 | no | centre | `components.length` |
| 10 | `Components` | 52 | yes | | resource types on the page (sorted) |
| 11 | `Experience Fragments` | 52 | yes | | XF roots referenced (sorted) |
| 12 | `Content Fragments` | 52 | yes | | CF paths referenced (sorted) |
| 13 | `Unresolved Components` | 52 | yes | | unresolved (not legacy) resource types on the page (sorted) |
| 14 | `Last Modified` | 22 | no | | `cq:lastModified` string or `—` |
| 15 | `Replication` | 12 | no | centre | `cq:lastReplicationAction` or `—` |

Merges A-I and N-O (`Last Modified`, `Replication`) over the block span; J-M independent lists. `span` = the longest of the four lists. Run-verified: a page with 3 components, 1 XF writes 3 rows, A-I and N-O merged `5:7`.

#### 2.9 `Templates`

Present with content, or without content when `content.templates` is non-empty. Entity = one template (`content.templates`, sorted by path with `localeCompare`; editable templates under `/conf/**/settings/wcm/templates/*` and static templates under `/apps/**/templates/*`, from the project and from the packages). Tab `2F2F2F`. Subtitle `<n> template(s), <x>` where x is `<unusedTemplates> unused` with content or `usage unknown (no content packages)` without. Empty message `No templates found. Include /conf in the project or content package.`

Note row (only with content; repeated on continuation sheets), the reconciliation of the page total:
`Pages by template: <matched> on templates listed here + <unresolvedPages> on templates not in the supplied content (see Unresolved References) + <noTemplate> with no template = <sum> of <content.pages.length> pages.`
where `matched` = sum of `usedByPageCount` over listed templates, `unresolvedPages` = sum of `pageCount` over `content.unresolvedTemplates`, `noTemplate` = pages whose `template` is empty. Header is then at row 6 (note row 4, blank row 5).

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Template` | 56 | no | | `path` |
| 2 | `Title` | 26 | no | | `title` (jcr:title, fallback last segment) |
| 3 | `Type` | 16 | no | | `Editable` or `Static (legacy)` |
| 4 | `Status` | 10 | no | centre | `status` or `—` (static templates: `n/a`) |
| 5 | `Template Type` | 40 | no | | `templateType` or `—` |
| 6 | `Pages` | 8 | no | centre | `usedByPageCount`, or `n/a` when usage unknown |
| 7 | `Usage` | 10 | no | centre | `n/a` (unknown), `UNUSED` (0 pages), `Used`; `UNUSED` = black fill, white bold |
| 8 | `Source` | 18 | no | | `Project + package`, `Project` or `Content package` (`origin`) |
| 9 | `Allowed Paths` | 40 | yes | | `allowedPaths` (property order) |
| 10 | `Structure Components` | 52 | yes | | `structureComponents` (sorted) |
| 11 | `Initial Components` | 52 | yes | | `initialComponents` (sorted) |
| 12 | `Policies` | 52 | yes | | `policies` (sorted) |
| 13 | `Experience Fragments` | 52 | yes | | XF referenced by the template (sorted) |
| 14 | `Used By Pages` | 64 | yes | | every page using the template (sorted), one per row |

Merges A-H. The test pins column 7 (`Usage`) holding `UNUSED` and `Used`.

#### 2.10 `Experience Fragments`

Only with content. Entity = one fragment root (`/content/experience-fragments/<site>/...`, variants roll up to the root), sorted by path. Tab `888888`. Subtitle `<n> fragment(s), <unusedExperienceFragments> unreferenced`. Empty message `No Experience Fragments found. Include /content/experience-fragments in the package.`

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Experience Fragment` | 56 | no | | `path` |
| 2 | `Title` | 26 | no | | `title` |
| 3 | `Site` | 16 | no | | `site` |
| 4 | `Variants` | 9 | no | centre | `variants.length` |
| 5 | `Pages` | 8 | no | centre | `usedOnPages.length` |
| 6 | `Templates` | 10 | no | centre | `usedInTemplates.length` |
| 7 | `In Fragments` | 11 | no | centre | `usedInFragments.length` |
| 8 | `Status` | 12 | no | centre | `UNUSED` if the three used-by lists are all empty, else `Used` (`UNUSED` highlighted black/white) |
| 9 | `Last Modified` | 22 | no | | `lastModified` or `—` |
| 10 | `Variant Paths` | 56 | yes | | `variants` (sorted) |
| 11 | `Components` | 52 | yes | | `components` (sorted) |
| 12 | `Content Fragments` | 52 | yes | | `contentFragments` (insertion order) |
| 13 | `Used On Pages` | 64 | yes | | `usedOnPages` (scan order) |
| 14 | `Used In Templates` | 56 | yes | | `usedInTemplates` |
| 15 | `Used In Fragments` | 56 | yes | | `usedInFragments` |

Merges A-I.

#### 2.11 `Content Fragments`

Only with content. Entity = one content fragment (DAM asset flagged as fragment), sorted by path. Tab `888888`. Subtitle `<n> fragment(s), <unusedContentFragments> not referenced by pages, templates or fragments (may still be consumed headlessly)`. Empty message `No Content Fragments found. Include /content/dam in the package.`

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Content Fragment` | 62 | no | | `path` |
| 2 | `Title` | 26 | no | | `title` |
| 3 | `Model` | 46 | no | | `model` (`cq:model` path) or `—` |
| 4 | `Site` | 16 | no | | `site` (first segment under `/content/dam/`) |
| 5 | `Pages` | 8 | no | centre | `usedOnPages.length` |
| 6 | `Templates` | 10 | no | centre | `usedInTemplates.length` |
| 7 | `In Fragments` | 11 | no | centre | `usedInFragments.length` |
| 8 | `Status` | 16 | no | centre | `NOT REFERENCED` (highlighted black/white) or `Referenced` |
| 9 | `Last Modified` | 22 | no | | `lastModified` or `—` |
| 10 | `Used On Pages` | 64 | yes | | `usedOnPages` |
| 11 | `Used In Templates` | 56 | yes | | `usedInTemplates` |
| 12 | `Used In Fragments` | 56 | yes | | `usedInFragments` |

Merges A-I.

Extra block (quirk, run-verified): if `content.contentFragmentModels` is non-empty, AFTER the footer rows of the LAST continuation sheet the code appends a blank row, a section header `Content Fragment Models` (merged only `A:J`, although the sheet has 12 columns), a sub-header `Model` / `Title` / `Fragments` (columns A-C), then one zebra row per model: model path, title, `fragmentCount`. Models are sorted by path. This block is outside the autofilter and is not counted against the 1,000,000-row cap.

#### 2.12 `Unresolved References`

Only with content. Entity = one unresolved item. Tab `2F2F2F`. Subtitle `<n> resource type(s) and <m> template(s) referenced by content but not defined`. Empty message `Every resource type and template used by the content is defined.`

Rows: first all `unresolvedResourceTypes` (engine order: instance count descending, then resource type), then all `unresolvedTemplates` (page count descending).

| # | Header | Width | List | Align | Resource-type rows | Template rows |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | `Resource Type / Template` | 62 | no | | resource type | template path (`cq:template` value) |
| 2 | `Finding` | 34 | no | | `Deprecated foundation component` (kind `legacy`) or `Component not defined in project` (kind `unresolved`; black/white highlight) | `Template not provided` |
| 3 | `Instances` | 11 | no | centre | `count` (number) | `—` (text) |
| 4 | `Pages` | 8 | no | centre | `pageCount` | `pageCount` |
| 5 | `Used On Pages` | 80 | yes | | every page (sorted) | every page using the template (scan order, not sorted) |

Merges A-D. For resource types the "pages" can include Experience Fragment roots (components found inside XF variants are noted against the fragment root). Highlight is the exact-string match on `Component not defined in project`.

#### 2.13 `Page-Level Analysis` (no content only)

Uses the plain table layout (`addTableSheet`), not the grouped one: banner (title `Page-Level Analysis`, subtitle `Not performed: no content packages were provided`), header, frozen, filter, no wrap (only `vertical: top`), zebra rows, footer. Tab `2F2F2F`. Widths 70 and 90. Columns `What is missing` / `How to enable`. Four rows, verbatim:

| What is missing | How to enable |
| --- | --- |
| `Pages, component-to-page mapping` | `Export /content from Author as a package (or use an unzipped jcr_root) and select it in the audit.` |
| `Experience Fragments` | `Include /content/experience-fragments in the package.` |
| `Content Fragments and models` | `Include /content/dam (fragments) and /conf/*/settings/dam/cfm/models in the package.` |
| `Template usage` | `Include /conf and the page tree; templates defined in the project are still listed on the Templates sheet.` |

#### 2.14 `Cross-Site Reuse`

Grouped. Entity = one component base name (version folders such as `v2` stripped) present in two or more sites. Tab `666666`. Subtitle `Component overlap analysis across sites`. Empty message `No cross-site component reuse detected.` Row order: site count descending, then name (`src/audit/auditEngine.ts#buildCrossSiteReuse`).

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `Component Name` | 26 | no | | `leafName` |
| 2 | `Site Count` | 12 | no | centre | `sites.length` |
| 3 | `Identical?` | 12 | no | centre | `Yes` / `No` (`Yes` highlighted black/white) |
| 4 | `Similarity %` | 14 | no | centre | `similarity` (number) |
| 5 | `Action` | 30 | no | | `Consolidate into shared library` if identical; `Evaluate merge` if similarity >= 80; else `Keep separate` |
| 6 | `Sites` | 38 | yes | | `sites` (discovery order: the engine builds this before it sorts components, so it is NOT alphabetical) |
| 7 | `Differences` | 48 | yes | | `differences` (alphabetical file names) |

Merges A-E.

#### 2.15 `Recommendations`

Grouped. Entity = one recommendation. Tab `444444`. Subtitle `<n> prioritized action items`. Empty message `No actionable recommendations at this time.` Order: impact high, medium, low; ties in generation order (`src/audit/auditEngine.ts#generateRecommendations`).

| # | Header | Width | List | Align | Value |
| --- | --- | --- | --- | --- | --- |
| 1 | `#` | 6 | no | centre | 1-based position in the sorted list |
| 2 | `Category` | 18 | no | | category with first letter upper-cased (`Consolidation`, `Cleanup`, `Migration`, `Governance`, `Performance`, `Content`, `Compatibility`) |
| 3 | `Impact` | 10 | no | centre | `HIGH` / `MEDIUM` / `LOW`; fill black / `333333` / `DDDDDD`, font white / white / dark, bold |
| 4 | `Finding` | 48 | no | | finding text |
| 5 | `Recommendation` | 58 | no | | recommendation text |
| 6 | `Component Count` | 14 | no | centre | `affectedComponents.length` |
| 7 | `Affected Components` | 62 | yes | | `affectedComponents` in generation order (scan order); items are resource types, template paths, page paths, fragment paths or component base names depending on the finding, despite the column name |

Merges A-F.

### 3. Formatting

#### 3.1 Palette and fonts

Palette (`BRAND`, ARGB): black `FF000000`, darkGray `FF333333`, midDark `FF555555`, white `FFFFFFFF`, offWhite `FFF7F7F7`, lightGray `FFEEEEEE`, midGray `FFDDDDDD`, textGray `FF888888`, textDark `FF222222`.

| Element | Fill | Font |
| --- | --- | --- |
| Column header row | black | Calibri 10 bold white; centred, vertically middle, wrap; bottom border medium black; height 28 |
| Sub-header row (Executive Summary tables) | `333333` | Calibri 10 bold white; centred, vertically middle; height 22 |
| Section header (Executive Summary) | `EEEEEE` on cell A (merged A:E) | Calibri 12 bold black; height 22 |
| Banner title | none | Calibri 14 bold black; height 24 |
| Banner subtitle | none | Calibri 10 grey `888888` |
| Banner bar | black | height 4 |
| Zebra data rows | `F7F7F7` (even entity) / `FFFFFF` (odd) | Calibri 10, `222222`; thin bottom border `DDDDDD` |
| Muted text (notes, TOC descriptions, warnings) | none | Calibri 9 grey `888888` (italic for empty-state rows) |
| Note row (grouped sheets) | `EEEEEE` | Calibri 10 bold `222222` |
| Footer row | none | Calibri 8 italic grey |

#### 3.2 Colour rules (static, computed at write time; there is NO conditional formatting)

- Classification cell (Executive Summary col A, Component Inventory col 5, Classification Detail col 4; bold 10): `ootb` fill `EEEEEE` font `222222`; `proxied` fill `CCCCCC` font `222222`; `proxied-customized` fill `555555` font white; `custom` fill black font white.
- Highlight cells (first row of the entity, black fill, white bold 10): `Usage Analysis` `Status`=`UNUSED`; `Templates` `Usage`=`UNUSED`; `Experience Fragments` `Status`=`UNUSED`; `Content Fragments` `Status`=`NOT REFERENCED`; `Cross-Site Reuse` `Identical?`=`Yes`; `Unresolved References` `Finding`=`Component not defined in project`; Executive Summary coverage `Missing`/`No Packages`.
- `Duplicate Analysis` similarity: 100 black/white bold 11; >= 80 `DDDDDD` fill bold 11; else bold 11. `Recommendation` text bold.
- `Recommendations` impact fill: see 2.15.
- `Usage Analysis` `Instances` bold. `Component Inventory` bold black for zero usage and JSP-only.
- Coverage status cell colours: see 2.2 item 7.

Bold-only signals (no fill) carry no information that is not already in the cell text.

#### 3.3 Layout controls

| Control | Value |
| --- | --- |
| Freeze panes | Grouped sheets, `Component Inventory`, `Page-Level Analysis`: rows 1..header frozen (`ySplit` = header row; 4, or 6 with a note row); no column freeze. `Executive Summary`: `ySplit` 3. `Cover`: none. |
| Auto filter | Header row range only, `A<h>:<lastcol><h>` (e.g. `A4:AE4`). None on `Cover`, `Executive Summary`. |
| Column widths | Fixed per column as listed in 2.x (character units); no auto-fit. |
| Wrapping | Grouped sheets: every data cell wrap on, vertical top. `Component Inventory` and `Page-Level Analysis`: no wrap. Header cells always wrap. |
| Row heights | Explicit only for: banner bar 4, title 24, header 28, sub-header 22, section header 22, KPI value row 32. Data rows have no explicit height (left to the application's auto-fit). |
| Number formats | None (General). |
| Conditional formatting / data validation / protection | None. |
| Tab colours (RGB) | `Cover` 000000; `Executive Summary` 333333; `Component Inventory` 555555; `Classification Detail` 777777; `Duplicate Analysis` 999999; `Usage Analysis` and `Component-Page Map` AAAAAA; `Pages`, `Templates`, `Unresolved References`, `Page-Level Analysis` 2F2F2F; `Experience Fragments` and `Content Fragments` 888888; `Cross-Site Reuse` 666666; `Recommendations` 444444. Continuation sheets reuse their parent's colour. |
| Print | Orientation landscape if the sheet has more than 8 columns, else portrait; fit to 1 page wide, any number tall; margins L/R 0.4, T/B 0.5, header/footer 0.3 in. Print footer (all but `Cover`) as in 2.0. |

### 4. Limits handling

- **Cell text limit 32,767 characters:** no code checks or splits anything. Values are paths, names and short sentences; the longest free text is `Description`, `Finding`, `Recommendation`, `How To Fix` and Cover warnings. Run-verified: ExcelJS writes and reads back a 40,000-character cell unchanged, so an oversized value would produce a workbook that violates the Excel limit; what Excel then does on open is `unclear:`.
- **Rows per sheet:** only grouped sheets are protected, by `MAX_SHEET_ROWS = 1,000,000` data rows (below Excel's 1,048,576, leaving room for ~6 banner/header/footer rows). Overflow continues on `<name> (2)`, `(3)`, ... A sheet is only split between entities; one entity with more than 1,048,576 rows would still be written whole (not handled). `Component Inventory` (one row per component), `Cover`, `Executive Summary` and `Page-Level Analysis` have no cap. The `Content Fragment Models` block is appended without a cap. No test exercises splitting.
- **Sheet names:** all names are fixed constants of at most 21 characters (longest `Unresolved References`); with the suffix ` (NN)` the longest is 26 (< 31). No illegal characters (`* ? : \ / [ ]`) appear. No sanitising code exists. Run-verified library behaviour (ExcelJS 4.4.0): a name over 31 characters is silently truncated with a console warning, illegal characters throw, a duplicate name throws. Names are unique by construction (`Templates` is added once, in either branch).
- **Sheet count / file size:** no limits. The whole workbook is held in memory (no streaming writer); `Component-Page Map` is the largest sheet because it is fully denormalised.
- **Performance workaround:** ExcelJS `mergeCells` re-checks every existing merge for overlap (quadratic); `mergeDown` bypasses it by registering merge ranges directly in the worksheet's private merge index after the first public call. Overlap is impossible by construction (one block per entity).

### 5. Invariants and no-data-loss rules

Enforced by code:
- Every list item of every list column appears exactly once, in its own cell. Entity row span = `max(1, longest list)`; rows written per entity = span.
- Data rows on a grouped sheet (excluding banner, note, header, blank, footer) = sum over entities of span, or exactly 1 empty-state row when there are no entities. `Component Inventory` rows = number of components. `Component-Page Map` rows = number of (record, page/template/XF) locations (equals the count in its subtitle).
- Scalar cells of an entity are merged over the whole span; list columns are never merged.
- An empty list is shown as `—` on the first row of the entity, never omitted; an entity is never skipped.
- No `+N more` / `and N more` / ellipsis placeholder is generated by the reporter. (The only ellipsis is in the engine text `How To Fix`, 2.5, whose complete data sits in `Differing Files`.)
- Unknown usage is `n/a`, never `0` (Executive Summary KPI, Inventory, Usage Analysis, Duplicate usage columns, Templates `Pages`/`Usage`); `UNUSED`/`NOT REFERENCED` is only produced when content was analysed (fragment sheets only exist then; template `Usage` is `n/a` otherwise).
- Page total reconciliation on `Templates`: pages on listed templates + pages on templates not supplied + pages with no template = total pages (the note states it; the engine builds both sides from the same `cq:template` values).
- Sheet set depends only on `content.available` (and on templates being present for `Templates` in no-content mode).

Enforced by tests (see 8): list/merge behaviour for `Pages` (30 components, page path merged over 30 rows), all 12 pages listed for one unresolved template, no `+N more` text in any cell of the fixture workbook, template name/path headers, reconciliation note text, sheet presence/absence, `Templates` column 7 values.

#### Known user feedback: where implemented and which test pins it

| # | Feedback | Implemented in | Pinned by | Gaps |
| --- | --- | --- | --- | --- |
| 1 | Never truncate; list of N items = one item per row, parent cells merged vertically; whole workbook | `src/audit/excelReporter.ts#addGroupedTableSheet` (lists, span, `mergeDown`), used by 10 sheets; `MAX_SHEET_ROWS` split; `CHANGELOG.md` 2.3.0 "No more truncated cells in the Excel report" | `test/audit-content.test.ts` "Excel report > never truncates a list: every item gets its own cell and parent cells are merged" (30 components x 12 pages; regex scan of every cell of every sheet; merge master check; 12 unresolved pages) | Test fixture covers `Pages` and `Unresolved References` only; other grouped sheets, sheet splitting and the 32,767 limit are not tested. Executive Summary joins sites with `, ` in one cell (2.2). The webview dashboard still truncates (20/15/5/10 items) with "Export to Excel for the full list". |
| 2 | Pages and Components sheets carry template name and path | `Pages` cols 5-6 (`Template Name`, `Template Path`); `Component-Page Map` cols 6-7; `Usage Analysis` cols 12-13 (`Page Template Name`, `Page Template Path`); lookup `templateLookup`. There is no sheet called `Components`; `Component Inventory` has no template columns. | `test/audit-content.test.ts` "shows template name and path next to pages and reconciles page totals on Templates" (headers only) | Cell values (e.g. `(none)`, `—`) are not asserted. |
| 3 | Templates sheet must show the pages using each template (>5000 pages but none shown) | `Templates` cols `Pages`, `Usage`, `Used By Pages` (list, one page per row) and the reconciliation note; page-to-template matching is the exact `cq:template` string in `src/audit/contentAnalyzer.ts#finalize` (`templateUsers`) | `test/audit-content.test.ts` "shows template name and path..." (note regex `= N of N pages`), "contains page, template and fragment sheets when content is analysed" (`UNUSED` and `Used` in column 7), "content analysis > maps pages, templates, fragments..." (`usedByPageCount` 2 and 0) | The root cause of the original defect is `unclear:` (not identifiable in the snapshot). |
| 4 | `Template not provided` explained; templates in the content package included alongside pages | Explained in four places: `Unresolved References` row with `Finding` = `Template not provided`; engine warning (Cover `Analysis Warnings`, CLI stderr) `<n> template(s) used by <m> page(s) were not found, so their structure and policies are not analysed. Include the /conf/<site> content (templates, policies) in a package, then re-run. They are listed on the Unresolved References sheet.`; Audit-tab guide note (6.3); `Templates` note `(see Unresolved References)`. Package templates are ingested from `/conf/**/settings/wcm/templates/*` and `/apps/**/templates/*` by `src/audit/contentAnalyzer.ts#routeNode` and shown with `Source` = `Content package` or `Project + package`. | `test/audit-content.test.ts` "never truncates a list..." (warning regex `1 template(s) used by 12 page(s) were not found.*/conf/<site>`; template row on `Unresolved References` with 12 pages); `test/webview/auditBrowse.test.ts` (guide text contains `/conf/<site>`, `Templates sheet`) | The literal text `Template not provided` is not asserted by any test; package-origin `Source` values are not asserted. |

### 6. Audit options UI and CLI

#### 6.1 Where it lives (VS Code specific unless noted)

- The audit is the third tab, `Audit`, of the unified webview panel titled `AEM Component Catalog` (tabs `overview`, `configure`, `audit`) (`src/webview/catalogPanel.ts`). Command `aemComponentLibrary.audit`, title `AEM Component Audit: Generate Tech Audit Report (AEMaaCS & AMS)`, icon `$(checklist)`, enabled when `workspaceFolderCount > 0`, also a context-menu item on project nodes of the `aemCL.projects` view (`package.json`, `src/extension.ts`). It opens the Audit tab, preselecting the project it was invoked on.
- Webview to host messages are tagged `tab: 'audit'`; the page never sends a raw path of a project, only the hashed project id (test: `test/security.test.ts`). Project id = first 16 hex characters of SHA-256 of the project root (`src/utils/webviewHelpers.ts#projectId`).
- Everything below about controls is generic UI behaviour that the HTL implementation can copy; the dialogs, `Open Report` and workspace discovery are VS Code specific.

#### 6.2 Projects card

- No AEM project in the workspace: card `aud-noproject` (alert role) with heading `No AEM Projects Found` and text `Open an AEM Project Archetype workspace (AEMaaCS or AMS) to run the tech audit.`; the configuration section is hidden.
- Heading `Projects`, count badge `<selected>/<total> selected`, hint `Select projects to include in the audit. Both AEMaaCS and AEM AMS are supported.`
- Links `Select all` | `Deselect all` (hidden when there are fewer than 2 projects).
- One toggle row per project (checkbox semantics): artifactId, platform badge `AEMaaCS` or `AEM AMS`, detail line `<groupId>:<version> · <n> modules · Java <javaVersion>`.
- Default: ALL projects selected, unless a preselect id matches a project, in which case only that one.
- A "project" is a detected Maven reactor in an open workspace folder (`src/commands/projectSelection.ts#discoverWorkspaceProjects`, sorted by root path). unclear: how a project maps in the AEM-native product.

#### 6.3 Content Packages card

- Heading `Content Packages`, badge `Optional`.
- Hint: `Provide AEM content packages to analyze real usage: which pages, templates, Experience Fragments and Content Fragments use each component. Without them the audit covers components only; usage and page-level sheets are skipped.`
- Switch `Analyze content packages` (role switch, off by default). Turning it on reveals the guide and the picker.
- Guide (verbatim):
  - Title `What to provide`; lead: `Add both packages for each site. Pages tell the audit where components are used; templates tell it how pages are built and which templates are unused.`
  - Table `Package filter` / `What it contains` / `You get in the report`:
    - `/content/<site>` / `Pages, plus Experience Fragments (/content/experience-fragments) and Content Fragments (/content/dam) if included` / `Pages, Component-Page Map, per-component usage, Experience Fragments and Content Fragments sheets`
    - `/conf/<site>` / `Editable templates, policies, Content Fragment models` / `Templates sheet (used and unused templates, structure, policies, pages per template), policy-allowed components`
  - Title `How to get them`; steps: 1 `Open CRX Package Manager on your AEM instance (/crx/packmgr/index.jsp)`; 2 `Create one package with filter /content/<your-site> and another with /conf/<your-site> (or one package with both filters)`; 3 `Build and download the .zip file(s) to your local machine`; 4 `Click Add .zip file(s) below and select all of them`.
  - Note: `Without /conf, pages still show which template they use, but those templates are listed as not provided and unused templates cannot be detected. Without /content, only component analysis is done. If a site has several brands, add each brand’s /conf. Packages zipped inside a wrapping folder and embedded sub-packages are read too.`
- Selected list: empty text `No folders selected.` (sic: the picker selects zip files); each entry shows the path with a `×` remove button (aria-label `Remove <last path segment>`). Duplicate paths (exact string) are ignored when added.
- Button `Add .zip file(s)`; a status line under it shows the per-file notes joined with ` · `.
- Picker (VS Code dialog): files only, multiple selection, filter `AEM content packages` (`zip`), open label `Add Package`, title `Select AEM content package .zip file(s)`, starts in `~/Downloads` if it exists (`src/webview/catalogTabs/auditTab.ts#handleBrowsePackages`). Folders cannot be picked in the UI.
- Per-file note (`describePackagePath`, informational only, never blocks adding): empty input `Enter a path to a .zip file or a folder.`; missing `Path not found: <path>`; a `.zip` file `<basename>: package zip`; other file `<basename> is not a .zip file.`; folder with neither zips nor `jcr_root` `<basename> has no .zip files or jcr_root folder. Pick the folder that contains them.`; unreadable folder `Cannot read folder: <path>`; valid folder `<basename>: unzipped package (jcr_root) + <n> zip file(s)` (either part omitted if absent). `ok:false` results are still added to the list (the UI sends only notes, no ok flag).
- Semantics at run time: paths are sent only if the switch is ON (`contentPaths: cpEnabled ? contentPaths : []`); paths added and then switched off are kept in the page but ignored. The engine accepts three input kinds per path (`src/audit/fileVaultSource.ts#scanPackageInputs`): a `.zip` file; a folder (it is scanned for an unzipped package, meaning a `jcr_root` folder or the folder itself named `jcr_root`, AND for `*.zip` files directly inside it, sorted by name, non-recursive); anything else is ignored with a warning. Zips may be wrapped in one folder (`my-pkg/jcr_root/...`); embedded zips under an `install*` folder are read up to 2 levels deep. Only `jcr_root/**/.content.xml` entries are read. Limits: zip over 1.5 GiB skipped, entry over 25 MiB skipped, each with a warning. Warning texts: `Content package path not found: <path>`, `Ignored (not a .zip or folder): <path>`, `No .zip files or jcr_root folder found in <dir>`, `Could not open <name> as a zip archive.`, `<name> has no jcr_root/**/.content.xml entries, so it contributes nothing. Is it a FileVault content package (zip with META-INF and jcr_root)?`, `Content packages were provided but no content nodes were found; page-level analysis is unavailable.`, and others in that file. All warnings go to the Cover `Analysis Warnings` and CLI stderr; the dashboard never shows them (the payload carries the first 10 but the page does not render them).
- Only these path prefixes are read from packages: `/content/`, `/conf/`, `/apps/<app>/**/templates/` (`src/audit/contentAnalyzer.ts#isInterestingPath`).

#### 6.4 Configuration card

- Heading `Configuration`; label `Duplicate detection threshold`; range slider min 30, max 100, step 5, default 50; live value text `<n>%`; assistive value text `<n>% similarity threshold`.
- Box `How this works` (verbatim): `Components with the same leaf name across different sites are compared pairwise. Each component's files (.content.xml, .html, .js, .css, .less, .scss, .json) are hashed using SHA-256 (content-normalized, whitespace-trimmed). The similarity score is calculated as:` then formula `Similarity % = (matching file hashes / total unique files across both components) × 100` then `Pairs scoring at or above the threshold are flagged as duplicates. A score of 100% means identical files → recommended to remove duplicate. ≥80% means near-identical → recommended to merge. Below 80% → keep separate (reviewed).`
- Semantics: a pair is reported when `similarity >= threshold` (inclusive); recommendation `remove-duplicate` at 100, `merge` at 80-99, `keep-separate` below 80 (`src/audit/duplicateDetector.ts#detectDuplicates`, `#comparePair`). The help text is stale: the engine also pairs same-site copies and components sharing an identical HTL/JSP script, and ignores site names/titles/groups (CHANGELOG 2.3.0).
- No other option exists in the UI. `includeUsagePages` (engine default true) is not exposed anywhere.

#### 6.5 Run, progress, errors, results (VS Code webview)

- Run: button `Run Component Audit`. Client check: no project selected shows `Select at least one project to run the audit.` in the error box (no message sent). The host re-checks: no matching project posts error `No projects selected.`
- On run: button disabled; progress area shown with an indeterminate bar and text `Scanning projects and classifying components...`; the host posts `Scanning <n> project(s)...` (bar 40%), runs the audit SYNCHRONOUSLY, then posts `Preparing results...` (bar 80%), then the result (bar 100%, results shown after 300 ms). Because the host blocks while auditing, the bar is cosmetic, not a progress measure.
- Failure: progress hidden, button re-enabled, error box `Audit failed: <message>`.
- The full result stays in host memory (module-level `lastAuditResult`); the page receives a reduced payload: projects, summary, duplicates, cross-site, recommendations, coverage, meta, `generatedAt`, component count, content counts and warnings (first 10), the first 20 unused components and the top 10 used.
- Results view (sections, each hidden when empty): banner `AUDIT RESULTS` with `<artifactIds joined ", "> · <n> components · <m> site(s)` and buttons `Run Again` (returns to the options) and `Export Excel Report`; five tiles `Components`, `Sites`, `Duplicate Pairs`, `Unused` (or `n/a` labelled `Unused (no content)`), `Recommendations`; `Classification Breakdown` (bar plus legend with labels `Pure OOTB`, `Proxied`, `Proxied + Customized`, `Pure Custom`, count and percent; each non-zero bar at least 3% wide); `Technical Metrics` (rows `HTL Components`, `JSP Components (Legacy)`, `With Sling Model`, `With Dialog`, `Without Dialog`, `Avg Dialog Fields`, `Migration Readiness` (if non-null), `Content Pkgs Analyzed` (if > 0), then with content `Pages`, `Templates (unused)`, `Experience Fragments (unused)`, `Content Fragments (unreferenced)`, `Unresolved Resource Types`, and always `Classic UI Dialogs`, `OOTB Overlays`); `Core Component Sling Models` (only if overrides + OOTB-model proxies > 0: `Core Model Overrides`, `Using OOTB Model`, `Of <n> Core Component proxies, <m> have project-level Sling Model overrides.`); `Components by Site` (bars); `Usage Coverage Summary` (hint then table `Project`, `Sites`, `Coverage`, `Covered Sites`, `Pages Found`, `Missing Sites`; hint `Content package coverage across <n> project(s).`, or `No content packages provided. Provide CRX packages for production usage data.`, plus ` <n> project(s) missing content packages.` and ` <n> project(s) with partial site coverage.`); `Duplicate Analysis` (first 20, then `...and <n> more. Export to Excel for the full list.`); `Cross-Site Reuse` (first 15, same style); `Recommendations` (all; affected components first 5 then ` + <n> more`); `Top Used Components` (columns `Resource Type`, `Site`, `Usage`); `Unused Components` (first 20, columns `Resource Type`, `Site`, `Classification` with `OOTB`/`Proxied`/`Proxied+Custom`/`Custom`; `Showing 20 of <n>. Export for full list.`); footer `Prepared by DEPT` and the generated-at time.
- Export: click `Export Excel Report`. Host: no previous run shows the error toast `No audit results available. Run the audit first.`; else the save dialog (1.1); success posts the path; the page shows `✓ Report saved successfully — <file name>` (file name taken by splitting on `/`, so a Windows path would not be shortened) and a toast `DEPT audit report saved: <basename>` with an `Open Report` action that opens the file with the OS default application; failure toast `Failed to export: <message>`. Export reuses the last run's result regardless of later changes to the selections.

#### 6.6 CLI `aem-catalog audit`

Entry: `aem-catalog audit [options]` (the bin script routes to `auditMain` only when the first argument is `audit`; `main()` itself does not know `audit`). Options (`src/cli.ts#auditMain`, help text in `#help`):

| Option | Default | Validation / behaviour |
| --- | --- | --- |
| `-p, --project <path>` | current directory | Resolved to absolute; all supported projects at or below it are audited (`detectAllProjects`); none found gives `No supported AEM project (AEM as a Cloud Service or AEM AMS) found at or below <root>` |
| `--packages <path>` | none (repeatable) | Each value resolved to absolute and appended; zip, folder of zips, or unzipped package; without it only the component analysis runs |
| `--threshold <0-100>` | 50 | `Number()`; must be finite and 0..100 else `--threshold must be 0-100.` |
| `--format <format>` | `xlsx` | `xlsx` or `json`, else `Unsupported audit format: <value>` |
| `-o, --output <file>` | xlsx: `aem-component-audit-<YYYY-MM-DD>.xlsx`; json: stdout | Parent folders created; json is pretty-printed with 2-space indent |
| `-h, --help` | | Prints the global help (including the audit section) and exits 0 |

Rules: a flag missing its value gives `<option> requires a value.` (a value starting with `-` counts as missing); unknown flag `Unknown option: <flag>`. Errors print `Error: <message>` to stderr and exit code 2; success exit 0. Content warnings are printed to stderr as `Warning: <text>` before output. xlsx success prints `Audit report written to <path>`. Help text for audit: `--packages <path>   Content package zip, folder of zips, or unzipped package (repeatable). Without it only the component analysis runs.`, `--threshold <0-100> Minimum similarity to report a duplicate pair (default 50)`, `--format <format>   xlsx (default) or json`, `-o, --output <file>  Report file (default aem-component-audit-<date>.xlsx)`.

JSON shape (`src/audit/auditJson.ts#auditToJson`): `generatedAt`, `projects`, `summary`, `components` (each without `fileHashes`), `duplicates`, `crossSiteReuse`, `usage` (the Map as an array of records), `usageCoverage`, `content` (full `ContentAnalysis`), `recommendations`.

#### 6.7 Options summary

| Option | UI | CLI | Default | Range / validation |
| --- | --- | --- | --- | --- |
| Projects | check-list | `--project` root | all (or preselected) | at least one |
| Content packages on/off | switch | implied by `--packages` | off | none |
| Content package paths | `.zip` picker, list with remove | `--packages` repeatable | none | not validated up front; warnings at run |
| Duplicate threshold | slider | `--threshold` | 50 | UI 30-100 step 5; CLI 0-100 any number |
| Output | Save dialog after the run | `--output`, `--format` | see 1.1 | `xlsx` or `json` (CLI only) |
| `includeUsagePages` | not exposed | not exposed | true | |

#### 6.8 Unwired `auditCommand` (reference only, VS Code)

`src/commands/audit.ts#auditCommand` is not registered anywhere. Flow: QuickPick `Do you want to analyze content packages (ZIPs) for usage data?` with `Yes` (`Browse for content package folder`) / `No` (`Use local project content only`); folder picker (`Select folder(s) containing AEM content package ZIPs`, label `Select Content Package Folder`); save dialog `Save Audit Report`; threshold fixed at 50; notification progress `AEM Component Audit` (`Scanning <n> project(s): <list>`, `Generating Excel report...`); opens a Markdown document summarising the run and an `Open Report` toast. Its Markdown summary is the only existing Markdown output (see 7.2).

### 7. Known gaps, quirks, and port notes

#### 7.1 Gaps and quirks (verbatim facts)

1. Branding: `DEPT` is hardcoded in workbook properties, Cover, footers, webview (`Prepared by DEPT`, `Save DEPT Audit Report`, `DEPT audit report saved:`) and the default file name `dept-aem-audit-`. unclear: whether the product keeps it.
2. Three different default file name patterns (1.1).
3. `Cover` Report Contents is static: lists six content sheets even when they are absent, omits `Page-Level Analysis`, ignores continuation sheets.
4. `Content Fragment Models` block sits below the footer rows of the last `Content Fragments` sheet, merged `A:J` on a 12-column sheet, outside the filter.
5. Auto filter range is the header row only (it does not cover the data); Excel's behaviour with that range is `unclear:`.
6. Frozen area includes the banner (and note) rows, so 4-6 rows are always pinned.
7. The note row of `Templates` and `Usage Analysis` is repeated on continuation sheets.
8. List columns are independent: row N of two list columns is unrelated (except `Usage Analysis` K-M); shorter lists leave unmerged blank cells.
9. Executive Summary multi-valued fields (`Sites`, `Covered Sites / Pages`, `Missing Sites`, Cover `Platforms`) are comma-joined in one cell.
10. `Instances` for unresolved templates is the text `—` while for resource types it is a number.
11. `Component-Page Map` is flat (no merges, parent values repeated) although every other sheet merges.
12. Counts (`Instances`, `Unique Components`, `Component Count`, `Pages`, ...) are literal numbers, not formulas, and do not change when the user filters.
13. Percentages on `Executive Summary` are text and rounded per row (may not sum to 100).
14. Sort stability and locale: `localeCompare` uses the runtime default locale; list sources for usage pages, XF/CF used-by lists, unresolved-template pages, cross-site `Sites` and recommendation `Affected Components` are in scan/discovery order, which depends on zip entry order and directory listing order, so the same inputs may order differently across machines. unclear: whether a stable sort was intended.
15. `summary.contentPackagesAnalyzed` is the number of paths supplied, not the number of packages read.
16. Coverage status inconsistency: Excel uses `No Packages` whenever content was not analysed; the dashboard uses `No Packages` only when zero paths were supplied (otherwise `Missing`).
17. Dashboard truncation (20/15/5/10) and its `…and N more` strings exist only in the webview, not in the workbook.
18. Dashboard never shows content warnings; the picker cannot select folders although the engine and CLI accept them; the `No folders selected.` text is stale.
19. `openFile` host message exists but nothing in the page sends it.
20. Progress is cosmetic (synchronous audit).
21. Duplicate help text is stale (6.4).
22. `Classification Detail` colour lookup keys on `(resourceType, site)`.
23. A single oversized cell (> 32,767 characters) is not handled (4).

#### 7.2 Port notes: Apache POI SXSSF (not from the snapshot; advice for the Java port)

- Build `SXSSFWorkbook(100)` (bounded row window) and call `dispose()` in a `finally` to delete temp files. The TS code builds the whole workbook in memory; SXSSF only bounds row memory, merged regions and shared strings still grow with the report (a sheet with tens of thousands of merges is expected).
- Rows must be created in ascending order and never revisited once flushed. The TS code writes an entity's rows and then restyles them (alignment, first-row highlight, classification fill); in POI compute the full style (fill, font, alignment, border) for each cell BEFORE writing it, and write the first-row highlight directly on the first row cell. Merges can be registered after the rows are written.
- Merged regions: use `sheet.addMergedRegionUnsafe(new CellRangeAddress(firstRow, lastRow, col, col))` (no overlap validation; `addMergedRegion` validates against every existing region and is quadratic, the same problem `mergeDown` works around). Overlap is impossible by construction. Check the POI version actually available on each target branch for `addMergedRegionUnsafe`; unclear: POI version on AEM 6.5 vs Cloud Service.
- A merged region renders with the top-left cell's fill and font; also copy the border (thin bottom `DDDDDD`) onto every cell of the region so the bottom edge is drawn, and give every cell in the region the same fill to be safe in other viewers.
- Sheet splitting: replicate `MAX_SHEET_ROWS = 1,000,000` counted on data rows only, entity-atomic, new sheet `<name> (N)` with the same banner/note/header/freeze/filter; Excel's hard limit is `SpreadsheetVersion.EXCEL2007.getMaxRows()` = 1,048,576.
- Limits (verify against the POI version in use): `SXSSFCell.setCellValue(String)` is documented to reject text longer than `SpreadsheetVersion.EXCEL2007.getMaxTextLength()` (32,767) with `IllegalArgumentException`; the TS code has no policy, so decide one (recommended: write the overflow into extra continuation rows, or fail the sheet with an explicit message) and keep full text in the CSV fallback. `WorkbookUtil.validateSheetName` (or `createSafeSheetName`) enforces 31 characters, illegal characters and uniqueness; the names here already comply.
- Styles: cap is 64,000 cell styles per workbook; create a small cache keyed by (fill, font, alignment, border) instead of a style per cell.
- Widths: ExcelJS `width` is in character units; POI `setColumnWidth(col, width * 256)`. Freeze: `createFreezePane(0, headerRow + 1)`. Filter: `setAutoFilter` on the header row (consider the full data range, which is better than the original header-only range). Print: `setFitToPage(true)`, fit width 1, height 0, landscape when more than 8 columns, margins as in 3.3; footer left `&8Confidential — DEPT`, centre `&8Page &P of &N`, right `&8AEM Component Tech Audit` (original text; rebrand as needed).
- Sorting: reproduce the orders in 2.x with a fixed root `Collator` (JS `localeCompare` is locale dependent; Java `String.compareTo` is code-point order and differs for mixed case) and keep sort stability.
- All cell values are literals (strings and numbers); write counts as numeric cells, percentages in `Executive Summary` as text (or numeric with a percent format if the product accepts a deliberate difference), `Similarity %` as numeric.
- Because there are no formulas, no formula evaluation or `setForceFormulaRecalculation` is needed.
- Store the file in the DAM from a temp file or a bounded stream, not a large `byte[]`.

#### 7.3 Port notes: CSV plus Markdown fallback (when POI is unavailable)

Goal: every fact that is in the workbook is recoverable. Facts that live only in banners, notes, merged cells and colours must move somewhere explicit.

CSV (one file per sheet; UTF-8; RFC 4180 quoting like `src/cli.ts#csvCell`: quote a value containing `"`, `,`, CR or LF and double the quotes):
- File name = the sheet name with characters illegal in file names replaced; continuation files `<name> (2).csv` only if the 1,000,000-row split is kept (not needed for CSV itself, needed only for people opening it in Excel).
- First line = the column headers verbatim (2.x tables). Banner title, subtitle, note rows, footer and the `Cover` do NOT go in the CSV (they go in the Markdown summary), so every CSV is a clean table.
- Flatten merges by REPEATING every scalar column value on every row of the entity (CSV has no merged cells, and repeated values keep rows filterable); keep list columns as one item per row exactly as in the workbook (blank where a shorter list has ended, `—` on the first row for an empty list).
- Keep the same markers (`—`, `(none)`, `n/a`, `(not defined in project)`, `✓`) and the same numeric/text distinction. Keep `Similarity %` numeric.
- Do NOT truncate any value, and do not add `+N more`.
- Sheets to emit: `Component Inventory`, `Classification Detail`, `Duplicate Analysis`, `Usage Analysis`, `Cross-Site Reuse`, `Recommendations`; with content also `Component-Page Map`, `Pages`, `Templates`, `Experience Fragments`, `Content Fragments`, `Unresolved References`, plus a separate `Content Fragment Models` CSV (`Model`, `Title`, `Fragments`) for the block that lives under the footer; without content `Page-Level Analysis` (`What is missing`, `How to enable`) and `Templates` if templates exist.
- `Executive Summary` is a set of small tables: emit a `Executive Summary` CSV with columns `Section, Label, Value, Notes` (rows for Project Details, KPIs, Classification Breakdown with Count/%/Assessment, Technical Metrics with Notes, Components by Site, Components by Group, Usage Coverage Summary with the 5 columns) or keep them only in the Markdown.
- Colours carry no extra data (highlights duplicate text values; bold-only cues are derivable from the same row), so nothing else is needed.

Markdown summary (single file, order of the workbook; must contain what CSV cannot):
- Cover content: title, report date, generated-at, projects analysed, total components, platforms, `Content Analysis` line, projects included (`<artifactId>`, platform, `<groupId>:<version>`), the full list of generated files with the Report Contents descriptions, ALL analysis warnings (never truncated), and the `Confidential` line if kept.
- Executive Summary: per project details, the five KPIs, classification breakdown with count, percent and assessment text, the technical metrics table with notes, components by site and by group, usage coverage table with status, covered sites and pages, missing sites, and the no-packages note.
- Every sheet's subtitle/note text (counts and explanations), most importantly: the `Templates` reconciliation sentence, the `Usage Analysis` note and subtitle, the no-content "what is missing / how to enable" table, and the `Content Fragments` "may still be consumed headlessly" caveat.
- A row-count line per CSV so counts reconcile (for example `Pages: N pages`, `Component-Page Map: N usage locations`).
- Existing precedent for a short Markdown summary: `src/commands/audit.ts#auditCommand` (title `AEM Component Audit Complete`; Projects, Total Components, Classification Pure Custom / Proxied / Proxied + Customized / Pure OOTB, Core Component Sling Models (Core Model Overrides, Using OOTB Model), Duplicates, Unused, Recommendations, `Report saved to: <path>`). It is a subset; the fallback needs the fuller content above.

### 8. Tests as specification

#### `test/audit-content.test.ts`

- `jcr path helpers`: FileVault name decoding (`_jcr_content` to `jcr:content`, `_cq_dialog` to `cq:dialog`, unknown prefixes kept), resource type normalisation (`/apps/` and `/libs/` stripped), `componentBaseName` strips version folders.
- `content analysis`: pages, templates, XF, CF, unresolved and legacy references from a package (page paths incl. `_jcr_content` layout, template of a page, language `en`, XF/CF references, unresolved component list, usage counts including `/apps`-prefixed types, XF component credit, template used-by counts 2 and 0, `summary.unusedTemplates` 1, XF/CF unused counts, CF model fragment count 2, `unresolvedResourceTypes` 1); no content packages means `available` false, no pages, `usageStatus` `unknown`, no unused findings, templates still listed with `usedByPageCount` null and origin `project`; unzipped packages, nested sub-packages and wrapping-folder zips are read; empty/unreadable packages produce warnings (`empty.zip has no jcr_root`, `broken.zip`, `not found`) instead of failing.
- `component analysis` and `duplicate detection`: proxy credit (`indirect`), absolute `/libs` super types, split/inherited/classic dialogs, Sling model detection, overlays and legacy super types, duplicate rules (not pairing unrelated versioned components, renamed copies exact and `siteone/components/banner` kept, same-site version pairs).
- `Excel report`:
  - `never truncates a list: every item gets its own cell and parent cells are merged`: 12 pages x 30 components on an unknown template; engine warning matches `1 template(s) used by 12 page(s) were not found.*/conf/<site>`; no cell in any sheet matches `\+\d+ more|and \d+ more`; `Pages` lists all 30 components in `Components` column, page path cell merged over 30 rows (master address equal); `Unresolved References` has the template row with 12 distinct pages.
  - `contains page, template and fragment sheets when content is analysed`: sheet names `Component Inventory`, `Duplicate Analysis`, `Usage Analysis`, `Component-Page Map`, `Pages`, `Templates`, `Experience Fragments`, `Content Fragments`, `Unresolved References`, `Recommendations` exist; `Templates` column 7 contains `UNUSED` and `Used`.
  - `shows template name and path next to pages and reconciles page totals on Templates`: headers `Template Name`/`Template Path` on `Pages` and `Component-Page Map`, `Page Template Name`/`Page Template Path` on `Usage Analysis`; a `Templates` note starting `Pages by template` ends with `= N of N pages`.
  - `explains how to enable page-level analysis when no content was supplied`: `Page-Level Analysis` present; `Pages` and `Component-Page Map` absent.
- `audit CLI`: `--format json --output` writes valid JSON with `summary.usageAnalysisAvailable` true, 2 pages, templates `landing` and `page-content`, no `fileHashes`; xlsx run exits 0 and writes more than 1000 bytes; unknown option `--nope` exits 2.

#### `test/audit.test.ts`

- Project detection (AEMaaCS vs AMS, workspace with several projects), classifier basics, duplicate detector (100% identical gives `remove-duplicate`; 50% partial lists matching `.content.xml` and differing `teaser.html`), content package parser (usage counts, folder of zips, `sitePageCounts`), audit engine (classification, `coreModelOverride`, AMS `migrationReadiness` non-null, mixed workspace 4 components in 2 sites, usage integration, recommendations categories `cleanup` and `migration`).
- Report: `generates Excel report` writes a file larger than 1000 bytes for an AEMaaCS fixture without content (so the no-content workbook path is smoke-tested).

#### `test/webview/auditTab.test.ts` (VS Code specific)

- Empty-state element `aud-noproject` with no workspace folders; `aud-` prefixed ids (`aud-projectList`, `aud-runBtn`, `aud-resultsSection`); styles contain the `:root custom properties` comment and rules scoped under `#tab-audit`; the script never calls `acquireVsCodeApi`; `preselectId` in the embedded state equals `projectId(preselectRoot)`.
- Export before any run: `showErrorMessage('No audit results available. Run the audit first.')`, no save dialog, no message posted.
- `runAudit` with empty `projectIds` posts `{tab:'audit', type:'auditError', error:'No projects selected.'}`; `browsePackages` opens `showOpenDialog`; full run posts `auditComplete` with `summary.totalComponents` 1, `withSlingModel` 1, `withDialog` 1 for the fixture.

#### `test/webview/auditBrowse.test.ts` (VS Code specific)

- In a DOM: switch reveals the package area; button posts `{tab:'audit', type:'browsePackages'}`; button label `Add .zip file(s)`; no `aud-cpManual` element; guide text contains `/content/<site>`, `/conf/<site>`, `Templates sheet`; a `packagesSelected` message lists the path in `aud-cpPaths`.
- Picker options: files yes, folders no; the selected paths are relayed in `packagesSelected`.
- `describePackagePath`: missing path not ok; empty folder not ok; folder with one zip gives `{ok:true, note:'<basename>: 1 zip file(s)'}`; `.zip` file ok; `.txt` not ok; folder with `jcr_root` note contains `jcr_root`.

#### `test/security.test.ts`

- The audit tab source must not post a payload containing `projectRoot` (hashed ids only); panel uses CSP `default-src 'none'`; manifest declares limited untrusted-workspace support and no virtual workspaces.

Not covered by any test: merge spans and values of sheets other than `Pages`/`Unresolved References`; `Cover` and `Executive Summary` content; colours; column widths; freeze panes and filters; the 1,000,000-row split; the 32,767 limit; the CLI `--threshold`/`--packages` validation messages; `Content Fragment Models` block; exact `Template not provided` text.

### Inventory

| Source file | Role |
| --- | --- |
| `src/audit/excelReporter.ts` | Single workbook writer: all sheets, styles, merging, row splitting (read fully) |
| `src/audit/types.ts` | Result and row-source record types (`AuditResult`, `PageRecord`, `TemplateRecord`, ...) |
| `src/audit/auditEngine.ts` | Builds `AuditResult`: summary, coverage, cross-site, recommendations, duplicate annotation, orders (read in part) |
| `src/audit/contentAnalyzer.ts` | Pages, templates, XF, CF, unresolved lists, sorts, warning text (read in part) |
| `src/audit/duplicateDetector.ts` | Duplicate pairs and threshold semantics (read in part) |
| `src/audit/fileVaultSource.ts` | Content package reading: zip, folder, nested, limits, warnings |
| `src/audit/jcrPaths.ts` | JCR value normalisation helpers (type prefixes, language, base name) |
| `src/audit/auditJson.ts` | JSON output of the CLI |
| `src/audit/contentPackageParser.ts` | Thin wrapper around the content analyzer (used by a test) |
| `src/webview/catalogTabs/auditTab.ts` | Audit tab: markup, styles, client script, host handlers (VS Code) |
| `src/webview/catalogPanel.ts` | Hosts the tab and routes `tab: 'audit'` messages (read in part) |
| `src/commands/audit.ts` | Unwired QuickPick audit command |
| `src/commands/projectSelection.ts` | `discoverWorkspaceProjects` feeding the project list (read in part) |
| `src/utils/webviewHelpers.ts` | `projectId` hash and `dateStamp` |
| `src/cli.ts` | `aem-catalog audit` command, options and help |
| `src/extension.ts` | Registers `aemComponentLibrary.audit` to open the Audit tab (read in part) |
| `package.json`, `esbuild.mjs` | `exceljs ^4.4.0` dependency (bundled into `out/extension.js` and `out/cli.js`), command contribution |
| `CHANGELOG.md` | 2.3.0 notes documenting the truncation, template and packaging fixes |
| `test/audit-content.test.ts` | Pins the report layout behaviours and the audit CLI |
| `test/audit.test.ts` | Engine, detector, parser and a no-content workbook smoke test |
| `test/webview/auditTab.test.ts` | Pins tab markup, messages and refusals (VS Code) |
| `test/webview/auditBrowse.test.ts` | Pins the package picker and `describePackagePath` (VS Code) |
| `test/security.test.ts` | Pins hashed ids in messages, CSP, workspace trust |
| `test/helpers/fixture.ts`, `test/helpers/vscodeMock.ts` | Fixtures and VS Code mock for the webview tests |

---

## Part 6: Porting map and the decisions a port must take

This part connects the extension (Parts 1 to 5) to the new product ([ARCHITECTURE.md](ARCHITECTURE.md)). It is the only
part that is not a description of the old code: sections 6.1 and 6.2 are a map, section 6.3 lists the places where the
extension's behaviour conflicts with a new requirement, is a quirk, or leaves a question open, each with a recommendation.
Recommendations are advice, not decisions; the owner decides.

### 6.1 What carries over, and where it goes

| Extension capability | Goes to | Read | Note |
| --- | --- | --- | --- |
| Component discovery, classification (`ootb`, `proxied`, `proxied-customized`, `custom`), dialog analysis | Component scan core (Component Inventory) | Part 3 sections 4 and 7; Part 2 section 2 | Discovery reads live `/apps` roots, not `ui.apps` files. Sling Model detection has no repository source (D8) |
| Usage per component: pages, templates, Experience Fragments; used, indirectly used, unused | Component scan core (Component Inventory); the template and Experience Fragment parts wait for Content Analysis | Part 3 section 5 | D1, D2, D3 |
| Templates, policies, unused templates | Content Analysis (parked) | Part 3 sections 2, 5 and 6 | D2 |
| Experience Fragments, Content Fragments and their models; unused ones | Content Analysis (parked) | Part 3 sections 2 and 6 | Unused analysis exists for components, templates, XFs and CFs |
| Duplicate detection | Component scan core (Component Inventory) for components; other asset types: Content Analysis (parked) | Part 3 section 6; Part 4 section 4.5 | Two different definitions exist (D4). Only components have it today |
| Unresolved references, cross-site reuse, recommendations, executive summary | Open: Component Inventory or Content Analysis (D14) | Part 3 section 3; Part 5 | |
| The 14-sheet Excel workbook (one list item per row, merged parents, nothing truncated) | Content Analysis report writer, POI (parked) | Part 5 | D9. CSV plus Markdown fallback: Part 5 section 7.3 |
| Audit options (analysis type, content inputs, duplicate threshold, format) | Content Analysis console (parked) | Part 5 section 6 | The parked console was to add "unused and duplicate sections per asset type", which the extension never had; the package picker disappears (live repository) |
| Catalog generator: the static catalog JSON in the DAM | Component Inventory: Setup console and snapshot job | Part 4 sections 4.2.1 and 4.4 | D6 |
| Catalog servlet and front end (search, category pills, detail page, "where used", duplicates, quality score) | Component Inventory micro-site | Part 4 sections 4.3 and 4.6; Part 1 section 2 | D5. On Publish it reads only the snapshot (no overlay, no query) |
| Usage service (JCR-SQL2 crawl of `/content`) and duplicate service | Replaced | Part 4 section 4.5 | Not ported as such (D13); the numbers they produce are what the snapshot must reproduce |
| Configuration model and its validations | Component Inventory Setup console form | Part 2 section 3 | D7 |
| Doctor, preflight and remediation checks | A subset becomes Setup console validations (Component Inventory) | Part 2 section 5 | Section 5 says which checks are about project files and drop out |
| Governance files and workflows (licence, code of conduct, security, PR template, CI, release) | Repository housekeeping | Part 1 section 5 | Already adapted in this repository: CI, release and publishing are Maven and GitHub Actions |

### 6.2 What does not carry over

- Everything specific to VS Code: the webview panel, sidebar, command wiring, local deploy, Workspace Trust handling.
- Project and reactor detection, `filter.xml` and POM patching, the Handlebars templates, the manifest, hash ownership,
  transactions and rollback. (The idea of a single-flight generation lock becomes a cluster-aware job guard.)
- The FileVault content-package parser and the content-package picker: the new product reads the live repository.
- Support bundle, SARIF export, policy presets, the template registry, the EDS adapter stub, the Docusaurus site.
- The extension's `docs-site`, `USER_MANUAL.md` and `README.md` as sources of truth (stale; see Part 1 section 6.3).

### 6.3 Decisions a port must take

**D1. How a resource type is matched to a component.**
*Extension:* an exact string match of the normalised resource type, with a leading `/apps/` or `/libs/` stripped, so an
`/apps` overlay and its `/libs` original collapse into one key; super types are followed only through project
components; two projects defining the same resource type overwrite each other (Part 3 section 5, section 8.2 item 1;
`src/audit/jcrPaths.ts`).
*Why it matters:* a live repository has real search-path resolution, which gives different numbers.
*Recommendation:* in Phase 1 reproduce the extension's rule first, behind a switch, so the numbers match the oracle
(ARCHITECTURE.md section 7). Then enable Sling's own resolution and write down every count that changes and why, since
"no assumptions" needs each difference explained rather than silently absorbed.

**D2. What "template not provided" means on a live repository.**
*Extension:* the page's `cq:template` string matched no template in the data that was supplied (a package); it is a
statement about the input, not about the repository (Part 1 section 4.2 (g); Part 3 section 5). Templates used only by
Experience Fragment variant pages always show as unused (Part 3 section 8.2 item 4).
*Recommendation:* the equivalent is "the template node does not exist" versus "exists but the service user cannot read
it"; report them separately. Decide explicitly how XF variant templates are treated.

**D3. What a page is, and what "published" means.**
*Extension audit:* any `/content/**` node that has a `jcr:content` segment (DAM and XF excluded), no replication filter,
no published or unpublished split. *Extension runtime:* only activated pages counted, through `ReplicationStatus`
(Part 3 section 8.2 item 3; Part 4 section 4.5).
*Recommendation:* the audit covers all pages on Author (node type `cq:Page` is the natural definition; confirm that it
reproduces the oracle). The catalog's "where used" is published pages only, decided through the replication properties,
whose limit is documented in [PHASE0-AEMLTS.md](PHASE0-AEMLTS.md): the status is written when replication is requested,
not when it is delivered.

**D4. What a duplicate is.**
*Extension:* two unrelated notions. The audit compares component files and reports pairs at or above a similarity
threshold (default 50), where similarity is rounded, so 99.5 percent or more becomes 100 and "exact", and the `__SITE__`
token replacement is a plain substring replace (Part 3 sections 6 and 8.2 item 8). The runtime groups components by an
identical SHA-256 fingerprint and has no threshold (Part 4 section 4.5).
*Recommendation:* the product needs one definition per asset type. Components: choose between the two above (the
oracle only covers the audit's). Templates, Experience Fragments and Content Fragments have **no** duplicate analysis in
the extension, so those are new work and need confirmed definitions (ARCHITECTURE.md section 9, item 2).

**D5. The "40+ groups" filter.**
*Extension:* the micro-site's pills filter the **category** (the first folder under the components root), not the AEM
`componentGroup`. With more than 8 categories only the 6 largest get pills and the rest sit in a searchable "N more"
menu. The threshold is 8, not 40; the feedback was about scale. The configuration side has no group picker at all
(Part 1 section 4.2 (a); Part 2 section 3.5, section 7 item 4).
*Recommendation:* ask the requester whether "groups" meant folders or `componentGroup`, then reuse the
pills-plus-searchable-menu design for that dimension. Decide whether the Setup console needs the same control for
choosing groups to exclude. Wire or drop the `features.groupFilters` flag (it does nothing today).

**D6. "Regeneration must replace old data, nothing stale".**
*Extension:* the guarantee covered the generated project files only (manifest plus removal of orphans). The runtime JSON
snapshot was not covered: the generator kept the old data when a scan found zero components or failed, exclusions were
compiled into the Java, so a configuration change stayed stale until the next successful run (Part 1 section 4.2 (b);
Part 2 section 4; Part 4 sections 4.4 and 4.8).
*Recommendation:* design it again for the snapshot. Replace the whole snapshot in one write; store `generatedAt`, the
configuration hash and the chosen paths inside it; do not skip the write when the scan is empty, surface an explicit
empty or failed state instead; track every node the console created so that a path change removes or supersedes the
old ones.

**D7. Configuration semantics.**
*Extension:* list values replace the defaults instead of merging, so overriding `components.groups.exclude` silently
drops the default `.hidden` and exposes hidden components; nine keys are validated but read by nothing (`groups.labels`,
`thumbnails.fallbackIcon`, `brand.background`, `brand.font`, `features.search`, `groupFilters`, `darkMode`,
`dependencyGraph`, `accessibility`); the editor JSON schema is out of date (Part 2 section 7 items 1 to 3).
*Recommendation:* choose the merge rule on purpose, keep structural defaults such as `.hidden` excluded unless removed
deliberately, and do not port dead keys unless the new UI makes them work.

**D8. Sling Model detection.**
*Extension:* scans Java source for `@Model` to fill `hasSlingModel`, `modelClass` and `coreModelOverride`; there is no
repository equivalent (Part 3 section 8.3; `unclear:` in the source part).
*Recommendation:* decide per platform whether to drop the feature or derive it from OSGi registrations, and verify
the choice on both platforms.

**D9. Report details that need a decision, not a copy.**
List columns are independent lists (only `Usage Analysis` columns K to M are index-aligned); row order depends on scan
order and the JS default locale (use a fixed collator and a stable sort); a cell longer than 32,767 characters has no
policy; the `Cover` contents list is static; the `Content Fragment Models` block sits under the footer of the last
sheet; the auto filter covers the header row only; counts are literal numbers (Part 5 section 7.1). The POI advice is
in Part 5 section 7.2, and which POI version each platform ships is **not verified** (the runtime proof found the
`com.adobe.granite.poi` bundle 2.1.0 on the Cloud SDK and 2.1.2 on 6.5 LTS).

**D10. Branding and ownership.**
The extension hard-codes "DEPT" in the workbook (properties, cover, footers, file names) and carries the first customer's
palette, font, `LICENSE` and `CODEOWNERS` (Part 1 section 6.3). The port must start from neutral, configurable
branding, and the ownership question in the notice above must be settled first.

**D11. Security and run-mode scope.**
*Extension:* the service-user mapping and RepoInit were moved to all run modes because the usage service ran on Publish,
and RepoInit granted `jcr:read` on the whole of `/apps` and on `/content` (Part 1 section 4.1, 2026-07-29 row;
Part 2 section 7 item 12).
*Recommendation:* do not copy it. The new design is Author-only with a least-privilege service user (verified in the
runtime proof; ARCHITECTURE.md sections 5.1 and 5.5).

**D12. Documentation reliability.**
The extension's `docs-site`, README and user manual describe a removed wizard, claim AEMaaCS-only support, and place
RepoInit under `config.author` (Part 1 section 6.3). Use the code and the tests, as these parts do.

**D13. Query strategy.**
*Extension:* the usage service ran JCR-SQL2 batches over `/content` on both tiers, and its answer to Oak's limit was a
generated custom Oak index on the resource type; its source comments that a query that cannot use an index is aborted
after reading 100,000 nodes (Part 4 sections 4.5 and 4.7).
*Recommendation:* not to be ported. The new design walks the page tree, never runs one huge query and needs no custom
index; the limit and the absence of an index on `sling:resourceType` were measured on the Cloud SDK and on 6.5 LTS
(ARCHITECTURE.md section 5.2).

**D14. Where the component-level analysis lands.**
*Extension:* one engine produced the component analysis (inventory and classification, duplicate pairs, unused
components, cross-site reuse, recommendations) together with the page, template and fragment analysis, in one report
(Parts 3 and 5); the micro-site separately showed per-component usage, duplicates and a quality score (Part 4).
*Why it matters:* DEPT Addons splits the work into Component Inventory (active) and Content Analysis (Pages, Templates,
Experience Fragments; parked), so the component-level report has no owner yet.
*Recommendation:* decide, before Phase 1 ends, whether the component-level analysis becomes a part of Component
Inventory (for example an inventory view or an export) or stays with Content Analysis, and keep the snapshot model
neutral until then (ARCHITECTURE.md section 9, item 2).

---

## Part 7: Running the reference engine

The extension's audit engine is the **oracle** for the Java port: the same content is analysed by both and the numbers
must match (ARCHITECTURE.md section 7). The engine is no longer in any working tree, so it is built from the archive.
Everything below was run and checked from a clean checkout of the archive commit.

### 7.1 Build it

Requires Node 20 or newer (checked with Node 24 and npm 11) and git.

```bash
git clone --branch archive/vscode-extension-2.3.0 <archive> ext-reference     # <archive>: see the top of this file
cd ext-reference
npm ci
npm run compile          # type-checks, then bundles out/cli.js and out/extension.js
npm test                 # the extension's own suite: 175 passed, 1 skipped
```

`npm run compile` is the build (there is no script called `build`). The VS Code extension itself is not needed; only
`out/cli.js`.

### 7.2 Run an audit

```bash
node out/cli.js audit -p <project-root> --packages <package.zip | folder of zips | unzipped package> \
     --format json -o audit.json        # or --format xlsx for the workbook; --threshold 0-100 for duplicates
```

- `-p` must be a project the extension recognises: a root `pom.xml` with modules whose POMs mention `aem-sdk-api` (Cloud
  Service) or `uber-jar` (6.5), plus the component folders under `ui.apps/src/main/content/jcr_root/apps/...`
  (Part 2 section 1).
- `--packages` is repeatable and accepts zips, folders of zips and unzipped packages. Without it only the component
  analysis runs and usage is `n/a`, never 0 (Part 5 sections 1 and 2).
- JSON output is the machine-comparable form: `summary`, `components`, `duplicates`, `usage`, `usageCoverage`,
  `content` (pages, templates, Experience Fragments, Content Fragments, unresolved resource types and templates),
  `recommendations` (Part 3 section 1).

### 7.3 The sample and the expected result

[reference/oracle-sample](reference/oracle-sample/README.md) holds a small project, a small content package and
`expected-audit.json`, produced by exactly this procedure. It checks the main rules in one run: 3 components of which 2
are used and 1 unused, 2 pages, 1 template, 2 unresolved resource types (`demo/components/page` and
`demo/components/container`, used but defined nowhere) and 1 unresolved template. The workbook for it has 14 sheets
(Cover, Executive Summary, Component Inventory, Classification Detail, Duplicate Analysis, Usage Analysis,
Component-Page Map, Pages, Templates, Experience Fragments, Content Fragments, Unresolved References, Cross-Site Reuse,
Recommendations).

To compare a port with the oracle on any content, load the same structure into a repository, run the port, and compare
the counts and lists in `summary`, `usage` and `content`. Ignore `generatedAt` and the machine-specific paths. Order
inside lists is **not** stable in the extension (Part 3 section 8.2 item 15), so sort before comparing. Every
difference is either a bug in the port or a deliberate change recorded under Part 6 (D1 to D4).

### 7.4 What the oracle cannot give you

- **The real fixture.** The content the extension analysed in practice (7,081 pages, 71 templates, unresolved
  templates) is not in any repository; the sample is the only fixture here. A larger fixture has to be produced from a
  real site (export the `/content/<site>` and `/conf/<site>` packages) and its expected result generated with this
  procedure.
- **Anything the extension never did**: unused and duplicate analysis for templates, Experience Fragments and Content
  Fragments as a requester option; duplicate detection beyond components. These have no reference result (Part 6, D4).
- **The runtime (micro-site) behaviour.** The extension's Java ran in an in-memory Sling harness in its own tests
  (`npm run test:java`, needs Maven; not run while writing this document), which is evidence of what it did, not an
  oracle for the snapshot design.
