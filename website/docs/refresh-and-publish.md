---
title: Refresh and publish
---

# Refresh and publish

A refresh reads your projects and rebuilds the library. A refresh that fails, is stopped or takes too long leaves the
earlier library as it was. If one project fails, the library is also left as it was.

## Automatic refresh

Tick **Refresh the library by itself** and enter a schedule. The console shows the next run times. It cannot run more
than once an hour.

## Refresh now

Save first: **Refresh now** uses the saved settings. It is accepted **once every 3 hours**, to protect the server. While it
is locked, the console says what the library already holds and when newer changes will appear: at the next automatic
refresh or when **Refresh now** opens again, whichever comes first.

Only a manual refresh counts towards the limit. The automatic refresh is not limited and does not restart the 3 hours.
Administrators can [change the interval](administration.md#settings-per-environment).

## Refresh when available

While **Refresh now** is locked, press **Refresh when available**. One refresh then starts by itself when the lock ends.

- One request waits at a time. You can cancel it.
- It is dropped if another refresh starts first, because that refresh already has your changes.
- It counts as the manual refresh, so the 3 hours start again.

## Where used

| Choice | Lists |
| --- | --- |
| Published pages only | Pages that are published |
| All pages on Author | Published and unpublished pages |
| Only the number | The number of published pages, without names |

The published state comes from the server's publishing status, which can lag by about a minute (seen on 6.5 LTS). Wait a
minute after publishing a page before you refresh.

## Publish

Publishing is off until you tick **Publish the library to the Publish servers**. **Anyone who can open that website can
then read the library.** Access control for the site belongs to the project's own infrastructure and is not part of the
add-on.

- The library page and its data are sent after each refresh.
- Switching publishing off removes the data from Publish.
- You need the right to publish to switch it on or off, or to refresh while it is on.
- README files and pictures are published separately, like any asset.

Publish may cache the library page for 25 hours. A refresh does not clear that cache, so visitors can see the earlier
data until it expires.
