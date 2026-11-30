---
title: Library page
---

# Library page

## What visitors see

**Listing:** a card per component, with search, category chips, sorting and favourites. Favourites are kept in the
visitor's browser. Keys: `/` search, `f` favourites, `?` help.

**Component page:**

- **Overview:** what it is, what it is built on, where it is used
- **Authoring options:** every dialog option with property name, data type, default, validation, limits, choices and
  tooltip
- **Template settings:** what template authors can set
- **Technical details:** where each part is defined, the inheritance chain, editor behaviour, files, properties and code
  to copy
- **README and pictures**, when added

The cards are drawn in the browser, so the page needs JavaScript. The page asks search engines not to index it.

## Addresses

| Page | Address |
| --- | --- |
| Listing | `<library page>.html` |
| One component | `<library page>.html/<project>/<component folder>` |
| Fewer sections for one visit | add `?sections=business` or `?sections=authors,tech` |

`?sections=` can only hide sections. It cannot show one that is switched off in the console.

## Edit the page

Open the library page in the Sites page editor. You can change the **top** (tag, title, text) and the **footer**. The rest
of the page is fixed. Publish the page afterwards; no refresh is needed.

## Brand

In Sites, select the page, open **Properties**, tab **Library brand**. Choose **DEPT** (black and white) or **Client**
(navy and teal), save and publish. A project can add its own brand by copying the client library `site-brand-client` and
its colour tokens (`--dept-lib-*`). A project's own client libraries can be assigned in the page policy.

## Update the template

Installing a new version never replaces a page template that already exists. After an upgrade, open the console's **Page**
tab. When it says a newer template is available, press **Update template** and confirm.

- Your own client libraries and policies are kept.
- A copy of the old template is saved first (the newest 5 are kept) under
  `/conf/dept-addons/component-inventory/template-backups`.
- If publishing is on, the template and the library page are also published. **Unpublished edits on that page are
  published with it.**
