---
title: Library page
---

# Library page

The page your visitors use. It is built for you once, and after that it is yours.

![The listing](/img/library/page.png)

## Find a component

| To | Do this |
| --- | --- |
| Search | Type in the search box, or press `/` first |
| Narrow the list | Choose a category chip |
| Change the order | **Sort**: latest updated, most used or name |
| Keep favourites | Star a card. Press `f` to show only favourites. They stay in your browser. |
| See the keys | Press `?` |

## Read a component page

![The page of one component](/img/library/component.png)

| Section | Shows |
| --- | --- |
| **Overview** | What it is, what it is built on, where it is used |
| **Authoring options** | Every dialog option with property name, data type, default, validation, limits, choices and tooltip |
| **Template settings** | What template authors can set |
| **Technical details** | Where each part is defined, the inheritance chain, editor behaviour, files, properties and code to copy |
| **README and pictures** | Your own text and images, when [added](document-components.md) |

The cards are drawn in the browser, so the page needs JavaScript. The page asks search engines not to index it.

## Share a link

| Page | Address |
| --- | --- |
| Listing | `<library page>.html` |
| One component | `<library page>.html/<project>/<component folder>` |
| Fewer sections for one visit | add `?sections=business` or `?sections=authors,tech` |

`?sections=` can only hide sections. It cannot show one that is switched off in the console.

## Change the top and the footer

1. Open the library page in the Sites page editor.
2. Edit the **top** (tag, title, text) or the **footer**. The rest of the page is fixed.
3. Publish the page. No refresh is needed.

## Change the brand

1. In Sites, select the library page and open **Properties**.
2. On the tab **Library brand**, choose **DEPT** (black and white) or **Client** (navy and teal).
3. Save and publish.

A project can add its own brand by copying the client library `site-brand-client` and its colour tokens (`--dept-lib-*`). A
project's own client libraries can be assigned in the page policy.

## Update the page template after an upgrade

Installing a new version never replaces a page template that already exists.

1. Open the console's **Page** tab.
2. When it says a newer template is available, press **Update template**.
3. Confirm.

| What happens | Detail |
| --- | --- |
| Kept | Your own client libraries and policies |
| Backed up | A copy of the old template (the newest 5 are kept) under `/conf/dept-addons/component-inventory/template-backups` |
| Published | If publishing is on, the template and the library page are published too. **Unpublished edits on that page go with it.** |
