# Component Library manual

The Component Library is a web page that shows the components of your projects, so business users, designers and authors can see what exists and how to use it. This tool sets it up. You do not need to write code.

## What the library gives you

- **A page of component cards.** Each card has a picture, a name, a short description and how many pages use the component.
- **Search and filters.** Visitors search by name, group, tag or dialog option, filter by category, status or owner, sort the list, and star favourites (kept in their own browser).
- **A page for each component** with three sections: **Business** (what it is for, status, where it is used, how it can be placed and edited), **Authors** (every option in the component dialog, grouped by tab: its property name, the data type it stores, default value, validation, limits, choices and tooltip text, plus the settings template authors can change) and **Tech** (technical name, the full chain of components it is built on, how it behaves in the editor, the files it is made of, its properties and code samples).
- **Pictures and a README for each component**, shown on its page. You add them in Assets (see "Add pictures and a README").
- **A top and a footer that you write yourself** in the page editor. Changing them needs no refresh.
- **Two brands (looks).** A black-and-white DEPT look (near-black header and footer, light grey page, white cards) and a Client look (cool white, navy and teal). Choose one per library page.
- **An automatic refresh** that keeps the list up to date, and an optional **publish** to the Publish servers.

## Set it up in 5 steps

1. **Library tab.** Choose the folder for the page (the default is fine). The title and description are used once, when the page is first created.
2. **Projects tab.** Click **Add** and pick your project. Its Pages, Assets and Templates folders are filled in for you. Fix any folder marked in red. All folders must already exist.
3. **Components tab.** Leave "Hide helper components" ticked. Hide anything else you do not want shown, by name, by path or by group. A component in the `.hidden` group is never shown.
4. **Display tab.** Choose which sections appear on a component page, and which pages count under "Where used".
5. **Refresh and publish tab.** Choose how often the library refreshes. Then press **Save**, and **Refresh now**.

Save stays off while a problem is listed at the top. Click a problem to jump to its field.

## Open the library

After the first refresh, the page is at `/content/dept-addons/component-library` in Sites. Open it from Sites like any page. Components are always read from `/apps/<project>/components`.

## Add pictures and a README

For a component at `/apps/<project>/components/content/hero`, create this folder in Assets:

`<Assets folder>/catalog/content/hero/`

For example `/content/dam/<project>/catalog/content/hero/`. Put these files in it:

- `README.md`: the text shown on the component page. It is read live, so a change shows at once.
- `thumbnail.png` (or `.svg`, `.jpg`): the picture on the card. If there is none, the first image is used.
- Other images (`.png`, `.jpg`, `.svg`, `.webp`): the gallery on the component page. Files named `desktop...` come first, then `mobile...`.

Pictures and README files must be published to show on Publish.

## Add owner, status and tags

Set these properties on the component's own node in `/apps` (next to `jcr:title`):

- `catalogOwner`: the team that looks after it.
- `catalogStatus`: for example `active` or `deprecated`.
- `catalogVersion`: for example `1.2.0`.
- `catalogTags`: words that help search.
- `catalogSubCategory`: the heading it is listed under.

## Change the top and the footer

Open the library page in the Sites page editor. Click the top or the footer, then edit the Title or Text, or add one. Nothing else on the page can be changed. After editing, publish the page like any page.

## Choose the brand

In Sites, select the library page and open **Properties**, then the **Library brand** tab. Choose **DEPT** or **Client**, save, and publish the page. A project can add its own colours with its own client library.

## Show only some sections

Add `?sections=` to the address of a component page, for example `?sections=business` or `?sections=authors,tech`.

## Publish

Tick **Publish the library to the Publish servers** only when you know who should see it: anyone who can open that website can read it.

## If something looks wrong

- **Save is off:** read the problems at the top and fix them.
- **The library is empty:** check that the project has components under `/apps/<project>/components`, then press **Refresh now**.
- **A new component is missing:** it appears after the next refresh. A component in the `.hidden` group, or with a name you chose to hide, is never shown.
- **A README or picture does not show:** check the folder name matches the component path, and that the file is published (on Publish).
- **The refresh failed:** the earlier library stays. The message under **Refresh now** says why.
