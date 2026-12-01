---
title: Document components
---

# Document components

The library reads dialogs and technical facts from the code by itself. You add what code cannot say: why a component
exists, how to use it, and what it looks like. That is a README and pictures in Assets.

## Step 1. Create the folder

For the component `/apps/<project>/components/content/hero`, create this folder in Assets:

```text
<Assets folder>/catalog/content/hero/
```

For example `/content/dam/<project>/catalog/content/hero/`. The part after `catalog` is the component's path below
`components`.

## Step 2. Write the README

Create a file named `README.md` (UTF-8, up to 256 KB). A good starting point:

```markdown
## When to use it

The large banner at the top of a campaign or product page. Use one per page.

## How to author it

1. Add the component below the page title.
2. Choose an image of at least 1600 by 600 pixels.
3. Keep the headline under 60 characters.

## Do and do not

| Do | Do not |
| --- | --- |
| Use one clear call to action | Put text inside the image |
```

## Step 3. Add pictures

| File | Used as |
| --- | --- |
| `thumbnail.png`, `thumbnail.svg` or `thumbnail.jpg` | The card picture. Without one, the first image is used. |
| Files starting with `desktop` | First in the gallery |
| Files starting with `mobile` | After the desktop pictures |
| Other `.png`, `.jpg`, `.jpeg`, `.svg`, `.webp` files | Last in the gallery |

## Step 4. Upload and check

1. Upload the files into the folder.
2. Open the component's page in the library on Author. README and pictures are read when the page is shown, so **no
   refresh is needed**.
3. On Author, files that are not published yet are marked **Not published**.

## Step 5. Publish the files

For the files to appear on Publish, **publish them** like any asset. Publish may cache the library page for up to 25 hours,
so a change can take that long to appear there.

## Optional: add facts in the code

Set these on the component's own node in `/apps`, next to `jcr:title`:

| Property | Example | Use |
| --- | --- | --- |
| `catalogVersion` | `1.2.0` | Shown in the overview |
| `catalogTags` | words | Help search |
| `catalogSubCategory` | heading | The heading the component is listed under |

These need a code deployment and then a refresh.
