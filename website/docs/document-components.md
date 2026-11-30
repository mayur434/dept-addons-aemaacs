---
title: Document components
---

# Document components

The library reads dialogs and technical facts from the code. You can add a README and pictures in Assets.

## Folder

For the component `/apps/<project>/components/content/hero`, create:

```text
<Assets folder>/catalog/content/hero/
```

For example `/content/dam/<project>/catalog/content/hero/`.

## Files

| File | Used as |
| --- | --- |
| `README.md` | Text on the component page. Up to 256 KB, UTF-8. |
| `thumbnail.png`, `thumbnail.svg` or `thumbnail.jpg` | Card picture. Without one, the first image is used. |
| Other `.png`, `.jpg`, `.jpeg`, `.svg`, `.webp` files | Gallery. Names starting with `desktop` come first, then `mobile`, then the rest. |

README and pictures are read when the page is shown, so no refresh is needed. For them to appear on Publish, **publish
the files**. On Author, files that are not published yet are marked **Not published**.

On Publish the library page may be cached for up to 25 hours, so a change can take that long to appear there.

## Optional properties

Set these on the component's own node in `/apps`, next to `jcr:title`:

| Property | Example | Use |
| --- | --- | --- |
| `catalogVersion` | `1.2.0` | Shown in the overview |
| `catalogTags` | words | Help search |
| `catalogSubCategory` | heading | The heading the component is listed under |

These need a code deployment and then a refresh.
