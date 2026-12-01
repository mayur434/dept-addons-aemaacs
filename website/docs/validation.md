---
title: What has been checked
---

# What has been checked

Last run: **30 November 2026**, on local instances. Cloud Service code at commit `299cc18`, AEM 6.5 code at `8b0b1bf`.
Both build with **327 unit tests passing**.

## AEM as a Cloud Service SDK (Author and Publish)

| Check | Result |
| --- | --- |
| Library page: search, categories, sorting, favourites, detail page | 18 of 18 |
| Refresh when available, in the console | 12 of 12 |
| Console | 13 passed. 4 failed because the script expects the 6.5 demo project and a 6.5 address. |
| Library page layout | Same as on 6.5 LTS |
| Publish | Same library as Author; page opens without a login |

Update template, settings changes and permissions were not run again on this instance.

## AEM 6.5 LTS (Author and Publish)

| Check | Result |
| --- | --- |
| Refresh now limit | 28 of 28 |
| Refresh now limit, in the console | 14 of 14 |
| Permissions | 24 of 24 |
| Update template | 18 of 18 |
| Settings that change the library | 15 of 15 |
| Refresh when available, in the console | 12 of 12 |
| Refresh when available, permissions | 10 of 10 |
| Library page on desktop, tablet and phone | 93 of 93 |
| Library page on Publish | 30 of 30 |
| Console | 15 passed. 2 failed because the script looks for the Tools tile at an address that does not exist. |
| Published-page counting | **Not completed in this run.** One and two published pages were counted correctly before the run stopped. It passed in full on 29 November. |

## Not proven

- AEM 6.5 without LTS, and AMS
- A real Cloud Service environment and a Cloud Manager pipeline
- A CDN or Dispatcher in front of Publish
- More than one Author instance
- A full instance restart while a refresh is waiting, or a scheduled refresh overlapping it
- Saving the console settings on a live Author after the storage code moved to the shared package (covered by unit tests only)

The live checks are scripts kept outside the repositories. They are not part of the Maven build.
