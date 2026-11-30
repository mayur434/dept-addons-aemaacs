---
title: Troubleshooting
---

# Troubleshooting

| Problem | Check |
| --- | --- |
| `dept-addons.core` is not Active | `/system/console/bundles` shows the missing package. The instance may be older than the supported baseline. |
| Save is off | Read the problems at the top of the console and fix them. |
| A folder "does not exist" although it does | You need read access to it. See [Permissions](administration.md#permissions). |
| The library is empty | The project needs components under `/apps/<project>/components`. Then refresh. |
| A new component is missing | It appears after the next refresh, unless it is hidden. |
| README or picture missing | The folder name must match the component path. On Publish the file must be published. |
| Refresh now is locked | It was used less than 3 hours ago. Use **Refresh when available**, or turn on the schedule. |
| Refresh failed | The earlier library stays. The message under **Refresh now** says why. On AEM 6.5 check that the index is built. |
| Counts of published pages look low | The publishing status can lag by about a minute. Wait and refresh again. |
| AEM 6.5: the page does not show the library | Core Components must be installed, including their sub-packages. See [Install](install.md). |
| AEM 6.5 Publish: only top and footer show | Visitors need read access to `/conf/dept-addons/settings`. The package grants it on Publish; check that it was installed there. |
| Publishing from a local 6.5 Author does nothing | Enable the replication agent `publish` and give it a real user. The shipped placeholder user fails silently. |
| Publish shows old data | The page may be cached for 25 hours. A refresh does not clear it. |

## Log messages that are not from the add-on

- Cloud Service SDK Author: one `LaunchesAdapterFactory` warning per view of any Core Components page.
- AEM 6.5: a few `SlingHTLMasterCompiler` warnings the first time Core Components scripts are compiled.
- **Update template** causes a few warnings from Adobe's own page and policy code.

## Message "Can't create child on a synthetic root"

A person who cannot see the console at all gets the platform's 404 on a read and this 500 on a write. The request never
reaches the add-on and nothing changes.
