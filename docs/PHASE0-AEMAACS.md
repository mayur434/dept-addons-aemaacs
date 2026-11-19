# Phase 0 results: AEM as a Cloud Service (local SDK)

Run on a copy of the AEM as a Cloud Service SDK quickstart **2026.7.27083** (Java 21): one Author and one Publish
instance, bound to localhost. The probe is kept as the tag `phase0-probe` of the AEMaaCS repository (`git switch --detach phase0-probe`; an unrelated history, not product code) and can be re-run on any instance.

**Limits of this evidence.** This is the local SDK, not a real Cloud Service environment. The SDK uses a local
repository store and a classic replication agent that I pointed at the local Publish. Real Cloud Service differs in
store latency, pod replacement and replication transport. Items marked **not verified** below were not run at all.

**Names.** The probe ran before the product was renamed DEPT Addons. Names in the tables below, such as the service user
`dept-component-catalog-probe-service` and the Tools group "DEPT Component Catalog", are the probe's own and are kept as they ran.

## Results

| Check | Result | Evidence |
| --- | --- | --- |
| Bundle resolves and activates | **Pass** | Active, 0 bundles left in resolved or installed state. The AEM Analyser (the check Cloud Manager runs) passed for the author and publish aggregates |
| Author-only activation | **Pass** | Same package on Publish: bundle Active, all three components report "no config" and nothing registers; the Author-only RepoInit did not create the service user; anonymous requests for the console pages and API return 404 |
| Servlet bound to a resource type | **Pass** | `POST .run.json`, `GET .status.json`, `.stop.json`, `.list.json`; works with basic auth and from the browser with a CSRF token |
| Dedicated job queue | **Pass** | Queue config applied (unordered, max 1, minimum priority) and visible in the Sling Jobs console |
| Service user with RepoInit | **Pass** | `dept-component-catalog-probe-service` created by RepoInit, mapped by a service-user mapping amendment, used by the job |
| Progress and stop | **Pass** | `7 of 60` steps after 4 s; a stop request ends the job as `STOPPED` ("stopped after 8 of 60"); an untouched run ends `SUCCEEDED` |
| Restart | **Pass, re-runs from the start** | JVM killed with `kill -9` at step 15 of 400; after the restart the job returned as ACTIVE and ran again from step 1 |
| Write to the DAM | **Pass, both strategies** | `AssetManager.createOrUpdateAsset` and direct `dam:Asset` nodes both produced `dam:assetState=processed` assets with renditions and metadata. The platform's asset workflow runs on them |
| Excel with POI | **Pass** | 100,000 rows with 60,000 merged regions in 0.8 s, 1.6 MB, heap +22 MB. Opens in ExcelJS: header, filter, frozen pane, merged blocks resolve to their master cell. POI is the platform bundle `com.adobe.granite.poi` 2.1.0 |
| Inbox notification | **Pass** | A `TaskManager` task of type *Notification* and a default task, created by the service user for `admin`, both appear in the Inbox list and in the header bell ("2 New"). The row has a **Payload** action (the content path) |
| Tools menu, two consoles | **Pass** | Group "DEPT Component Catalog" appears in Tools; both cards open their console pages; the Run button works in the browser (CSRF, POST, job, polling) |
| Content walk speed | **Measured** | 50,135 pages and 2.65 million nodes: JCR API 4.7 s (about 560k nodes/s), Resource API 6.5 s (about 410k nodes/s) |
| Oak query limit | **Measured** | Listing 50,135 pages through the page index: 183 ms. One query for every component node aborts at 99,118 rows with `The query read or traversed more than 100000 nodes`. Even an equality query on one resource type (about 63,000 matches) aborts, because nothing indexes `sling:resourceType` |
| Replication to Publish | **Pass** | A JSON asset written on Author and activated is served by Publish to an anonymous request (HTTP 200, correct body). Missing parent folders were created on Publish |
| "Published" signal | **Pass, with a caveat** | After activation the page's `jcr:content` has `cq:lastReplicationAction=Activate` (also `…_publish`), `cq:lastReplicated`, `cq:lastReplicatedBy`. A never-activated page has none and Publish returns 404 for it. The caveat found on LTS: the status is written when replication is requested, not when delivery succeeds ([PHASE0-AEMLTS.md](PHASE0-AEMLTS.md)) |

## Findings that changed the design

1. **DS annotations must stay at R6 (DS 1.3).** The SDK pulls in DS annotations 1.5, so bnd wrote
   `Require-Capability: osgi.extender … version>=1.5`. The SDK's Felix SCR 2.2.14 satisfies that, but an AEM 6.5 SCR
   that predates DS 1.5 would not, and the bundle would not resolve there even though every API check passed. The core
   pom now puts the 1.3 annotations first, and `ManifestCompatibilityTest` fails the build if a DS requirement above 1.3,
   a Java above 8, or a `jakarta` import returns. The `-dsannotations-options` and `-bundleannotations` bnd switches did
   **not** remove it.
2. **`JobExecutionContext.log` uses `MessageFormat`.** `{}` placeholders throw; use `{0}`, and escape apostrophes.
3. **Notification: use the `Notification` task type.** It works on this runtime, so the workflow fallback is not needed
   here. It still has to be confirmed on 6.5.
4. **Tools registration needs the ancestors declared** in the repository-structure package
   (`/apps/cq/core/content/nav/tools` and its parents); FileVault validation fails without them.
5. **No custom Oak index and no queries for usage.** The measurements above remove the doubt: walk the tree with the
   JCR API. Page listing through the OOTB index is fine.
6. **A run must be safe to repeat from scratch**, as the restart test shows.
7. **Replication locally needs a configured agent.** The SDK Author's Default Agent is disabled; without configuring it
   `Replicator.replicate` logs "no agent found" and returns without error. A real environment does not have this problem.
8. **Without our servlet, a POST to the API resource falls to Sling's default POST handler.** On Publish, as an
   administrator, it returned 200 and **wrote the request parameter onto the `/apps/.../api` node**
   (`action=ping`); an anonymous POST got HTTP 500 and wrote nothing. The same happens on Author if the servlet component
   ever fails to activate. Only principals that may write under `/apps` are affected, and Adobe documents `/apps` as
   immutable at runtime on Cloud Service (not checked here), so the risk is small. Still, the product should not depend on
   that: the console should treat a response that is not our JSON as a failure, and the API resource should live where
   write access is as restricted as possible.

## Not verified

- A real Cloud Service environment, including pod replacement and the distribution-based replication.
- The Dispatcher serving the snapshot path.
- A non-administrator author using the consoles (the ACL model in `ARCHITECTURE.md` section 5.5).
- Reports of tens of megabytes; the CSV and Markdown fallback; the workflow notification fallback.
- Classic AEM 6.5.x and AEM 6.5 LTS: no runtime for either exists on this machine.
