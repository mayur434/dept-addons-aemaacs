# Changelog

All notable changes to this repository's product. Format: [Keep a Changelog](https://keepachangelog.com). This file is
per repository and is published next to every release.

## [Unreleased]

### Changed
- The product is named **DEPT Addons**. Its first add-on is **Component Inventory** (the component library micro-site);
  **Content Analysis** (Pages, Templates, Experience Fragments) is parked. Maven groupId and Java package are now
  `com.dept.addons`; the parked request model moved to `com.dept.addons.core.contentanalysis`.

### Added
- Component Inventory, pure logic with tests (no AEM needed): `inventory.cron` (a Quartz cron evaluator that gives the
  Setup console its "next three runs" and enforces a one-hour minimum interval; checked against Quartz itself on 25,000
  generated expressions in UTC and 12,000 in three daylight-saving zones), `inventory.settings` (settings model, path
  allow-list, validator) and `inventory.snapshot` (canonical JSON, redaction of internal paths, and the builder that
  writes the manifest, hash-named catalog, detail shards and per-project usage files).
- `inventory.scan`: the throttled, cancellable, time-boxed page walker; `RunBudget` (stop, time and node limits, pauses
  between batches); the "where used" aggregator with a page cap; overlapping roots walked once. Runs on a small
  repository abstraction, so it is tested without AEM.
- Build skeleton: parent and `core` modules, Java 8 bytecode, compiled against the oldest supported API of the platform.
- `RunModes`: the Author-only guard shared by every add-on.
- `ManifestCompatibilityTest`: fails the build if the bundle would need a DS runtime above 1.3, Java above 8 or a
  `jakarta` package, which an AEM 6.5 runtime cannot satisfy.
- `AuditRequest` and `AnalysisType` (parked with Content Analysis): the validated description of an analysis run.
- Runtime proof on AEM as a Cloud Service (SDK) and on AEM 6.5 LTS: see `docs/PHASE0-AEMAACS.md` and
  `docs/PHASE0-AEMLTS.md`.
- Tooling: `tools/verify.sh`, `tools/check-parity.sh`, `tools/publish-artifacts.sh`; CI and release workflows.
