# Phase 0 results: AEM 6.5 LTS (local quickstart)

Run on a copy of the AEM 6.5 LTS quickstart `cq-quickstart-6.6.0.jar` (product build 20250304, Java 21): one Author and one
Publish instance bound to localhost. The probe is the **AMS variant**, kept as the tag `phase0-probe` of the AEM 6.5 repository: the same code as
the Cloud Service probe, compiled against `uber-jar:6.5.0:apis` (the baseline of that repository), Java 8 bytecode,
DS 1.3 annotations, without the AEM Analyser.

**Limits of this evidence.** This is AEM 6.5 **LTS**, not a classic 6.5.x service pack, and a local quickstart, not an AMS
environment. The bundle was compiled against 6.5.0 and ran on LTS, which is the same direction of compatibility a classic
service pack needs, but a classic 6.5.x has an older Felix SCR, Sling API and POI, so it still has to be run there.

**Names.** The probe ran before the product was renamed DEPT Addons. Names in the tables below, such as the service user
`dept-component-catalog-probe-service` and the Tools group "DEPT Component Catalog", are the probe's own and are kept as they ran.

## Runtime facts

| Component | LTS value |
| --- | --- |
| Product | Adobe Experience Manager (6.5 LTS), 556 bundles after the first start |
| Felix SCR (Declarative Services) | 2.2.12 |
| Sling API / Sling Event / RepoInit | 2.27.6 / 4.3.14 / 1.1.49 |
| POI bundle | `com.adobe.granite.poi` 2.1.2 |
| JCR API labels exported by `jcr-wrapper` 2.0.0 | `javax.jcr`, `.query`, `.nodetype` at **both 1.1.0 and 2.0.0** (as on the Cloud SDK) |

## Results

| Check | Result | Evidence |
| --- | --- | --- |
| Bundle compiled against 6.5.0 resolves and activates | **Pass** | Active; 0 bundles left in resolved or installed state |
| Author-only configuration (`.cfg.json` under `config.author`) | **Pass** | Marker and servlet active, executor registered; `.cfg.json` is accepted |
| Resource-type servlet, job queue, service user | **Pass** | `ping` ran through the dedicated queue as `dept-component-catalog-probe-service` (created by RepoInit) |
| Progress and stop | **Pass** | `7 of 60` after 4 s; stop ends the job as `STOPPED` ("stopped after 8 of 60") |
| Write to the DAM | **Pass, both strategies** | `AssetManager.createOrUpdateAsset` and `dam:Asset` nodes both give `processed` assets with renditions and metadata |
| Excel with POI | **Pass** | 100,000 rows with 60,000 merged regions in 1.0 s, 1.6 MB; filter, frozen pane and merged blocks read back correctly in ExcelJS |
| Inbox notification | **Pass** | The `Notification` task and a default task for `admin` appear in the Inbox list and in the bell |
| Tools menu and both consoles | **Pass** | "DEPT Component Catalog" group with both cards; the Audit console opens and its Run button works in the browser |
| Author-only on Publish | **Pass** | Same package on Publish: bundle Active, three components "no config", no service user, anonymous GET and POST return 404 |
| Restart | **Pass, re-runs from the start** | Author killed with `kill -9` at step 15 of 400; after the restart the job returned as ACTIVE, showed the stale counter for about 15 s, then ran again from step 1; a stop request afterwards worked |
| Content walk speed | **Measured** | 50,135 pages and 2.65 million nodes: JCR API 6.2 s (about 430k nodes/s), Resource API 8.1 s (about 325k nodes/s). The Cloud SDK took 4.7 s and 6.5 s |
| Oak query limit | **Measured, identical to the Cloud SDK** | Page listing through the page index: 276 ms. One query for every component node aborts at 99,118 rows and an equality query on one resource type aborts at 62,499 rows, both with `The query read or traversed more than 100000 nodes` |
| Replication to Publish | **Pass after configuring the agent** | A JSON asset written on Author and activated is served to an anonymous request by Publish (200, correct body); activated pages return 200 and a never-activated page returns 404 |

## Findings

1. **`cq:lastReplicationAction=Activate` does not prove the page is on Publish.** With the replication agent deliberately
   broken (the log said "Unable to build content for agent 'publish'"), Publish returned 404 for the page while the Author
   already showed `cq:lastReplicationAction=Activate`, `cq:lastReplicated` and `cq:lastReplicatedBy` on it. The `scene7`
   agent that exists in this runtime accepted the request, which is probably why the status was written. On LTS only the
   generic properties exist; the Cloud SDK also wrote per-agent ones (`cq:lastReplicationAction_publish`). So "published"
   in the snapshot means "replication was requested"; the snapshot job has to say so, and it should warn when the publish
   agent's queue is not empty.
2. **The replication agent needs a real user.** The Default Agent ships with the placeholder `your_replication_user`; with
   it, activation silently fails to build content. A local test setup concern, not a product one.

## Differences from the Cloud SDK

1. **Icons differ.** `dataExport` renders blank on LTS (the Component Audit card has no icon), and the path field's button
   shows a different glyph. Use only icons that exist on both runtimes.
2. **No AEM Analyser.** It exists for Cloud Service only, so on AEM 6.5 the only resolution check is deploying the bundle
   and reading its state. `ManifestCompatibilityTest` is the build-time guard.
3. The Felix SCR on LTS is DS 1.5 capable, so the DS-1.3 pin does **not** show its value here; it exists for classic 6.5.x.

## Not verified

- Classic AEM 6.5.x (older SCR, Sling API and POI than LTS).
- A real AMS environment, the Dispatcher, and a non-administrator author using the consoles.
