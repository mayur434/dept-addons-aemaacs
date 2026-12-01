# Backlog

Open points of both add-ons, kept here until done. Add the date when an item is added; remove it when it is finished and
note it in [CHANGELOG.md](../CHANGELOG.md).

## Component Audit

### Before a client rollout

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| A1 | Server load test: Author response times while an audit runs stay within +10% (decision in the scope document), first locally, then on a client's Cloud Development environment | Not measured. The reading speed limit and busy-server pause are built, their effect on a loaded Author is unproven | 2026-11-30 |
| A2 | Review the on-screen results, the summary email and the workbook with an account or project manager | Wording, health score and status thresholds have not been checked with their readers | 2026-11-30 |
| A3 | Send a summary email through a client's real mail server | Verified only against a local test server | 2026-11-30 |
| A4 | Security review of the audit service user's write access to `/var/workflow/instances` (scope document, section 17.3) | Needed to start the pause workflow; smaller rights are untested. Left as built by the owner | 2026-11-30 |
| A5 | Install and verify on classic AEM 6.5 (not LTS) | Builds and tests pass; never run on an instance | 2026-11-30 |

### Product

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| A6 | Remove the unused "reuse earlier results" code (derived runs, kept run data) | Every run is now one full report; the code is unreachable but each successful run still stores data for it | 2026-11-30 |
| A7 | Decide the health score rule: an area with a single red measure scores 0 | Two areas can show 0 from one measure each | 2026-11-30 |
| A8 | Decide how duplicates lead: number of identical pairs or number of components involved | Pair counts grow much faster than the components involved | 2026-11-30 |
| A9 | Cap Experience Fragment references in the memory limit, and count split folders exactly once | The limit on component types per page does not cover references | 2026-11-30 |
| A10 | Incremental runs: re-read only pages changed since the last run | Planned as a later optimisation | 2026-11-28 |
| A11 | Add the end-to-end instance and browser checks to the repository, without any client data | They exist only as session scripts in a temporary folder, which a restart or clean-up can remove | 2026-11-30 |
| A12 | Delete the old fields in `AuditSettings` (report switches, group names, benchmarks) | Nothing reads them since the settings were reduced to retention and email | 2026-12-01 |
| A13 | Decide whether repeating audits need their own retention | They share **Reports kept** with runs people start, so a daily audit pushes older reports out | 2026-12-01 |
| A14 | Confirm the run mode `prod` is set on every production AEM 6.5 Author at each rollout | An Author without it gets the non-production limit and any-time scheduling (owner decision) | 2026-12-01 |

### Known limits (documented, no change planned)

- Content changed in the last minutes may not be counted yet: the audit reads through an index that AEM updates in the background.
- Only the selected projects and folders are searched.
- On narrow windows the page can be swiped sideways into empty space, as on the Component Library console (AEM page shell).

## Component Library

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| L1 | Save the setup settings once on a live Author (both platforms) | The storage code moved to `common`; reading was verified on both, saving only by unit tests | 2026-11-30 |
| L2 | Add a link to its documentation in the Component Library console | Only the Component Audit console has one | 2026-12-01 |
| L3 | Fix the publishing warning on the Refresh & publish tab on AEM 6.5 | Its first line is drawn half behind the warning's coloured edge | 2026-12-01 |

## Repository

### Publishing

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| R3 | Decide the licence, or whether the repositories and the documentation site stay public | The README says nothing may be made public until the licence is decided; both repositories and the site are public | 2026-12-01 |
| R7 | Swap the two GitHub repository names back, or rename them | `dept-addons-aemaacs` on GitHub holds the AEM 6.5 code and `dept-addons-aemams` the Cloud Service code; the documentation warns about it | 2026-12-01 |
| R8 | Make the release script find the content package | `tools/publish-artifacts.sh` expects `dept-addons.all-<flavour>-<version>.zip`, but the build writes it without the flavour, so a release would stop with "Missing" | 2026-12-01 |

### Housekeeping

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| R1 | Check older documents in the public history for client project names | Flagged to the owner earlier | 2026-11-30 |
| R2 | Update the test dependencies that Adobe's code analyzer reports as outdated | Housekeeping | 2026-11-30 |
