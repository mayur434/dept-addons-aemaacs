# Backlog

Open points of both add-ons, kept here until done. Add the date when an item is added; remove it when it is finished and
note it in [CHANGELOG.md](../CHANGELOG.md).

## Component Audit

### Before a client rollout

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| A1 | Server load test on a client's Cloud Development environment: Author response times while an audit runs stay within +10% (decision in the scope document) | Done locally on 2026-12-02 (6,060 pages, 102,000 search results: p95 -1% with 1 client, -4% with 4; no pause needed). The real speed of a Cloud Author is unknown until measured there, and sets the default reading speed | 2026-11-30 |
| A2 | Review the on-screen results, the summary email and the workbook with an account or project manager | Wording, health score and status thresholds have not been checked with their readers | 2026-11-30 |
| A3 | Send a summary email through a client's real mail server | Verified only against a local test server | 2026-11-30 |
| A4 | Security review of the audit service user's write access to `/var/workflow/instances` (scope document, section 17.3) | Needed to start the pause workflow; smaller rights are untested. Left as built by the owner | 2026-11-30 |
| A5 | Install and verify on classic AEM 6.5 (not LTS) | Never run on an instance: there is none on the local machine (2026-12-03). Covered so far by compiling and running all tests against 6.5.0, 6.5.12, 6.5.21, 6.5.25, 6.6.0 and 6.6.3 (`tools/verify.sh --matrix`) and by the manifest compatibility test. Needs a classic 6.5 quickstart jar with its licence; then `tools/e2e/deploy.py`, `check_audit.py` and the console tour on it | 2026-11-30 |

### Product

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| A14 | Confirm the run mode `prod` is set on every production AEM 6.5 Author at each rollout | An Author without it gets the non-production limit and any-time scheduling (owner decision). Settings > This environment now says whether the run mode is set | 2026-12-01 |
| A15 | Read only what changed, on a real large site: how many pages change between runs, how long a run takes, and whether the index numbers agree (no folder and type "asked again") | Proven by tests and on the local Authors with an invented site; a client's content decides whether it pays off | 2026-12-02 |
| A16 | See the message of a run that is too large (`maxSearchResults`, the largest folders) on a real site above 1,000,000 results | Covered by a unit test; the local content is too small | 2026-12-02 |

### Known limits (documented, no change planned)

- Content changed in the last minutes may not be counted yet: the audit reads through an index that AEM updates in the background.
- Only the selected projects and folders are searched.
- The reports of a repeating audit share **Reports kept** with the reports people start, so a daily audit pushes older ones out (owner decision, 2026-12-02: no separate allowance).
- A component moved from one page to another without touching either page's date, leaving every total as it was, is not seen by a run that reads only what changed until the next full read (`fullReadEveryDays`).
- On narrow windows the page can be swiped sideways into empty space, as on the Component Library console (AEM page shell).

## Component Library

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| L1 | Save the setup settings once on a live Author (both platforms) | The storage code moved to `common`; reading was verified on both, saving only by unit tests | 2026-11-30 |
| L2 | Add a link to its documentation in the Component Library console | Only the Component Audit console has one | 2026-12-01 |

## Repository

### Publishing

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| R3 | Decide the licence, or whether the repositories and the documentation site stay public | The README says nothing may be made public until the licence is decided; both repositories and the site are public | 2026-12-01 |

### Housekeeping

| # | Item | Why it matters | Added |
| --- | --- | --- | --- |
| R1 | Check older documents in the public history for client project names | Flagged to the owner earlier | 2026-11-30 |
| R2 | Update the test dependencies that Adobe's code analyzer reports as outdated | Housekeeping | 2026-11-30 |
