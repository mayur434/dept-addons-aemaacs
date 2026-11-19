# Changelog

All notable changes to this repository's product. Format: [Keep a Changelog](https://keepachangelog.com). This file is
per repository and is published next to every release.

## [Unreleased]

### Added
- Build skeleton: parent and `core` modules, Java 8 bytecode, compiled against the oldest supported API of the platform.
- `AuditRequest` and `AnalysisType`: the validated description of an audit run (analysis type, roots, options).
- `RunModes`: the Author-only guard.
- `ManifestCompatibilityTest`: fails the build if the bundle would need a DS runtime above 1.3, Java above 8 or a
  `jakarta` package, which an AEM 6.5 runtime cannot satisfy.
- Runtime proof on AEM as a Cloud Service (SDK) and on AEM 6.5 LTS: see `docs/PHASE0-AEMAACS.md` and
  `docs/PHASE0-AEMLTS.md`.
- Tooling: `tools/verify.sh`, `tools/check-parity.sh`, `tools/publish-artifacts.sh`; CI and release workflows.
