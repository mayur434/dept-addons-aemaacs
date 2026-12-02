---
title: Administration
---

# Administration

## Give someone access

1. Open **Tools > Security > Groups** on Author and edit `dept-addons-administrators`.
2. Add the person or their group.
3. Give them **read** access to `/apps/<project>`, the project's pages, assets and `/conf` folder. The add-on's group does
   not include it.
4. If they should publish the library, give them the right to publish the library page folder.
5. Ask them to open **Tools > DEPT Addons > Component Library Setup** and pick the project. Every folder should show a
   green tick.

## Permissions

The package creates the group `dept-addons-administrators`.

| Task | Needs |
| --- | --- |
| Change settings, refresh, stop | Right to add nodes and set properties on `/conf/dept-addons/component-inventory` (the group has it) |
| Set up a project | Read access to `/apps/<project>`, its pages, assets and `/conf` folder. **The group does not get this automatically.** |
| Switch publishing, refresh while publishing is on | Right to publish the library page folder |
| Update template | Right to change the template and policies; also the right to publish when publishing is on |

Give the people who set up projects read access to the project folders. Without it, the console says a folder does not
exist "or you may not read it".

A refresh runs as the service user `dept-addons-inventory-service`. It reads `/apps`, `/libs`, `/conf` and `/content`,
and writes only in the add-on's own folders.

On Publish, the package lets everyone read `/conf/dept-addons/settings` (the library template and its policies). The
settings and template backups stay on Author.

## Settings per environment

| OSGi setting | Default | Meaning |
| --- | --- | --- |
| `InventoryConsoleServlet` `manualRefreshMinutes` | `180` | Minutes between manual refreshes (Author). `0` removes the limit; use it for local development only. At most one week. An unusable value means 180. |
| `CacheHeaderFilter` `maxAgeSeconds` | `90000` | How long Publish lets the library page be cached (25 hours). `0` switches the header off. |

On AEM 6.5 and 6.5 LTS these are plain values of the OSGi configuration. **Only on AEM as a Cloud Service**, a Cloud
Manager variable can fill them: `DEPT_LIBRARY_MANUAL_REFRESH_MINUTES` and `DEPT_LIBRARY_MAX_AGE_SECONDS`.

## Where things are stored

| Path | Holds |
| --- | --- |
| `/content/dept-addons/component-library` | The library page |
| `/content/dam/dept-addons/component-library` | `library.json` and one `usage-<project>.json` per project |
| `/conf/dept-addons/component-inventory/settings` | Console settings |
| `/conf/dept-addons/component-inventory/state` | Last manual refresh and any waiting request. Do not delete it by hand. |
| `/conf/dept-addons/component-inventory/template-backups` | Saved templates |
| `/conf/dept-addons` | Template and policies |
| `/oak:index/dept.componentUsage-custom-1` | Index used to find pages |

## Jobs and logs

- Job queue `dept-addons`: topics `dept/addons/componentinventory/*`, one job at a time, lowest priority.
- The add-on logs `INFO` and above from `com.dept.addons` to `error.log`.

## Load

Only one refresh runs at a time. It pauses regularly, has a time limit and can be stopped. Publish runs no job, scan or
query.

## CDN and Dispatcher

The add-on is designed to need no new Dispatcher rule: the library data is part of the page. The cache header is only
honoured by a Dispatcher with `enableTTL`. Behaviour behind a CDN or Dispatcher has **not** been tested.
