# DEPT Addons documentation

A [Docusaurus](https://docusaurus.io) site about both add-ons, Component Library and Component Audit. Needs Node.js 20 or
newer.

```bash
cd website
npm ci
npm start          # preview at http://localhost:3000
npm run build      # static site in website/build; fails on a broken link
npm run serve      # serve the built site
```

Published address: <https://mayur434.github.io/dept-addons-aemaacs/>. A push to `main` publishes the site from the GitHub
repository that has the variable `DOCS_PUBLISH` set to `true`, which is `dept-addons-aemaacs`; see the top of
[.github/workflows/docs.yml](../.github/workflows/docs.yml).

The pages are in `docs/`: Component Library pages and shared pages at the top, Component Audit pages in
`docs/component-audit/`. [sidebars.js](sidebars.js) gives each add-on a section with the same categories. Published page
addresses are linked from outside the site, so keep a page's address when you move its file.

One site covers both platforms. Edit it in the Cloud Service repository, `dept-addons-aemaacs`; the copy in
`dept-addons-aemams` is not published. It is not part of the Maven build.
