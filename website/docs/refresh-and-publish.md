---
title: Refresh and publish
---

# Refresh and publish

A refresh reads your projects and rebuilds the library. A refresh that fails, is stopped or takes too long leaves the
earlier library as it was. If one project fails, the library is also left as it was.

![The Refresh & publish tab](/img/library/console-refresh-publish.png)

## Refresh by hand

1. Make your changes in the console and press **Save**. A refresh uses the saved settings.
2. Open **Refresh & publish** and press **Refresh now**.
3. Wait until the run shows **Done**. Press **Stop** to cancel a running refresh.

**Refresh now** is accepted **once every 3 hours**, to protect the server. While it is locked, the console says what the
library already holds and when newer changes will appear: at the next automatic refresh or when **Refresh now** opens
again, whichever comes first. Only a manual refresh counts towards the limit. Administrators can
[change the interval](administration.md#settings-per-environment).

## Refresh when available

While **Refresh now** is locked:

1. Press **Refresh when available**.
2. One refresh then starts by itself when the lock ends.

| Rule | Detail |
| --- | --- |
| One at a time | One request waits. You can cancel it. |
| Dropped when not needed | If another refresh starts first, it already has your changes |
| Counts as manual | The 3 hours start again |

## Refresh on a schedule

1. Tick **Refresh the library by itself**.
2. Enter a cron expression. It starts with seconds.
3. Check the next run times the console shows, then **Save**.

| Schedule | Expression |
| --- | --- |
| Every night at 02:00 | `0 0 2 * * ?` |
| Monday to Friday at 06:00 | `0 0 6 ? * MON-FRI` |
| Every Sunday at 23:00 | `0 0 23 ? * SUN` |

The time is the server's. It cannot run more than once an hour. The automatic refresh is not limited by the 3 hours and
does not restart them.

## Choose what "Where used" counts

| Choice | Lists |
| --- | --- |
| Published pages only | Pages that are published |
| All pages on Author | Published and unpublished pages |
| Only the number | The number of published pages, without names |

The published state comes from the server's publishing status, which can lag by about a minute (seen on 6.5 LTS). Wait a
minute after publishing a page before you refresh.

## Publish the library

:::warning

**Anyone who can open the Publish website can then read the library.** Access control for the site belongs to the project's
own infrastructure and is not part of the add-on.

:::

1. Check that you have the right to publish.
2. Tick **Publish the library to the Publish servers** and **Save**.
3. Run a refresh. The library page and its data are sent after each refresh.
4. [Publish the README files and pictures](document-components.md#step-5-publish-the-files) separately.
5. Open the page on Publish and check it.

To take it back, untick the box and save: the data is removed from Publish. Publish may cache the library page for 25 hours,
and a refresh does not clear that cache.
