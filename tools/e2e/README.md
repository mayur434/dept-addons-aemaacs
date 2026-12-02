# End-to-end checks

Scripts for checking the add-ons on a **local** AEM Author (Cloud Service SDK or 6.5 / 6.5 LTS). They change OSGi configuration
and the audit's run limit, and they install a test content package, so never point them at a shared instance. Nothing here
comes from a client: the fixture is a small invented project.

| File | What it does |
| --- | --- |
| `deploy.py` | Uploads and installs a package (the `all` package, or the fixture) through Package Manager and waits until the bundle is active |
| `fixture.py` | Writes `fixture-1.zip`: two small apps, templates, pages and Experience Fragments |
| `lib.py` | The helpers the checks share: calls to the audit API, OSGi configuration, waiting for a run |
| `check_audit.py` | Runs the audit on the fixture, then again (it must read only what changed and find the same), changes a page and runs it again |
| `load_content.py` | Writes `load-site-1.zip`: a large invented site (6,000 pages by default) for the load test |
| `check_load.py` | Measures Author response times with and without a complete audit running (p95 within +10%) with 1 and 4 clients |
| `ui/lib.js`, `ui/tour.js` | Opens the console in a headless Chrome (puppeteer-core), screenshots its tabs and reports script errors and overflow |

```bash
python3 tools/e2e/fixture.py /tmp/fixture
python3 tools/e2e/deploy.py all/target/dept-addons.all-*.zip http://localhost:4502
python3 tools/e2e/deploy.py /tmp/fixture/fixture-1.zip http://localhost:4502
cd tools/e2e && AEM_PORT=4502 python3 check_audit.py
PUPPETEER_DIR=/path/with/puppeteer-core node ui/tour.js 4502
```

`AEM_USER` and `AEM_PASSWORD` (both `admin` by default) and `CHROME_PATH` can be set. The scripts are not run by the build.
