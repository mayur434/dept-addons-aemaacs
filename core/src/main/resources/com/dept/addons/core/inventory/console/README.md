# Component Library manual

Shows your components on one web page, so business users, designers and authors can see what exists and how to use it. This console sets it up. No code needed.

## Quick start

1. **Page tab.** Pick the folder for the library page. The default is fine. The title and description are used once, when the page is created.
2. **Projects tab.** Click **Add** and pick a project. Its Pages, Assets and Templates folders fill in. Fix anything marked red. Every folder must already exist.
3. **Components tab.** Keep helper components hidden. Hide more by name, path or group.
4. **Detail page tab.** Choose which sections a component page shows, and which pages count as "Where used".
5. **Refresh & publish tab.** Set the schedule, press **Save**, then **Refresh now**.

**Save** is off while a problem is listed at the top. Click the problem to jump to its field. Ctrl+S (Cmd+S on a Mac) saves.

After the first refresh the page is at `/content/dept-addons/component-library`. Components are always read from `/apps/<project>/components`.

## What visitors see

- **The listing:** a card per component, with search, category chips, Status and Owner filters, sorting and favourites (kept in the visitor's browser). Keys: `/` search, `f` favourites, `?` help.
- **A component page:**
  - **Overview:** what it is, what it is built on, where it is used.
  - **Authoring options:** every dialog option with its property name, data type, default, validation, limits, choices and tooltip.
  - **Template settings:** what template authors can set.
  - **Technical details:** where each part is defined, the inheritance chain, editor behaviour, files, properties, code to copy.
  - **README and pictures**, when you add them.

## Document a component

For `/apps/<project>/components/content/hero`, create this folder in Assets:

`<Assets folder>/catalog/content/hero/`

For example `/content/dam/<project>/catalog/content/hero/`. Add:

- `README.md`: the text on the component page. Read live, so edits show at once.
- `thumbnail.png` (or `.svg`, `.jpg`): the card picture. Without it, the first image is used.
- Other images (`.png`, `.jpg`, `.svg`, `.webp`): the gallery. Files named `desktop...` come first, then `mobile...`.

Publish these files for them to show on Publish.

Optional properties on the component's own node in `/apps`, next to `jcr:title`:

- `catalogOwner`: the team that looks after it.
- `catalogStatus`: `active`, `deprecated` and so on.
- `catalogVersion`: for example `1.2.0`.
- `catalogTags`: words that help search.
- `catalogSubCategory`: the heading it is listed under.

## Shape the page

- **Top and footer:** open the library page in the Sites page editor and edit the Title or Text. Nothing else on the page can change. Publish the page afterwards. No refresh needed.
- **Brand:** in Sites, select the page, open **Properties**, tab **Library brand**. Choose **DEPT** (black and white) or **Client** (navy and teal), save, publish.
- **Update template:** installing a new version never changes a page template that already exists. After an upgrade, open the **Page tab**. When it says a newer page template is available, press **Update template** and confirm. We keep your own client libraries and policies, and save a copy of the old template first. If publishing is on, the template and the page also go to Publish.

## Control what shows

- **Hide components:** Components tab. A component in the `.hidden` group is never shown, even when pages use it.
- **Pick sections:** Detail page tab. An unticked section is left out of the page, data included.
- **Show fewer sections for one visit:** add `?sections=business` or `?sections=authors,tech` to the address.
- **Where used:** Detail page tab. Published pages only, all pages on Author, or counts only. Published pages are counted from the server's own publishing status, which can take about a minute to catch up after you publish a page, so wait a minute before you press **Refresh now**.

## Refresh and publish

- **Automatic:** tick **Refresh the library by itself** and set the schedule. The next run times are shown.
- **Now:** **Refresh now** uses the saved settings, so save first. It can be used **once every 3 hours** (your administrators can change this), because a refresh reads every component and page and should not load the server again and again. After a refresh the tab says what the library already holds and when your newer changes will appear: at the next automatic refresh or when **Refresh now** opens again, whichever comes first. While it is locked you can press **Refresh when available**: one refresh then starts by itself when **Refresh now** opens, so you do not have to come back. It is the one refresh the limit allows, it can be cancelled, and it is dropped if a refresh runs before then, because that refresh already has your changes. The automatic refresh is not affected.
- **Publish:** tick **Publish the library to the Publish servers** only when you know who should see it. Anyone who can open that website can read it.

## Fix it

- **Save is off:** read the problems at the top and fix them.
- **Library is empty:** check that the project has components under `/apps/<project>/components`, then **Refresh now**.
- **New component missing:** it appears after the next refresh, unless it is hidden.
- **README or picture missing:** the folder name must match the component path, and the file must be published (on Publish).
- **Refresh now is locked:** it was used less than 3 hours ago. The tab shows when it opens again and when the next automatic refresh is. Press **Refresh when available** to have a refresh start by itself when it opens, or turn on the automatic refresh to have changes picked up without waiting.
- **Refresh failed:** the earlier library stays. The message under **Refresh now** says why.
